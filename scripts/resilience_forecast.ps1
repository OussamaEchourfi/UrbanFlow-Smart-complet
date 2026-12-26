<#
.SYNOPSIS
  Verification automatisee de la resilience Resilience4j (Retry + CircuitBreaker) via l'API Gateway.

.DESCRIPTION
  0. Authentifie le compte analyste sur POST http://localhost:8080/api/auth/login (identifiants lus depuis .env).
  1. Arrete le conteneur ai-inference (docker compose stop ai-inference).
  2. Envoie 4 requetes POST http://localhost:8080/api/predictions successives avec Authorization: Bearer <token> :
     - observe HTTP 503 AI_UNAVAILABLE puis, apres ouverture du disjoncteur, HTTP 503 CIRCUIT_OPEN ;
     - consulte GET http://localhost:8080/api/predictions?status=FAILED pour lister les echecs archives en base.
  3. Redemarre ai-inference (docker compose start ai-inference), attend l'etat healthy (jusqu'a 3 min),
     patiente 15 s (waitDurationInOpenState), puis verifie le retour a HTTP 201 (circuit referme).
#>

$ErrorActionPreference = "Stop"
$Payload = '{"sensorId":1,"modelType":"GCN_LSTM","referenceTime":"2012-06-07T13:30:00Z"}'

# Lecture des identifiants analyste et du port Gateway depuis les variables d'environnement ou .env (sans secret en dur)
$EnvVars = @{}
$EnvFilePath = Join-Path (Resolve-Path (Join-Path $PSScriptRoot "..")).Path ".env"
if (Test-Path $EnvFilePath) {
    foreach ($line in (Get-Content $EnvFilePath)) {
        $trimmed = $line.Trim()
        if ($trimmed.Length -gt 0 -and -not $trimmed.StartsWith("#") -and $trimmed.Contains("=")) {
            $idx = $trimmed.IndexOf("=")
            $k = $trimmed.Substring(0, $idx).Trim()
            $v = $trimmed.Substring($idx + 1).Trim()
            $EnvVars[$k] = $v
        }
    }
}

$GatewayHostPort = if ($env:GATEWAY_HOST_PORT) { $env:GATEWAY_HOST_PORT } elseif ($EnvVars["GATEWAY_HOST_PORT"]) { $EnvVars["GATEWAY_HOST_PORT"] } else { "8080" }
$GatewayUrl = "http://localhost:$GatewayHostPort"

$AnalystUser = if ($env:GATEWAY_ANALYST_USERNAME) { $env:GATEWAY_ANALYST_USERNAME } else { $EnvVars["GATEWAY_ANALYST_USERNAME"] }
$AnalystPass = if ($env:GATEWAY_ANALYST_PASSWORD) { $env:GATEWAY_ANALYST_PASSWORD } else { $EnvVars["GATEWAY_ANALYST_PASSWORD"] }

if (-not $AnalystUser -or -not $AnalystPass) {
    Write-Error "GATEWAY_ANALYST_USERNAME / GATEWAY_ANALYST_PASSWORD introuvables (definir dans .env)."
    exit 1
}

Write-Output "=== ETAPE 0 : Authentification analyste via API Gateway ($GatewayUrl/api/auth/login) ==="
$loginTmp = [System.IO.Path]::GetTempFileName()
try {
    $loginBody = (@{ username = $AnalystUser; password = $AnalystPass } | ConvertTo-Json -Compress)
    [System.IO.File]::WriteAllText($loginTmp, $loginBody, (New-Object System.Text.UTF8Encoding($false)))
    $loginRaw = & curl.exe -s -w "`n%{http_code}" -X POST "$GatewayUrl/api/auth/login" -H "Content-Type: application/json" --data-binary "@$loginTmp"
    $loginLines = $loginRaw -split "`n"
    $loginCode = [int]$loginLines[-1].Trim()
    $loginJson = ($loginLines[0..($loginLines.Length - 2)] -join "`n").Trim()
    if ($loginCode -ne 200) {
        Write-Error "Echec login analyste sur la Gateway : HTTP $loginCode | $loginJson"
        exit 1
    }
    $loginParsed = $loginJson | ConvertFrom-Json
    $AccessToken = $loginParsed.accessToken
    Write-Output ("Authentification OK : user=$AnalystUser | role=$($loginParsed.role) | expiresIn=$($loginParsed.expiresIn)s")
} finally {
    Remove-Item -Force $loginTmp -ErrorAction SilentlyContinue
}

function Invoke-PredictionCall {
    param([string]$Label)
    $tmpFile = [System.IO.Path]::GetTempFileName()
    try {
        [System.IO.File]::WriteAllText($tmpFile, $Payload, (New-Object System.Text.UTF8Encoding($false)))
        $raw = & curl.exe -s -w "`n%{http_code}" -X POST "$GatewayUrl/api/predictions" -H "Content-Type: application/json" -H "Authorization: Bearer $AccessToken" --data-binary "@$tmpFile"
        $lines = $raw -split "`n"
        $httpCode = [int]$lines[-1].Trim()
        $bodyText = ($lines[0..($lines.Length - 2)] -join "`n").Trim()
        $parsed = $null
        try { $parsed = $bodyText | ConvertFrom-Json } catch {}

        if ($httpCode -eq 201 -and $null -ne $parsed) {
            Write-Host ("[$Label] HTTP $httpCode | status=$($parsed.status) | predictionId=$($parsed.id) | requestedBy=$($parsed.requestedBy) | modelVersion=$($parsed.modelVersion) | latencyMs=$($parsed.latencyMs)")
        } elseif ($null -ne $parsed) {
            Write-Host ("[$Label] HTTP $httpCode | errorCode=$($parsed.code) | message=$($parsed.message)")
        } else {
            Write-Host ("[$Label] HTTP $httpCode | body=$bodyText")
        }
        return [PSCustomObject]@{ HttpCode = $httpCode; Body = $parsed }
    } finally {
        Remove-Item -Force $tmpFile -ErrorAction SilentlyContinue
    }
}

Write-Output "`n=== ETAPE 1 : Arret de ai-inference ==="
& docker compose stop ai-inference

Write-Output "`n=== ETAPE 2 : 4 appels POST /api/predictions via Gateway (declenchement AI_UNAVAILABLE puis CIRCUIT_OPEN) ==="
for ($i = 1; $i -le 4; $i++) {
    $null = Invoke-PredictionCall -Label "Call #$i"
}

Write-Output "`n=== Verification de l'archivage via Gateway : GET /api/predictions?status=FAILED&size=10 ==="
$failedRaw = & curl.exe -s -H "Authorization: Bearer $AccessToken" "$GatewayUrl/api/predictions?status=FAILED&size=10"
$failedPage = $failedRaw | ConvertFrom-Json
Write-Output ("Total FAILED archives : " + $failedPage.totalElements)
foreach ($item in ($failedPage.content | Select-Object -First 5)) {
    Write-Output ("  - id=$($item.id) | sensorId=$($item.sensorId) | model=$($item.modelType) | status=$($item.status) | errorCode=$($item.errorCode)")
}

Write-Output "`n=== ETAPE 3 : Redemarrage de ai-inference et attente de l'etat healthy (max 180 s) ==="
& docker compose start ai-inference

$aiContainerId = (& docker compose ps -q ai-inference).Trim()
$deadline = (Get-Date).AddSeconds(180)
$isHealthy = $false
while ((Get-Date) -lt $deadline) {
    $health = (& docker inspect --format "{{.State.Health.Status}}" $aiContainerId).Trim()
    if ($health -eq "healthy") {
        $isHealthy = $true
        Write-Output "ai-inference est de nouveau healthy."
        break
    }
    Start-Sleep -Seconds 3
}

if (-not $isHealthy) {
    Write-Error "Timeout : ai-inference n'est pas devenu healthy dans le delai de 180 s."
    exit 1
}

Write-Output "Attente de 15 s (waitDurationInOpenState) pour la transition OPEN -> HALF_OPEN..."
Start-Sleep -Seconds 15

Write-Output "`n=== Verification de reprise via Gateway (refermeture du circuit -> HTTP 201) ==="
$r1 = Invoke-PredictionCall -Label "Recovery #1 (HALF_OPEN)"
$r2 = Invoke-PredictionCall -Label "Recovery #2 (CLOSED)"

if ($r1.HttpCode -eq 201 -and $r2.HttpCode -eq 201) {
    Write-Output "`nRESILIENCE TEST RESULT : PASS"
    exit 0
} else {
    Write-Error "Echec de reprise apres ouverture du circuit."
    exit 1
}
