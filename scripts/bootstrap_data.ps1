param(
    [switch]$Force
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "lib\common.ps1")

Assert-DockerReady
$RepoRoot = Get-RepoRoot
$EnvVars = Read-DotEnv -Path (Join-Path $RepoRoot ".env")
$GatewayUrl = Get-GatewayUrl -EnvVars $EnvVars
$Network = Get-ComposeNetwork -RepoRoot $RepoRoot

$AnalystUser = $EnvVars["GATEWAY_ANALYST_USERNAME"]
$AnalystPass = $EnvVars["GATEWAY_ANALYST_PASSWORD"]

# Vérification d'idempotence via Gateway (sans afficher de jeton)
if (-not $Force -and $AnalystUser -and $AnalystPass) {
    $loginTmp = [System.IO.Path]::GetTempFileName()
    try {
        $loginBody = (@{ username = $AnalystUser; password = $AnalystPass } | ConvertTo-Json -Compress)
        [System.IO.File]::WriteAllText($loginTmp, $loginBody, (New-Object System.Text.UTF8Encoding($false)))
        $loginRaw = & curl.exe -s -w "`n%{http_code}" -X POST "$GatewayUrl/api/auth/login" -H "Content-Type: application/json" --data-binary "@$loginTmp"
        $loginLines = $loginRaw -split "`n"
        if ([int]$loginLines[-1].Trim() -eq 200) {
            $token = (($loginLines[0..($loginLines.Length - 2)] -join "`n") | ConvertFrom-Json).accessToken
            $sumRaw = & curl.exe -s -w "`n%{http_code}" -H "Authorization: Bearer $token" "$GatewayUrl/api/observations/summary"
            $sumLines = $sumRaw -split "`n"
            $graphRaw = & curl.exe -s -w "`n%{http_code}" -H "Authorization: Bearer $token" "$GatewayUrl/api/graph"
            $graphLines = $graphRaw -split "`n"

            if ([int]$sumLines[-1].Trim() -eq 200 -and [int]$graphLines[-1].Trim() -eq 200) {
                $obsCount = [int]((($sumLines[0..($sumLines.Length - 2)] -join "`n") | ConvertFrom-Json).observationCount)
                $edgeCount = (($graphLines[0..($graphLines.Length - 2)] -join "`n") | ConvertFrom-Json).edges.Count
                if ($obsCount -eq 633600 -and $edgeCount -eq 456) {
                    Write-Ok "Données déjà prêtes ($obsCount observations, $edgeCount arêtes). Utilisez -Force pour réimporter."
                    exit 0
                }
            }
        }
    } finally {
        Remove-Item -Force $loginTmp -ErrorAction SilentlyContinue
    }
}

$DataDir = Join-Path $RepoRoot "data"
if (-not (Test-Path $DataDir)) {
    New-Item -ItemType Directory -Path $DataDir -Force | Out-Null
}

$ZipUrl = "https://github.com/VeritasYin/STGCN_IJCAI-18/raw/master/dataset/PeMSD7_Full.zip"
$ZipPath = Join-Path $env:TEMP ("PeMSD7_Full_" + [System.Guid]::NewGuid().ToString("N").Substring(0, 8) + ".zip")

# Étape 1 : Téléchargement et extraction des CSV PeMSD7
$sw = [System.Diagnostics.Stopwatch]::StartNew()
Write-Step "1/5 Téléchargement et extraction de PeMSD7_Full.zip dans data/"
try {
    Invoke-WebRequest -Uri $ZipUrl -OutFile $ZipPath -UseBasicParsing
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($ZipPath)
    try {
        foreach ($entryName in @("PeMSD7_W_228.csv", "PeMSD7_V_228.csv")) {
            $entry = $archive.Entries | Where-Object { $_.Name -eq $entryName } | Select-Object -First 1
            if (-not $entry) {
                throw "Fichier $entryName introuvable dans PeMSD7_Full.zip"
            }
            $dest = Join-Path $DataDir $entryName
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $dest, $true)
        }
    } finally {
        $archive.Dispose()
    }
} finally {
    Remove-Item -Force $ZipPath -ErrorAction SilentlyContinue
}

# Vérification des dimensions 228x228 et 12672x228
& docker run --rm -v "${RepoRoot}:/work:ro" -w /work python:3.13-slim python -c "
import csv, sys
def shape(path):
    with open(path, newline='') as f:
        rows = list(csv.reader(f))
    return len(rows), len(rows[0]) if rows else 0
sw = shape('data/PeMSD7_W_228.csv')
sv = shape('data/PeMSD7_V_228.csv')
print(f'PeMSD7_W_228.csv={sw}, PeMSD7_V_228.csv={sv}')
if sw != (228, 228) or sv != (12672, 228):
    sys.exit(1)
"
if ($LASTEXITCODE -ne 0) {
    Write-Fail "Dimensions CSV PeMSD7 invalides."
    exit 1
}
$sw.Stop()
Write-Ok ("CSV PeMSD7 extraits et vérifiés en {0:N1} s" -f $sw.Elapsed.TotalSeconds)

# Étape 2 : Seed du graphe routier
$sw.Restart()
Write-Step "2/5 Initialisation du graphe routier (seed_road_network.py)"
& docker run --rm --network $Network -v "${RepoRoot}:/work:ro" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/seed_road_network.py --api http://road-network-service:8081"
if ($LASTEXITCODE -ne 0) {
    Write-Fail "Échec de seed_road_network.py"
    exit 1
}
$sw.Stop()
Write-Ok ("Graphe routier initialisé en {0:N1} s" -f $sw.Elapsed.TotalSeconds)

# Étape 3 : Génération du CSV long (633 600 lignes)
$sw.Restart()
Write-Step "3/5 Préparation du fichier long (prepare_pemsd7_import.py)"
& docker run --rm --network $Network -v "${RepoRoot}:/work" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/prepare_pemsd7_import.py --api http://road-network-service:8081"
if ($LASTEXITCODE -ne 0) {
    Write-Fail "Échec de prepare_pemsd7_import.py"
    exit 1
}
$sw.Stop()
Write-Ok ("CSV long généré en {0:N1} s" -f $sw.Elapsed.TotalSeconds)

# Étape 4 : Import dans traffic-data-service (réseau Docker interne, sans jeton sur la CLI)
$sw.Restart()
Write-Step "4/5 Importation des 633 600 observations dans traffic-data-service"
$importPy = @'
import http.client, json, sys, uuid

boundary = "----UrbanFlowBoundary" + uuid.uuid4().hex
with open("data/pemsd7_v50_long.csv", "rb") as f:
    csv_bytes = f.read()

head = (
    f"--{boundary}\r\n"
    'Content-Disposition: form-data; name="format"\r\n\r\nCSV\r\n'
    f"--{boundary}\r\n"
    'Content-Disposition: form-data; name="file"; filename="pemsd7_v50_long.csv"\r\n'
    "Content-Type: text/csv\r\n\r\n"
).encode("utf-8")
tail = f"\r\n--{boundary}--\r\n".encode("utf-8")
body = head + csv_bytes + tail

conn = http.client.HTTPConnection("traffic-data-service", 8082, timeout=300)
conn.request("POST", "/api/data/import", body=body, headers={
    "Content-Type": f"multipart/form-data; boundary={boundary}",
    "Content-Length": str(len(body)),
})
resp = conn.getresponse()
raw = resp.read().decode("utf-8")
print(f"HTTP {resp.status}: {raw}")
if resp.status not in (200, 201):
    sys.exit(1)
data = json.loads(raw)
if data.get("status") != "COMPLETED" or data.get("importedRows") != 633600 or data.get("rejectedRows") != 0:
    sys.exit(1)
'@
$importPy | & docker run --rm -i --network $Network -v "${RepoRoot}:/work:ro" -w /work python:3.13-slim python -
if ($LASTEXITCODE -ne 0) {
    Write-Fail "Échec de l'importation dans traffic-data-service."
    exit 1
}
$sw.Stop()
Write-Ok ("Importation terminée en {0:N1} s" -f $sw.Elapsed.TotalSeconds)

# Étape 5 : Vérification des données importées
$sw.Restart()
Write-Step "5/5 Vérification des données importées (verify_traffic_data.py)"
& docker run --rm --network $Network -v "${RepoRoot}:/work:ro" -w /work python:3.13-slim sh -c "pip install -q numpy && python scripts/verify_traffic_data.py --api http://traffic-data-service:8082"
if ($LASTEXITCODE -ne 0) {
    Write-Fail "Échec de verify_traffic_data.py"
    exit 1
}
$sw.Stop()
Write-Ok ("Vérification réussie en {0:N1} s" -f $sw.Elapsed.TotalSeconds)
