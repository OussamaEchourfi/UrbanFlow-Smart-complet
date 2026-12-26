param(
    [string]$Network = "proj_jeedeeplearning_urbanflow-net"
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$EnvFilePath = Join-Path $RepoRoot ".env"
$TestsDir = Join-Path $RepoRoot "tests"
$ReportsDir = Join-Path $TestsDir "reports"

if (-not (Test-Path $ReportsDir)) {
    New-Item -ItemType Directory -Path $ReportsDir -Force | Out-Null
}

$EnvVars = @{}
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

$AdminUser = if ($env:GATEWAY_ADMIN_USERNAME) { $env:GATEWAY_ADMIN_USERNAME } else { $EnvVars["GATEWAY_ADMIN_USERNAME"] }
$AdminPass = if ($env:GATEWAY_ADMIN_PASSWORD) { $env:GATEWAY_ADMIN_PASSWORD } else { $EnvVars["GATEWAY_ADMIN_PASSWORD"] }
$AnalystUser = if ($env:GATEWAY_ANALYST_USERNAME) { $env:GATEWAY_ANALYST_USERNAME } else { $EnvVars["GATEWAY_ANALYST_USERNAME"] }
$AnalystPass = if ($env:GATEWAY_ANALYST_PASSWORD) { $env:GATEWAY_ANALYST_PASSWORD } else { $EnvVars["GATEWAY_ANALYST_PASSWORD"] }

if (-not $AdminUser -or -not $AdminPass -or -not $AnalystUser -or -not $AnalystPass) {
    Write-Error "Variables GATEWAY_ADMIN_USERNAME/PASSWORD et GATEWAY_ANALYST_USERNAME/PASSWORD requises dans .env."
    exit 1
}

Write-Output "=== Execution de la suite REST Newman via Docker ($Network) ==="
Write-Output ("Commande : docker run --rm --network $Network -v `"$TestsDir`:/etc/newman`" -w /etc/newman postman/newman:alpine run postman/UrbanFlow.postman_collection.json -e postman/UrbanFlow.postman_environment.json --env-var adminUsername=$AdminUser --env-var adminPassword=*** --env-var analystUsername=$AnalystUser --env-var analystPassword=*** --working-dir /etc/newman --reporters cli,junit --reporter-junit-export reports/newman-junit.xml --delay-request 50")

& docker run --rm `
    --network $Network `
    -v "${TestsDir}:/etc/newman" `
    -w /etc/newman `
    postman/newman:alpine `
    run postman/UrbanFlow.postman_collection.json `
    -e postman/UrbanFlow.postman_environment.json `
    --env-var "adminUsername=$AdminUser" `
    --env-var "adminPassword=$AdminPass" `
    --env-var "analystUsername=$AnalystUser" `
    --env-var "analystPassword=$AnalystPass" `
    --working-dir /etc/newman `
    --reporters cli,junit `
    --reporter-junit-export reports/newman-junit.xml `
    --delay-request 50

$exitCode = $LASTEXITCODE
if ($exitCode -eq 0) {
    Write-Output "`nRapport JUnit genere : $ReportsDir\newman-junit.xml"
} else {
    Write-Output "`nNewman termine avec le code de sortie $exitCode"
}
exit $exitCode
