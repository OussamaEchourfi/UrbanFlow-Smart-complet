# Bibliothèque partagée pour les scripts PowerShell UrbanFlow Smart (PowerShell 5.1+ et 7+)

function Write-Step {
    param([Parameter(Mandatory = $true)][string]$Message)
    Write-Host "`n==> $Message" -ForegroundColor Cyan
}

function Write-Ok {
    param([Parameter(Mandatory = $true)][string]$Message)
    Write-Host "[OK] $Message" -ForegroundColor Green
}

function Write-Fail {
    param([Parameter(Mandatory = $true)][string]$Message)
    Write-Host "[KO] $Message" -ForegroundColor Red
}

function Get-RepoRoot {
    # scripts/lib/common.ps1 -> remonte de 2 niveaux
    return (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
}

function Assert-DockerReady {
    $null = & docker info --format "{{.ServerVersion}}" 2>$null
    if ($LASTEXITCODE -ne 0) {
        Write-Fail "Docker n'est pas disponible ou Docker Desktop n'est pas démarré."
        throw "Docker indisponible. Démarrez Docker Desktop puis réessayez."
    }
}

function Read-DotEnv {
    param([string]$Path)
    if (-not $Path) {
        $Path = Join-Path (Get-RepoRoot) ".env"
    }
    $vars = @{}
    if (Test-Path $Path) {
        foreach ($line in (Get-Content -Path $Path -Encoding UTF8)) {
            $trimmed = $line.Trim()
            if ($trimmed.Length -gt 0 -and -not $trimmed.StartsWith("#") -and $trimmed.Contains("=")) {
                $idx = $trimmed.IndexOf("=")
                $k = $trimmed.Substring(0, $idx).Trim()
                $v = $trimmed.Substring($idx + 1).Trim()
                $vars[$k] = $v
            }
        }
    }
    return $vars
}

function Get-GatewayUrl {
    param([hashtable]$EnvVars)
    if (-not $EnvVars) {
        $EnvVars = Read-DotEnv
    }
    $port = if ($env:GATEWAY_HOST_PORT) {
        $env:GATEWAY_HOST_PORT
    } elseif ($EnvVars.ContainsKey("GATEWAY_HOST_PORT") -and $EnvVars["GATEWAY_HOST_PORT"]) {
        $EnvVars["GATEWAY_HOST_PORT"]
    } else {
        "8080"
    }
    return "http://localhost:$port"
}

function Get-ComposeNetwork {
    param([string]$RepoRoot)
    if (-not $RepoRoot) {
        $RepoRoot = Get-RepoRoot
    }

    Push-Location $RepoRoot
    try {
        # 1. Méthode principale : inspecter le conteneur postgres du projet Compose courant
        $pgCid = (& docker compose ps -q postgres 2>$null | Select-Object -First 1)
        if ($pgCid) {
            $pgCid = $pgCid.Trim()
            if ($pgCid) {
                $netNames = (& docker inspect --format "{{range `$k, `$v := .NetworkSettings.Networks}}{{`$k}}`n{{end}}" $pgCid 2>$null) -split "`n" |
                    ForEach-Object { $_.Trim() } |
                    Where-Object { $_ }
                $preferred = $netNames | Where-Object { $_ -like "*urbanflow-net*" } | Select-Object -First 1
                if ($preferred) { return $preferred }
                if ($netNames.Count -gt 0) { return $netNames[0] }
            }
        }

        # 2. Repli : rechercher le réseau Compose par label com.docker.compose.project + network=urbanflow-net
        $projName = (Split-Path -Leaf $RepoRoot).ToLowerInvariant() -replace '[^a-z0-9_-]', ''
        if ($projName) {
            $netByLabel = (& docker network ls --filter "label=com.docker.compose.project=$projName" --filter "label=com.docker.compose.network=urbanflow-net" --format "{{.Name}}" 2>$null | Select-Object -First 1)
            if ($netByLabel -and $netByLabel.Trim()) {
                return $netByLabel.Trim()
            }
        }

        # 3. Second repli : réseau labellisé urbanflow-net hors CI
        $anyNet = (& docker network ls --filter "label=com.docker.compose.network=urbanflow-net" --format "{{.Name}}" 2>$null | Where-Object { $_ -and $_ -notlike "urbanflow-ci*" } | Select-Object -First 1)
        if ($anyNet -and $anyNet.Trim()) {
            return $anyNet.Trim()
        }
    } finally {
        Pop-Location
    }

    throw "Réseau Docker du projet introuvable. La pile n'est pas démarrée (lancez 'powershell -File scripts/demo_start.ps1' ou 'docker compose up -d')."
}
