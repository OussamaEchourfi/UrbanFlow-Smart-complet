param(
    [switch]$Force
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib\common.ps1")

$RepoRoot = Get-RepoRoot
$ExamplePath = Join-Path $RepoRoot ".env.example"
$EnvPath = Join-Path $RepoRoot ".env"

if (-not (Test-Path $ExamplePath)) {
    Write-Fail "Fichier .env.example introuvable : $ExamplePath"
    exit 1
}

if ((Test-Path $EnvPath) -and -not $Force) {
    Write-Fail "Le fichier .env existe déjà ($EnvPath). Utilisez -Force pour le régénérer."
    exit 1
}

function New-RandomHex {
    param([int]$NumBytes)
    $bytes = New-Object byte[] $NumBytes
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    return ([System.BitConverter]::ToString($bytes) -replace '-', '').ToLowerInvariant()
}

function Test-PortInUse {
    param([int]$Port)
    $listeners = [System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners()
    foreach ($ep in $listeners) {
        if ($ep.Port -eq $Port) { return $true }
    }
    return $false
}

function Find-FreePort {
    param([int[]]$Candidates)
    foreach ($p in $Candidates) {
        if (-not (Test-PortInUse -Port $p)) {
            return $p
        }
    }
    for ($p = $Candidates[-1] + 1; $p -lt 65000; $p++) {
        if (-not (Test-PortInUse -Port $p)) {
            return $p
        }
    }
    throw "Aucun port TCP libre trouvé."
}

Write-Step "Génération de .env à partir de .env.example"

$gwPort = 8080
if (Test-PortInUse -Port $gwPort) {
    $gwPort = Find-FreePort -Candidates @(8088, 8089, 8091, 8092, 8095)
    Write-Host "Port 8080 occupé sur l'hôte -> GATEWAY_HOST_PORT=$gwPort" -ForegroundColor Yellow
}

$fePort = 3000
if (Test-PortInUse -Port $fePort) {
    $fePort = Find-FreePort -Candidates @(3001, 3002, 3003, 3005)
    Write-Host "Port 3000 occupé sur l'hôte -> FRONTEND_HOST_PORT=$fePort" -ForegroundColor Yellow
}

$pgPort = 5432
if (Test-PortInUse -Port $pgPort) {
    $pgPort = Find-FreePort -Candidates @(55432, 5433, 5434)
    Write-Host "Port 5432 occupé sur l'hôte -> POSTGRES_HOST_PORT=$pgPort (utile en mode dev)" -ForegroundColor Yellow
}

# Valeurs générées aléatoirement (jamais affichées)
$secrets = @{
    "POSTGRES_PASSWORD"         = New-RandomHex -NumBytes 16
    "ROAD_NETWORK_DB_PASSWORD"  = New-RandomHex -NumBytes 16
    "TRAFFIC_DATA_DB_PASSWORD"  = New-RandomHex -NumBytes 16
    "FORECAST_DB_PASSWORD"      = New-RandomHex -NumBytes 16
    "RABBITMQ_USER"             = "urbanflow_rabbit"
    "RABBITMQ_PASSWORD"         = New-RandomHex -NumBytes 16
    "JWT_SECRET"                = New-RandomHex -NumBytes 32
    "JENKINS_ADMIN_PASSWORD"    = New-RandomHex -NumBytes 12
    # Comptes de démonstration documentés (à ne jamais réutiliser en production)
    "GATEWAY_ADMIN_USERNAME"    = "admin"
    "GATEWAY_ADMIN_PASSWORD"    = "admin123"
    "GATEWAY_ANALYST_USERNAME"  = "analyste"
    "GATEWAY_ANALYST_PASSWORD"  = "analyste123"
    "GATEWAY_HOST_PORT"         = "$gwPort"
    "FRONTEND_HOST_PORT"        = "$fePort"
    "POSTGRES_HOST_PORT"        = "$pgPort"
}

$rawLines = Get-Content -Path $ExamplePath -Encoding UTF8
$outLines = New-Object System.Collections.Generic.List[string]
$seenKeys = New-Object System.Collections.Generic.HashSet[string]

foreach ($line in $rawLines) {
    $trimmed = $line.Trim()
    if ($trimmed.Length -gt 0 -and -not $trimmed.StartsWith("#") -and $trimmed.Contains("=")) {
        $idx = $trimmed.IndexOf("=")
        $key = $trimmed.Substring(0, $idx).Trim()
        if ($secrets.ContainsKey($key)) {
            $outLines.Add("${key}=$($secrets[$key])")
            $null = $seenKeys.Add($key)
            continue
        }
    }
    $outLines.Add($line)
}

foreach ($k in $secrets.Keys) {
    if (-not $seenKeys.Contains($k)) {
        $outLines.Add("${k}=$($secrets[$k])")
    }
}

$contentLf = ($outLines -join "`n") + "`n"
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($EnvPath, $contentLf, $utf8NoBom)

Write-Ok "Fichier .env créé (UTF-8 sans BOM, fins de ligne LF, secrets aléatoires générés)."
Write-Host "Ports configurés : Frontend=http://localhost:$fePort | Gateway=http://localhost:$gwPort"
Write-Host "Comptes de démonstration conservés : admin / admin123 (ADMIN) et analyste / analyste123 (ANALYSTE)."
