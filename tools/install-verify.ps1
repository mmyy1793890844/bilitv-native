param(
    [Parameter(Mandatory = $true)][string]$Apk,
    [Parameter(Mandatory = $true)][long]$ExpectedCode,
    [string]$ExpectedName = "",
    [string]$Serial = "",
    [ValidateSet("Preflight", "Adb", "External")][string]$Mode = "Preflight",
    [string]$InstallerLog = "",
    [string]$ExpectedFirstInstall = "",
    [long]$PreviousCode = 0,
    [int]$WaitSeconds = 60,
    [string]$AdbPath = "",
    [string]$AaptPath = ""
)
$ErrorActionPreference = "Stop"

function Fail([int]$code, [string]$reason) {
    Write-Output "RESULT=FAIL"
    Write-Output "REASON=$reason"
    exit $code
}

if (-not (Test-Path -LiteralPath $Apk)) { Fail 2 "APK_NOT_FOUND" }
if (-not $AdbPath) {
    $AdbPath = if ($env:ADB_PATH) { $env:ADB_PATH } elseif ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" } else { "adb" }
}
if (-not $AaptPath) {
    $AaptPath = if ($env:AAPT_PATH) { $env:AAPT_PATH } elseif ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "build-tools\36.0.0\aapt.exe" } else { "aapt" }
}
if (-not (Test-Path -LiteralPath $AdbPath)) { Fail 2 "ADB_NOT_FOUND" }
if (-not (Test-Path -LiteralPath $AaptPath)) { Fail 2 "AAPT_NOT_FOUND" }
$SerialArgs = if ($Serial) { @("-s", $Serial) } else { @() }

function AdbShell([string]$command) {
    $output = & $AdbPath @SerialArgs shell $command 2>&1
    if ($LASTEXITCODE -ne 0) { throw "adb shell failed: $command" }
    return ($output -join "`n")
}

$badgingApk = Join-Path $env:TEMP ("install-verify-apk-" + [guid]::NewGuid().ToString("N") + ".apk")
Copy-Item -LiteralPath $Apk -Destination $badgingApk -Force
try {
    $badging = (& $AaptPath dump badging $badgingApk 2>&1) -join "`n"
} finally {
    Remove-Item -LiteralPath $badgingApk -Force -ErrorAction SilentlyContinue
}
$packageLine = [regex]::Match($badging, "package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'")
if (-not $packageLine.Success) { Fail 2 "APK_METADATA_UNREADABLE" }
$packageName = $packageLine.Groups[1].Value
$apkCode = [long]$packageLine.Groups[2].Value
$apkName = $packageLine.Groups[3].Value
$localHash = (Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant()

Write-Output "PACKAGE=$packageName"
Write-Output "APK_CODE=$apkCode"
Write-Output "APK_NAME=$apkName"
Write-Output "APK_SHA256=$localHash"
if ($apkCode -ne $ExpectedCode) { Fail 20 "APK_VERSION_CODE_MISMATCH expected=$ExpectedCode actual=$apkCode" }
if ($ExpectedName -and $apkName -ne $ExpectedName) { Fail 20 "APK_VERSION_NAME_MISMATCH expected=$ExpectedName actual=$apkName" }

$dump = AdbShell "dumpsys package $packageName"
$installedCode = $null
$installedName = ""
$installedPath = ""
$firstInstall = ""
if ($dump -match "versionCode=(\d+)") { $installedCode = [long]$Matches[1] }
if ($dump -match "versionName=([^\s]+)") { $installedName = $Matches[1] }
if ($dump -match "codePath=([^\r\n]+)") { $installedPath = $Matches[1].Trim() }
if ($dump -match "firstInstallTime=([^\r\n]+)") { $firstInstall = $Matches[1].Trim() }
Write-Output "INSTALLED_CODE=$installedCode"
Write-Output "INSTALLED_NAME=$installedName"
Write-Output "INSTALLED_PATH=$installedPath"
Write-Output "FIRST_INSTALL=$firstInstall"

if ($Mode -ne "External" -and $null -ne $installedCode -and $ExpectedCode -le $installedCode) {
    Fail 21 "VERSION_NOT_STRICTLY_INCREASING installed=$installedCode candidate=$ExpectedCode"
}
if ($PreviousCode -gt 0 -and $ExpectedCode -le $PreviousCode) {
    Fail 21 "VERSION_NOT_STRICTLY_INCREASING previous=$PreviousCode candidate=$ExpectedCode"
}
if ($ExpectedFirstInstall -and $firstInstall -and $ExpectedFirstInstall -ne $firstInstall) {
    Fail 22 "FIRST_INSTALL_TIME_CHANGED expected=$ExpectedFirstInstall actual=$firstInstall"
}

if ($Mode -eq "Preflight") {
    Write-Output "STRICT_VERSION=PASS"
    Write-Output "INSTALL_SKIPPED=preflight"
    Write-Output "RESULT=PASS"
    exit 0
}

if ($Mode -eq "Adb") {
    $installOutput = (& $AdbPath @SerialArgs install -r -t $Apk 2>&1) -join "`n"
    Write-Output "ADB_INSTALL_OUTPUT=$installOutput"
    # Command output is recorded but never used as proof.
    if ($LASTEXITCODE -ne 0 -or $installOutput -notmatch "Success") {
        Fail 23 "ADB_INSTALL_COMMAND_FAILED"
    }
} else {
    if (-not $InstallerLog -or -not (Test-Path -LiteralPath $InstallerLog)) {
        Fail 24 "INSTALLER_LOG_REQUIRED"
    }
    $logText = Get-Content -LiteralPath $InstallerLog -Raw
    if ($logText -notmatch [regex]::Escape($packageName)) {
        Fail 24 "INSTALLER_LOG_PACKAGE_MISSING"
    }
    $commit = [regex]::Match($logText, "PackageInstallerSession.{0,200}(Commit|commit|Marking session.{0,80}as applied)")
    $success = [regex]::Match($logText, "PackageManager.{0,200}(Success|success|install.*completed)|PACKAGE_REPLACED")
    $failure = [regex]::Match($logText, "INSTALL_FAILED|Install failed|PackageInstallerSession.{0,200}(abandon|Abandon)")
    Write-Output "INSTALLER_COMMIT_EVIDENCE=$($commit.Success)"
    Write-Output "INSTALLER_SUCCESS_EVIDENCE=$($success.Success)"
    Write-Output "INSTALLER_FAILURE_EVIDENCE=$($failure.Success)"
    if ($failure.Success) { Fail 24 "INSTALLER_REPORTED_FAILURE" }
    if (-not $commit.Success -or -not $success.Success) { Fail 24 "INSTALLER_RESULT_INCOMPLETE" }
}

$endsAt = (Get-Date).AddSeconds($WaitSeconds)
do {
    $dump = AdbShell "dumpsys package $packageName"
    if ($dump -match "versionCode=(\d+)") { $installedCode = [long]$Matches[1] } else { $installedCode = $null }
    if ($dump -match "versionName=([^\s]+)") { $installedName = $Matches[1] }
    if ($dump -match "codePath=([^\r\n]+)") { $installedPath = $Matches[1].Trim() }
    if ($dump -match "firstInstallTime=([^\r\n]+)") { $firstInstall = $Matches[1].Trim() }
    if ($null -ne $installedCode -and $installedCode -eq $ExpectedCode) { break }
    Start-Sleep -Seconds 1
} while ((Get-Date) -lt $endsAt)

Write-Output "READBACK_CODE=$installedCode"
Write-Output "READBACK_NAME=$installedName"
Write-Output "READBACK_PATH=$installedPath"
Write-Output "READBACK_FIRST_INSTALL=$firstInstall"
if ($null -eq $installedCode -or $installedCode -ne $ExpectedCode) { Fail 25 "READBACK_VERSION_CODE_MISMATCH expected=$ExpectedCode actual=$installedCode" }
if ($ExpectedName -and $installedName -ne $ExpectedName) { Fail 25 "READBACK_VERSION_NAME_MISMATCH expected=$ExpectedName actual=$installedName" }
if (-not $installedPath) { Fail 25 "READBACK_CODEPATH_MISSING" }
$remoteApk = (& $AdbPath @SerialArgs shell pm path $packageName 2>&1) -join "`n"
$remoteApk = ($remoteApk -replace "package:", "").Trim()
if (-not $remoteApk) { Fail 26 "REMOTE_APK_PATH_MISSING" }
$pullDir = Join-Path $env:TEMP ("install-verify-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $pullDir | Out-Null
$localBase = Join-Path $pullDir "base.apk"
& $AdbPath -s $Serial pull $remoteApk $localBase *> $null
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $localBase)) { Fail 27 "PULL_INSTALLED_APK_FAILED" }
$deviceHash = (Get-FileHash -LiteralPath $localBase -Algorithm SHA256).Hash.ToLowerInvariant()
Write-Output "DEVICE_APK=$remoteApk"
Write-Output "DEVICE_SHA256=$deviceHash"
if ($deviceHash -ne $localHash) { Fail 28 "INSTALLED_APK_HASH_MISMATCH local=$localHash device=$deviceHash" }
if ($ExpectedFirstInstall -and $firstInstall -and $ExpectedFirstInstall -ne $firstInstall) {
    Fail 29 "FIRST_INSTALL_TIME_CHANGED_AFTER_UPDATE expected=$ExpectedFirstInstall actual=$firstInstall"
}
Write-Output "READBACK_HASH=PASS"
Write-Output "RESULT=PASS"
exit 0
