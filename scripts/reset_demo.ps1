param(
    [switch]$Force
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib\common.ps1")

Assert-DockerReady
$RepoRoot = Get-RepoRoot

if (-not $Force) {
    $ans = Read-Host "Supprimer toutes les prévisions (forecast.*) et les jobs d'import vides/rejetés (les 633 600 observations sont conservées) ? [o/N]"
    if ($ans -notin @("o", "O", "oui", "OUI", "y", "Y")) {
        Write-Host "Annulé."
        exit 0
    }
}

$sqlCounts = @"
SELECT 'forecast.prediction' AS tbl, count(*) FROM forecast.prediction
UNION ALL SELECT 'forecast.predicted_value', count(*) FROM forecast.predicted_value
UNION ALL SELECT 'forecast.comparison', count(*) FROM forecast.comparison
UNION ALL SELECT 'traffic_data.import_job', count(*) FROM traffic_data.import_job
UNION ALL SELECT 'traffic_data.observation', count(*) FROM traffic_data.observation
ORDER BY 1;
"@

Push-Location $RepoRoot
try {
    Write-Step "Compteurs avant réinitialisation"
    $sqlCounts | & docker compose exec -T postgres sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
    if ($LASTEXITCODE -ne 0) { throw "Échec lecture compteurs avant." }

    Write-Step "Réinitialisation des tables de démonstration"
    $sqlReset = @"
BEGIN;
TRUNCATE forecast.prediction RESTART IDENTITY CASCADE;
DELETE FROM traffic_data.import_job WHERE id NOT IN (SELECT DISTINCT import_job_id FROM traffic_data.observation);
COMMIT;
"@
    $sqlReset | & docker compose exec -T postgres sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
    if ($LASTEXITCODE -ne 0) { throw "Échec de la réinitialisation SQL." }

    Write-Step "Compteurs après réinitialisation"
    $sqlCounts | & docker compose exec -T postgres sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
    if ($LASTEXITCODE -ne 0) { throw "Échec lecture compteurs après." }

    $obsCountRaw = ("SELECT count(*) FROM traffic_data.observation;" | & docker compose exec -T postgres sh -c 'PGPASSWORD="$POSTGRES_PASSWORD" psql -tA -U "$POSTGRES_USER" -d "$POSTGRES_DB"' | Out-String).Trim()
    if ([int]$obsCountRaw -ne 633600) {
        Write-Host "AVERTISSEMENT : traffic_data.observation contient $obsCountRaw lignes au lieu de 633600." -ForegroundColor Yellow
    } else {
        Write-Ok "Base réinitialisée : prévisions vidées, 633 600 observations intactes."
    }
} finally {
    Pop-Location
}
