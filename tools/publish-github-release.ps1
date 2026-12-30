param(
    [Parameter(Mandatory = $true)][string]$ReleaseDir,
    [string]$Repo = "mmyy1793890844/bilitv-native",
    [string]$TokenFile = "",
    [string]$Notes = "",
    [string]$TargetCommitish = "source"
)
$ErrorActionPreference = "Stop"

function Log([string]$m) { Write-Host ("[" + (Get-Date -Format "HH:mm:ss") + "] " + $m) }
function Fail([string]$m) { Write-Error $m; exit 1 }

$ReleaseDir = (Resolve-Path -LiteralPath $ReleaseDir).Path
$ManifestPath = Join-Path $ReleaseDir "update.json"
if (-not (Test-Path -LiteralPath $ManifestPath)) { Fail "update.json not found in $ReleaseDir" }

$rawManifest = [IO.File]::ReadAllBytes($ManifestPath)
if ($rawManifest.Length -ge 3 -and $rawManifest[0] -eq 0xEF -and $rawManifest[1] -eq 0xBB -and $rawManifest[2] -eq 0xBF) {
    Fail "update.json must be UTF-8 without BOM"
}
$manifest = [Text.Encoding]::UTF8.GetString($rawManifest) | ConvertFrom-Json
$tag = [string]$manifest.tag
if ($tag -notmatch '^v\d') { Fail "invalid tag in update.json: $tag" }
$apkName = [string]$manifest.apk.name
$apkPath = Join-Path $ReleaseDir $apkName
if (-not (Test-Path -LiteralPath $apkPath)) { Fail "APK not found: $apkPath" }

$apkInfo = Get-Item -LiteralPath $apkPath
$apkSha = (Get-FileHash -LiteralPath $apkPath -Algorithm SHA256).Hash.ToLowerInvariant()
if ($apkInfo.Length -ne [long]$manifest.apk.size) { Fail "APK size mismatch: file=$($apkInfo.Length) manifest=$($manifest.apk.size)" }
if ($apkSha -ne ([string]$manifest.apk.sha256).ToLowerInvariant()) { Fail "APK sha256 mismatch" }
Log "local APK OK: $apkName ($($apkInfo.Length) bytes, sha256=$($apkSha.Substring(0,16))...)"

# ---- token ----
$Token = $env:GITHUB_TOKEN
if (-not $Token) { $Token = $env:GH_TOKEN }
if (-not $Token) {
    if (-not $TokenFile) { Fail "set GITHUB_TOKEN/GH_TOKEN or pass -TokenFile (token file path stays outside the repo)" }
    if (-not (Test-Path -LiteralPath $TokenFile)) { Fail "GitHub token file not found: $TokenFile" }
    $credText = [IO.File]::ReadAllText($TokenFile, [Text.Encoding]::UTF8)
    if ($credText -notmatch '(github_pat_[A-Za-z0-9_]+|ghp_[A-Za-z0-9]+)') { Fail "no GitHub token in $TokenFile" }
    $Token = $Matches[1]
}
$auth = @{
    Authorization = "Bearer $Token"
    Accept = "application/vnd.github+json"
    "User-Agent" = "bilitv-release"
}
$me = Invoke-RestMethod -Uri "https://api.github.com/user" -Headers $auth -TimeoutSec 30
Log "GitHub token owner: $($me.login)"

# ---- release ----
$releaseNotes = if ($Notes) { $Notes } elseif ($manifest.notes) { [string]$manifest.notes } else { "BiliTV Native $($manifest.versionName) (versionCode $($manifest.versionCode))" }
$releaseName = "BiliTV Native $($manifest.versionName)"
$release = $null
try {
    $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$tag" -Headers $auth -TimeoutSec 30
    Log "release exists (id $($release.id)), reusing"
    $patch = @{ name = $releaseName; body = $releaseNotes; draft = $false; prerelease = $false } | ConvertTo-Json -Depth 5
    $release = Invoke-RestMethod -Method Patch -Uri "https://api.github.com/repos/$Repo/releases/$($release.id)" -Headers $auth -Body $patch -ContentType "application/json" -TimeoutSec 30
} catch {
    if ($_.Exception.Response.StatusCode.value__ -ne 404) { throw }
    $body = @{ tag_name = $tag; target_commitish = $TargetCommitish; name = $releaseName; body = $releaseNotes; draft = $false; prerelease = $false } | ConvertTo-Json -Depth 5
    $release = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$Repo/releases" -Headers $auth -Body $body -ContentType "application/json" -TimeoutSec 30
    Log "release created (id $($release.id))"
}
$releaseId = $release.id

# remove same-name assets when re-uploading
foreach ($asset in @($release.assets)) {
    if ($asset.name -in @($apkName, "update.json")) {
        Invoke-RestMethod -Method Delete -Uri "https://api.github.com/repos/$Repo/releases/assets/$($asset.id)" -Headers $auth -TimeoutSec 30 | Out-Null
        Log "deleted old asset: $($asset.name)"
    }
}

$files = @(
    @{ Path = $apkPath; Name = $apkName; ContentType = "application/octet-stream" },
    @{ Path = $ManifestPath; Name = "update.json"; ContentType = "application/json" }
)
foreach ($f in $files) {
    $bytes = [IO.File]::ReadAllBytes($f.Path)
    $uploadHeaders = @{
        Authorization = "Bearer $Token"
        Accept = "application/vnd.github+json"
        "User-Agent" = "bilitv-release"
    }
    $uri = "https://uploads.github.com/repos/$Repo/releases/$releaseId/assets?name=$($f.Name)"
    $up = Invoke-RestMethod -Method Post -Uri $uri -Headers $uploadHeaders -Body $bytes -ContentType $f.ContentType -TimeoutSec 300
    Log "uploaded: $($up.name) ($($up.size) bytes)"
}

# ---- verify ----
$relAfter = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$tag" -Headers $auth -TimeoutSec 30
foreach ($name in @($apkName, "update.json")) {
    $a = $relAfter.assets | Where-Object { $_.name -eq $name } | Select-Object -First 1
    if (-not $a) { Fail "asset missing after upload: $name" }
    Log "remote asset: $($a.name) size=$($a.size) state=$($a.state)"
}
$relApk = $relAfter.assets | Where-Object { $_.name -eq $apkName } | Select-Object -First 1
if ([long]$relApk.size -ne $apkInfo.Length) { Fail "remote APK size mismatch" }

$downloadUrl = "https://github.com/$Repo/releases/download/$tag/$apkName"
$tmpFile = Join-Path $env:TEMP ("bilitv-github-verify-" + [guid]::NewGuid().ToString("N") + ".apk")
try {
    Invoke-WebRequest -Uri $downloadUrl -OutFile $tmpFile -UseBasicParsing -TimeoutSec 300
    $remoteSha = (Get-FileHash -LiteralPath $tmpFile -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($remoteSha -ne $apkSha) { Fail "downloaded APK sha256 mismatch: $remoteSha" }
    Log "download verify OK: sha256=$($remoteSha.Substring(0,16))..."
} finally {
    Remove-Item -LiteralPath $tmpFile -Force -ErrorAction SilentlyContinue
}

$latestOk = $false
for ($i = 0; $i -lt 6; $i++) {
    try {
        $latestBytes = (Invoke-WebRequest -Uri "https://github.com/$Repo/releases/latest/download/update.json" -UseBasicParsing -TimeoutSec 60).Content
        if ($latestBytes -is [byte[]]) { $latestText = [Text.Encoding]::UTF8.GetString($latestBytes) } else { $latestText = [string]$latestBytes }
        $latest = $latestText | ConvertFrom-Json
        if ($latest.tag -eq $tag -and [int]$latest.versionCode -eq [int]$manifest.versionCode) {
            Log "latest update.json OK: tag=$($latest.tag) versionCode=$($latest.versionCode)"
            $latestOk = $true
            break
        }
        Log "latest still points to tag=$($latest.tag) versionCode=$($latest.versionCode), retrying..."
    } catch {
        Log "latest check failed: $($_.Exception.Message)"
    }
    Start-Sleep -Seconds 10
}
if (-not $latestOk) { Fail "releases/latest/download/update.json did not update to $tag" }
Log "GitHub release publish complete: https://github.com/$Repo/releases/tag/$tag"