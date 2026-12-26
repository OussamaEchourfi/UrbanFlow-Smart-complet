<#
.SYNOPSIS
  Verification automatisee de la resilience Resilience4j (Retry + CircuitBreaker) de traffic-forecast-service.

.DESCRIPTION
  1. Arrete le conteneur ai-inference (docker compose stop ai-inference).
  2. Envoie 4 requetes POST /api/predictions successives :
     - observe HTTP 503 AI_UNAVAILABLE puis, apres ouverture du disjoncteur, HTTP 503 CIRCUIT_OPEN ;
     - consulte GET /api/predictions?status=FAILED pour lister les echecs archives en base.
  3. Redemarre ai-inference (docker compose start ai-inference), attend l'etat healthy (jusqu'a 3 min),
     patiente 15 s (waitDurationInOpenState), puis verifie le retour a HTTP 201 (circuit referme).
#>

$ErrorActionPreference = "Stop"
$BaseUrl = "http://localhost:8083"
$Payload = '{"sensorId":1,"modelType":"GCN_LSTM","referenceTime":"2012-06-07T13:30:00Z"}'

function Invoke-PredictionCall {
    param([string]$Label)
    $tmpFile = [System.IO.Path]::GetTempFileName()
    try {
        [System.IO.File]::WriteAllText($tmpFile, $Payload, (New-Object System.Text.UTF8Encoding($false)))
        $raw = & curl.exe -s -w "`n%{http_code}" -X POST "$BaseUrl/api/predictions" -H "Content-Type: application/json" --data-binary "@$tmpFile"
        $lines = $raw -split "`n"
        $httpCode = [int]$lines[-1].Trim()
        $bodyText = ($lines[0..($lines.Length - 2)] -join "`n").Trim()
        $parsed = $null
        try { $parsed = $bodyText | ConvertFrom-Json } catch {}

        if ($httpCode -eq 201 -and $null -ne $parsed) {
            Write-Host ("[$Label] HTTP $httpCode | status=$($parsed.status) | predictionId=$($parsed.id) | modelVersion=$($parsed.modelVersion) | latencyMs=$($parsed.latencyMs)")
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

Write-Output "=== ETAPE 1 : Arret de ai-inference ==="
& docker compose stop ai-inference

Write-Output "`n=== ETAPE 2 : 4 appels POST /api/predictions successifs (declenchement AI_UNAVAILABLE puis CIRCUIT_OPEN) ==="
for ($i = 1; $i -le 4; $i++) {
    $null = Invoke-PredictionCall -Label "Call #$i"
}

Write-Output "`n=== Verification de l'archivage : GET /api/predictions?status=FAILED&size=10 ==="
$failedRaw = & curl.exe -s "$BaseUrl/api/predictions?status=FAILED&size=10"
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

Write-Output "`n=== Verification de reprise (refermeture du circuit -> HTTP 201) ==="
$r1 = Invoke-PredictionCall -Label "Recovery #1 (HALF_OPEN)"
$r2 = Invoke-PredictionCall -Label "Recovery #2 (CLOSED)"

if ($r1.HttpCode -eq 201 -and $r2.HttpCode -eq 201) {
    Write-Output "`nRESILIENCE TEST RESULT : PASS"
    exit 0
} else {
    Write-Error "Echec de reprise apres ouverture du circuit."
    exit 1
}
