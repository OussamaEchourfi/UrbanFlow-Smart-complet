param(
    [string[]]$Profiles = @("baseline", "load", "stress25", "stress50"),
    [string]$Network = "proj_jeedeeplearning_urbanflow-net",
    [switch]$SkipCleanup,
    [switch]$SkipDockerStats,
    [int]$CooldownSeconds = 30
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$EnvFilePath = Join-Path $RepoRoot ".env"
$JMeterDir = Join-Path $RepoRoot "tests\jmeter"
$ReportsDir = Join-Path $JMeterDir "reports"

# 1. Lecture .env (sans afficher de mot de passe)
$EnvVars = @{}
if (Test-Path $EnvFilePath) {
    foreach ($line in (Get-Content $EnvFilePath)) {
        $trimmed = $line.Trim()
        if ($trimmed.Length -gt 0 -and -not $trimmed.StartsWith("#") -and $trimmed.Contains("=")) {
            $idx = $trimmed.IndexOf("=")
            $EnvVars[$trimmed.Substring(0, $idx).Trim()] = $trimmed.Substring($idx + 1).Trim()
        }
    }
}

$AnalystUser = if ($env:GATEWAY_ANALYST_USERNAME) { $env:GATEWAY_ANALYST_USERNAME } else { $EnvVars["GATEWAY_ANALYST_USERNAME"] }
$AnalystPass = if ($env:GATEWAY_ANALYST_PASSWORD) { $env:GATEWAY_ANALYST_PASSWORD } else { $EnvVars["GATEWAY_ANALYST_PASSWORD"] }
$GatewayHostPort = if ($env:GATEWAY_HOST_PORT) { $env:GATEWAY_HOST_PORT } elseif ($EnvVars["GATEWAY_HOST_PORT"]) { $EnvVars["GATEWAY_HOST_PORT"] } else { "8080" }
$GatewayLocalUrl = "http://localhost:$GatewayHostPort"

if (-not $AnalystUser -or -not $AnalystPass) {
    Write-Error "GATEWAY_ANALYST_USERNAME et GATEWAY_ANALYST_PASSWORD requis dans .env."
    exit 1
}

# Verification des 7 conteneurs healthy
$expectedServices = @(
    "postgres", "ai-inference", "road-network-service",
    "traffic-data-service", "traffic-forecast-service", "api-gateway", "frontend"
)
foreach ($svc in $expectedServices) {
    $cid = (& docker compose ps -q $svc).Trim()
    if (-not $cid) {
        Write-Error "Service '$svc' non demarre. Lancez 'docker compose up -d' avant."
        exit 1
    }
    $health = (& docker inspect --format "{{.State.Health.Status}}" $cid).Trim()
    if ($health -ne "healthy") {
        Write-Error "Service '$svc' n'est pas healthy (etat actuel : $health)."
        exit 1
    }
}
Write-Output "=== 7 conteneurs healthy confirmes ==="

# Build image JMeter + generation des CSV
& docker build -t urbanflow-jmeter:5.6.3 $JMeterDir | Out-Null
& docker run --rm -v "${RepoRoot}:/work" -w /work python:3.13-slim python scripts/gen_jmeter_data.py

$TestStartUtc = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
Write-Output "Debut campagne JMeter UTC : $TestStartUtc"

$DockerCpus = (& docker info --format "{{.NCPU}}").Trim()
$DockerMemBytes = [long]((& docker info --format "{{.MemTotal}}").Trim())
$DockerRamGiB = ("{0:N2} GiB" -f ($DockerMemBytes / 1GB))

$ProfileConfigs = @{
    "warmup"   = @{ Readers = 1;  Forecasts = 1;  RampUp = 5;  Duration = 20  }
    "baseline" = @{ Readers = 1;  Forecasts = 1;  RampUp = 5;  Duration = 60  }
    "load"     = @{ Readers = 6;  Forecasts = 4;  RampUp = 20; Duration = 120 }
    "stress25" = @{ Readers = 15; Forecasts = 10; RampUp = 30; Duration = 120 }
    "stress50" = @{ Readers = 30; Forecasts = 20; RampUp = 30; Duration = 120 }
}

function Wait-ServiceHealthy {
    param([string]$ServiceName, [int]$MaxSec = 180)
    $cid = (& docker compose ps -q $ServiceName).Trim()
    $dl = (Get-Date).AddSeconds($MaxSec)
    while ((Get-Date) -lt $dl) {
        $st = (& docker inspect --format "{{.State.Health.Status}}" $cid).Trim()
        if ($st -eq "healthy") { return $true }
        Start-Sleep -Seconds 3
    }
    return $false
}

function Invoke-JMeterProfile {
    param([string]$ProfileName, [hashtable]$Cfg)

    $profDir = Join-Path $ReportsDir $ProfileName
    if (Test-Path $profDir) {
        Remove-Item -Recurse -Force $profDir
    }
    $htmlDir = Join-Path $profDir "html"
    New-Item -ItemType Directory -Path $profDir -Force | Out-Null

    Write-Output "`n====================================================================="
    Write-Output "PROFIL '$ProfileName' : Lecteurs=$($Cfg.Readers), Previsionnistes=$($Cfg.Forecasts), RampUp=$($Cfg.RampUp)s, Duree=$($Cfg.Duration)s"
    Write-Output "====================================================================="

    $statsJob = $null
    if (-not $SkipDockerStats -and $ProfileName -ne "warmup") {
        $statsCsv = Join-Path $profDir "docker-stats.csv"
        "timestamp,name,cpu,mem" | Out-File -FilePath $statsCsv -Encoding utf8
        $statsJob = Start-Job -ScriptBlock {
            param($csvPath)
            while ($true) {
                $ts = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
                $lines = & docker stats --no-stream --format "{{.Name}},{{.CPUPerc}},{{.MemUsage}}" 2>$null
                foreach ($l in $lines) {
                    if ($l) { Add-Content -Path $csvPath -Value "$ts,$l" }
                }
                Start-Sleep -Seconds 5
            }
        } -ArgumentList $statsCsv
    }

    $credsFile = Join-Path $env:TEMP ("urbanflow-jmeter-creds-" + [System.Guid]::NewGuid().ToString("N") + ".properties")
    try {
        [System.IO.File]::WriteAllText($credsFile, "analystUsername=$AnalystUser`nanalystPassword=$AnalystPass`n", (New-Object System.Text.UTF8Encoding($false)))
        $currentUser = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
        & icacls $credsFile /inheritance:r /grant:r "${currentUser}:(R,W)" | Out-Null

        Write-Output "Lancement JMeter (identifiants via -q fichier temporaire :ro) : urbanflow-jmeter:5.6.3 -n -t UrbanFlow.jmx -JreaderUsers=$($Cfg.Readers) -JforecastUsers=$($Cfg.Forecasts) -JrampUp=$($Cfg.RampUp) -Jduration=$($Cfg.Duration)"
        & docker run --rm `
            --network $Network `
            -v "${JMeterDir}:/work" `
            -v "${credsFile}:/tmp/creds.properties:ro" `
            -w /work `
            urbanflow-jmeter:5.6.3 `
            -n -t UrbanFlow.jmx `
            -q /tmp/creds.properties `
            -l "reports/$ProfileName/results.jtl" `
            -e -o "reports/$ProfileName/html" `
            -j "reports/$ProfileName/jmeter.log" `
            -Jhost=api-gateway `
            -Jport=8080 `
            "-JreaderUsers=$($Cfg.Readers)" `
            "-JforecastUsers=$($Cfg.Forecasts)" `
            "-JrampUp=$($Cfg.RampUp)" `
            "-Jduration=$($Cfg.Duration)"
    } finally {
        Remove-Item -Force $credsFile -ErrorAction SilentlyContinue
        if ($null -ne $statsJob) {
            Stop-Job $statsJob -ErrorAction SilentlyContinue
            Remove-Job $statsJob -Force -ErrorAction SilentlyContinue
        }
    }

    if ($ProfileName -eq "warmup") {
        Remove-Item -Recurse -Force $profDir -ErrorAction SilentlyContinue
    }
}

function Wait-CooldownAndRecovery {
    param([int]$Seconds)
    if ($Seconds -gt 0) {
        Write-Output "Pause de recuperation ($Seconds s)..."
        Start-Sleep -Seconds $Seconds
    }
    $loginTmp = [System.IO.Path]::GetTempFileName()
    try {
        $loginBody = (@{ username = $AnalystUser; password = $AnalystPass } | ConvertTo-Json -Compress)
        [System.IO.File]::WriteAllText($loginTmp, $loginBody, (New-Object System.Text.UTF8Encoding($false)))
        $tok = ((& curl.exe -s -X POST "$GatewayLocalUrl/api/auth/login" -H "Content-Type: application/json" --data-binary "@$loginTmp") | ConvertFrom-Json).accessToken

        $dl = (Get-Date).AddSeconds(120)
        $recovered = $false
        while ((Get-Date) -lt $dl) {
            $gwHealth = (& curl.exe -s -o NUL -w "%{http_code}" "$GatewayLocalUrl/actuator/health").Trim()
            $predTmp = [System.IO.Path]::GetTempFileName()
            [System.IO.File]::WriteAllText($predTmp, '{"sensorId":1,"modelType":"GCN_LSTM","referenceTime":"2012-06-07T13:30:00Z"}', (New-Object System.Text.UTF8Encoding($false)))
            $predCode = (& curl.exe -s -o NUL -w "%{http_code}" -X POST "$GatewayLocalUrl/api/predictions" -H "Content-Type: application/json" -H "Authorization: Bearer $tok" --data-binary "@$predTmp").Trim()
            Remove-Item -Force $predTmp -ErrorAction SilentlyContinue
            if ($gwHealth -eq "200" -and $predCode -eq "201") {
                $recovered = $true
                Write-Output "Recuperation confirmee : Gateway health=200, POST /api/predictions=201."
                break
            }
            Start-Sleep -Seconds 5
        }
        if (-not $recovered) {
            Write-Warning "La sonde de recuperation n'a pas atteint 201 dans les 120 s."
        }
    } finally {
        Remove-Item -Force $loginTmp -ErrorAction SilentlyContinue
    }
}

$loadExitCode = 0

try {
    # 2. Activation du mode perf (rate limit desactive)
    Write-Output "`n=== Activation du mode perf sur api-gateway ==="
    & docker compose -f docker-compose.yml -f docker-compose.perf.yml up -d api-gateway
    if (-not (Wait-ServiceHealthy -ServiceName "api-gateway" -MaxSec 180)) {
        throw "api-gateway n'est pas devenu healthy en mode perf."
    }

    # Verification 30 logins rapides sans 429
    $loginTmp = [System.IO.Path]::GetTempFileName()
    try {
        $loginBody = (@{ username = $AnalystUser; password = $AnalystPass } | ConvertTo-Json -Compress)
        [System.IO.File]::WriteAllText($loginTmp, $loginBody, (New-Object System.Text.UTF8Encoding($false)))
        $got429 = $false
        for ($i = 1; $i -le 30; $i++) {
            $c = (& curl.exe -s -o NUL -w "%{http_code}" -X POST "$GatewayLocalUrl/api/auth/login" -H "Content-Type: application/json" --data-binary "@$loginTmp").Trim()
            if ($c -eq "429") { $got429 = $true; break }
        }
        if ($got429) { throw "429 recu alors que le limiteur devrait etre desactive." }
        Write-Output "Verification 30 logins rapides sans 429 : OK."
    } finally {
        Remove-Item -Force $loginTmp -ErrorAction SilentlyContinue
    }

    # 3. Warmup puis profils
    Invoke-JMeterProfile -ProfileName "warmup" -Cfg $ProfileConfigs["warmup"]
    Wait-CooldownAndRecovery -Seconds 10

    foreach ($prof in $Profiles) {
        if (-not $ProfileConfigs.ContainsKey($prof)) {
            throw "Profil inconnu : $prof"
        }
        Invoke-JMeterProfile -ProfileName $prof -Cfg $ProfileConfigs[$prof]
        Wait-CooldownAndRecovery -Seconds $CooldownSeconds
    }

    # 4. Verification des seuils (profil load)
    if ($Profiles -contains "load") {
        & docker run --rm -v "${RepoRoot}:/work:ro" -w /work python:3.13-slim python scripts/check_jmeter_thresholds.py --profile load
        $loadExitCode = $LASTEXITCODE
    }

    # 5. Resume RESULTS.md
    & docker run --rm -v "${RepoRoot}:/work" -w /work python:3.13-slim python scripts/summarize_jmeter.py --profiles $Profiles --cpus "$DockerCpus" --ram "$DockerRamGiB"

    # Comptage des predictions FAILED archivees pendant le test (avant nettoyage)
    Write-Output "`n=== Predictions archivees pendant la campagne (depuis $TestStartUtc) ==="
    & docker compose exec -T postgres psql -U urbanflow_admin -d urbanflow -c "SELECT status, error_code, count(*) FROM forecast.prediction WHERE requested_at >= '$TestStartUtc' GROUP BY 1,2 ORDER BY 1,2;"
} finally {
    # 6. Retablissement obligatoire de la Gateway normale + nettoyage base
    Write-Output "`n=== Retablissement de api-gateway (mode normal avec rate-limit) ==="
    & docker compose up -d api-gateway
    $null = Wait-ServiceHealthy -ServiceName "api-gateway" -MaxSec 180
    $gwCid = (& docker compose ps -q api-gateway).Trim()
    $rateVal = (& docker exec $gwCid printenv RATE_LIMIT_API_PER_MINUTE).Trim()
    Write-Output "RATE_LIMIT_API_PER_MINUTE actif dans api-gateway : $rateVal"

    if (-not $SkipCleanup) {
        Write-Output "=== Nettoyage des predictions creees depuis $TestStartUtc ==="
        & docker compose exec -T postgres psql -U urbanflow_admin -d urbanflow -c "DELETE FROM forecast.prediction WHERE requested_at >= '$TestStartUtc';"
        & docker compose exec -T postgres psql -U urbanflow_admin -d urbanflow -c "SELECT count(*) AS predictions_restantes FROM forecast.prediction; SELECT count(*) AS observations_restantes FROM traffic_data.observation;"
    }
}

exit $loadExitCode
