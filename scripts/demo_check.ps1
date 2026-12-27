$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib\common.ps1")

Assert-DockerReady
$RepoRoot = Get-RepoRoot
$EnvVars = Read-DotEnv -Path (Join-Path $RepoRoot ".env")
$GatewayUrl = Get-GatewayUrl -EnvVars $EnvVars
$FePort = if ($EnvVars["FRONTEND_HOST_PORT"]) { $EnvVars["FRONTEND_HOST_PORT"] } else { "3000" }
$FrontendUrl = "http://localhost:$FePort"

$AnalystUser = $EnvVars["GATEWAY_ANALYST_USERNAME"]
$AnalystPass = $EnvVars["GATEWAY_ANALYST_PASSWORD"]
if (-not $AnalystUser -or -not $AnalystPass) {
    Write-Fail "GATEWAY_ANALYST_USERNAME / GATEWAY_ANALYST_PASSWORD manquants dans .env."
    exit 1
}

$checks = New-Object System.Collections.Generic.List[object]
function Add-Check {
    param([string]$Name, [bool]$Ok, [string]$Detail)
    $checks.Add([PSCustomObject]@{ Controle = $Name; Statut = $(if ($Ok) { "OK" } else { "KO" }); Detail = $Detail })
}

# 1. Santé des 7 conteneurs
Write-Step "1. Santé des conteneurs Docker Compose"
$expectedServices = @("postgres", "ai-inference", "road-network-service", "traffic-data-service", "traffic-forecast-service", "api-gateway", "frontend")
Push-Location $RepoRoot
try {
    foreach ($svc in $expectedServices) {
        $cid = (& docker compose ps -q $svc 2>$null | Select-Object -First 1)
        if (-not $cid -or -not $cid.Trim()) {
            Add-Check "Conteneur $svc" $false "absent"
            continue
        }
        $health = (& docker inspect --format "{{.State.Health.Status}}" $cid.Trim()).Trim()
        Add-Check "Conteneur $svc" ($health -eq "healthy") "etat=$health"
    }
} finally {
    Pop-Location
}

# 2. Gateway /actuator/health
Write-Step "2. Santé Gateway et Frontend"
$gwHealthRaw = & curl.exe -s -w "`n%{http_code}" "$GatewayUrl/actuator/health"
$gwLines = $gwHealthRaw -split "`n"
$gwCode = [int]$gwLines[-1].Trim()
$gwBody = ($gwLines[0..($gwLines.Length - 2)] -join "`n").Trim()
Add-Check "Gateway /actuator/health" ($gwCode -eq 200 -and $gwBody -match '"status"\s*:\s*"UP"') "HTTP $gwCode"

# 3. Frontend /healthz
$feHealthRaw = & curl.exe -s -w "`n%{http_code}" "$FrontendUrl/healthz"
$feLines = $feHealthRaw -split "`n"
$feCode = [int]$feLines[-1].Trim()
$feBody = ($feLines[0..($feLines.Length - 2)] -join "`n").Trim()
Add-Check "Frontend /healthz" ($feCode -eq 200 -and $feBody -match '"status"\s*:\s*"ok"') "HTTP $feCode"

# 4. Login analyste
Write-Step "3. Authentification analyste et prévisions de référence (capteur 1, 2012-06-07T13:30:00Z)"
$token = $null
$loginTmp = [System.IO.Path]::GetTempFileName()
try {
    $loginBody = (@{ username = $AnalystUser; password = $AnalystPass } | ConvertTo-Json -Compress)
    [System.IO.File]::WriteAllText($loginTmp, $loginBody, (New-Object System.Text.UTF8Encoding($false)))
    $loginRaw = & curl.exe -s -w "`n%{http_code}" -X POST "$GatewayUrl/api/auth/login" -H "Content-Type: application/json" --data-binary "@$loginTmp"
    $loginLines = $loginRaw -split "`n"
    $loginCode = [int]$loginLines[-1].Trim()
    if ($loginCode -eq 200) {
        $token = (($loginLines[0..($loginLines.Length - 2)] -join "`n") | ConvertFrom-Json).accessToken
        Add-Check "Login analyste" $true "HTTP 200"
    } else {
        Add-Check "Login analyste" $false "HTTP $loginCode"
    }
} finally {
    Remove-Item -Force $loginTmp -ErrorAction SilentlyContinue
}

# 5. Prévisions de référence GCN_LSTM et LSTM
if ($token) {
    $refSpeeds = @(49.0415, 48.8805, 48.5785)
    foreach ($model in @("GCN_LSTM", "LSTM")) {
        $predTmp = [System.IO.Path]::GetTempFileName()
        try {
            $payload = (@{ sensorId = 1; modelType = $model; referenceTime = "2012-06-07T13:30:00Z" } | ConvertTo-Json -Compress)
            [System.IO.File]::WriteAllText($predTmp, $payload, (New-Object System.Text.UTF8Encoding($false)))
            $predRaw = & curl.exe -s -w "`n%{http_code}" -X POST "$GatewayUrl/api/predictions" -H "Content-Type: application/json" -H "Authorization: Bearer $token" --data-binary "@$predTmp"
            $predLines = $predRaw -split "`n"
            $predCode = [int]$predLines[-1].Trim()
            if ($predCode -ne 201) {
                Add-Check "POST /api/predictions ($model)" $false "HTTP $predCode"
                continue
            }
            $predObj = ($predLines[0..($predLines.Length - 2)] -join "`n") | ConvertFrom-Json
            $vals = @($predObj.values | Sort-Object stepIndex | ForEach-Object { [double]$_.speed })
            if ($model -eq "GCN_LSTM") {
                $maxDiff = 0.0
                for ($i = 0; $i -lt 3; $i++) {
                    $d = [math]::Abs($vals[$i] - $refSpeeds[$i])
                    if ($d -gt $maxDiff) { $maxDiff = $d }
                }
                Add-Check "Prévision GCN_LSTM (vitesses)" ($maxDiff -le 1e-3) ("valeurs=" + (($vals | ForEach-Object { "{0:F4}" -f $_ }) -join "/") + (" (écart={0:E2})" -f $maxDiff))
            } else {
                Add-Check "Prévision LSTM" ($vals.Count -eq 3) ("valeurs=" + (($vals | ForEach-Object { "{0:F4}" -f $_ }) -join "/"))
            }

            $cmpRaw = & curl.exe -s -w "`n%{http_code}" -H "Authorization: Bearer $token" "$GatewayUrl/api/predictions/$($predObj.id)/comparison"
            $cmpLines = $cmpRaw -split "`n"
            $cmpCode = [int]$cmpLines[-1].Trim()
            if ($cmpCode -eq 200) {
                $cmpObj = ($cmpLines[0..($cmpLines.Length - 2)] -join "`n") | ConvertFrom-Json
                $mae = [double]$cmpObj.mae
                $rmse = [double]$cmpObj.rmse
                if ($model -eq "GCN_LSTM") {
                    $okM = ([math]::Abs($mae - 4.339167) -le 1e-3) -and ([math]::Abs($rmse - 5.649061) -le 1e-3)
                    Add-Check "Comparaison GCN_LSTM (MAE/RMSE)" $okM ("MAE={0:F6}, RMSE={1:F6}" -f $mae, $rmse)
                } else {
                    $okM = ([math]::Abs($mae - 4.333) -le 1e-3) -and ([math]::Abs($rmse - 5.709) -le 1e-3)
                    Add-Check "Comparaison LSTM (MAE/RMSE)" $okM ("MAE={0:F3}, RMSE={1:F3}" -f $mae, $rmse)
                }
            } else {
                Add-Check "Comparaison $model" $false "HTTP $cmpCode"
            }
        } finally {
            Remove-Item -Force $predTmp -ErrorAction SilentlyContinue
        }
    }
}

Write-Step "Tableau récapitulatif"
$checks | Format-Table -AutoSize

$failed = @($checks | Where-Object { $_.Statut -eq "KO" })
if ($failed.Count -gt 0) {
    Write-Fail "$($failed.Count) contrôle(s) en échec."
    exit 1
}

Write-Ok "Tous les contrôles sont OK."
Write-Host "Conseil : exécutez 'powershell -File scripts/reset_demo.ps1 -Force' avant la présentation pour nettoyer les 2 prévisions de vérification." -ForegroundColor Cyan
