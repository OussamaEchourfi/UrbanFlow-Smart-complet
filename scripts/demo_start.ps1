param(
    [switch]$Bootstrap
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib\common.ps1")

Assert-DockerReady
$RepoRoot = Get-RepoRoot
$EnvPath = Join-Path $RepoRoot ".env"

if (-not (Test-Path $EnvPath)) {
    Write-Fail "Fichier .env absent. Lancez d'abord : powershell -File scripts/setup_env.ps1"
    exit 1
}

$EnvVars = Read-DotEnv -Path $EnvPath
$GwPort = if ($EnvVars["GATEWAY_HOST_PORT"]) { [int]$EnvVars["GATEWAY_HOST_PORT"] } else { 8080 }
$FePort = if ($EnvVars["FRONTEND_HOST_PORT"]) { [int]$EnvVars["FRONTEND_HOST_PORT"] } else { 3000 }

Write-Step "Vérification des ressources Docker"
$memBytes = [long]((& docker info --format "{{.MemTotal}}").Trim())
$memGiB = $memBytes / 1GB
Write-Host ("Ressources Docker : {0} CPU | {1:N2} GiB RAM" -f (& docker info --format "{{.NCPU}}").Trim(), $memGiB)
if ($memGiB -lt 7.0) {
    Write-Host "AVERTISSEMENT : RAM Docker inférieure à 7 Go ($([math]::Round($memGiB, 2)) GiB). Risque de lenteur ou d'échec au démarrage." -ForegroundColor Yellow
}

function Test-PortFreeOrOwned {
    param([int]$Port, [string]$ServiceName, [string]$EnvVarName)
    $listeners = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    $inUse = $false
    foreach ($ep in $listeners) {
        if ($ep.Port -eq $Port) { $inUse = $true; break }
    }
    if (-not $inUse) { return }

    Push-Location $RepoRoot
    try {
        $cid = (& docker compose ps -q $ServiceName 2>$null | Select-Object -First 1)
        if ($cid -and $cid.Trim()) {
            $mapped = (& docker port $cid.Trim() 2>$null) -join "`n"
            if ($mapped -match ":$Port\b") { return }
        }
    } finally {
        Pop-Location
    }

    Write-Fail "Le port $Port est déjà occupé sur l'hôte par un autre processus."
    Write-Host "Modifiez $EnvVarName dans .env (ex. ${EnvVarName}=8088) ou relancez : powershell -File scripts/setup_env.ps1 -Force" -ForegroundColor Yellow
    exit 1
}

Test-PortFreeOrOwned -Port $GwPort -ServiceName "api-gateway" -EnvVarName "GATEWAY_HOST_PORT"
Test-PortFreeOrOwned -Port $FePort -ServiceName "frontend" -EnvVarName "FRONTEND_HOST_PORT"

Write-Step "Démarrage de la pile UrbanFlow Smart (docker compose up -d --build --wait)"
Push-Location $RepoRoot
try {
    & docker compose up -d --build --wait --wait-timeout 900
    if ($LASTEXITCODE -ne 0) {
        Write-Host "Premier démarrage incomplet (contention initiale possible) -> nouvelle tentative 'docker compose up -d --wait'..." -ForegroundColor Yellow
        & docker compose up -d --wait --wait-timeout 600
        if ($LASTEXITCODE -ne 0) {
            Write-Fail "Échec du démarrage de la pile Docker Compose."
            exit 1
        }
    }

    Write-Step "État des conteneurs"
    & docker compose ps
} finally {
    Pop-Location
}

$GatewayUrl = Get-GatewayUrl -EnvVars $EnvVars
$AnalystUser = $EnvVars["GATEWAY_ANALYST_USERNAME"]
$AnalystPass = $EnvVars["GATEWAY_ANALYST_PASSWORD"]

Write-Step "Vérification de l'état des données via la Gateway ($GatewayUrl)"
$obsCount = -1
if ($AnalystUser -and $AnalystPass) {
    $loginTmp = [System.IO.Path]::GetTempFileName()
    try {
        $loginBody = (@{ username = $AnalystUser; password = $AnalystPass } | ConvertTo-Json -Compress)
        [System.IO.File]::WriteAllText($loginTmp, $loginBody, (New-Object System.Text.UTF8Encoding($false)))
        $loginRaw = & curl.exe -s -w "`n%{http_code}" -X POST "$GatewayUrl/api/auth/login" -H "Content-Type: application/json" --data-binary "@$loginTmp"
        $loginLines = $loginRaw -split "`n"
        $loginCode = [int]$loginLines[-1].Trim()
        $loginJson = ($loginLines[0..($loginLines.Length - 2)] -join "`n").Trim()
        if ($loginCode -eq 200) {
            $token = ($loginJson | ConvertFrom-Json).accessToken
            $sumRaw = & curl.exe -s -w "`n%{http_code}" -H "Authorization: Bearer $token" "$GatewayUrl/api/observations/summary"
            $sumLines = $sumRaw -split "`n"
            $sumCode = [int]$sumLines[-1].Trim()
            if ($sumCode -eq 200) {
                $sumObj = ($sumLines[0..($sumLines.Length - 2)] -join "`n") | ConvertFrom-Json
                $obsCount = [int]$sumObj.observationCount
            }
        }
    } finally {
        Remove-Item -Force $loginTmp -ErrorAction SilentlyContinue
    }
}

if ($obsCount -eq 633600) {
    Write-Ok "Données PeMSD7 prêtes : $obsCount observations en base."
} else {
    Write-Host "Données absentes (observationCount=$obsCount) : lancez powershell -File scripts/bootstrap_data.ps1" -ForegroundColor Yellow
    if ($Bootstrap) {
        & powershell -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "bootstrap_data.ps1")
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
}

Write-Step "Accès à la plateforme"
Write-Ok "Frontend : http://localhost:$FePort"
Write-Ok "Gateway  : $GatewayUrl"
Write-Host "Comptes de démonstration : admin / admin123 (ADMIN) | analyste / analyste123 (ANALYSTE)"
