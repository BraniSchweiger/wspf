# Портативная установка тулчейна в папку проекта (ничего не ставим в систему).
$ErrorActionPreference = "Stop"
$root = $PSScriptRoot
$tools = Join-Path $root "tools"

# Распакуй zip и верни путь к единственной корневой папке внутри.
function Expand-ZipTopDir($zip, $dest) {
    $tmp = Join-Path $env:TEMP ("pf_" + [System.Guid]::NewGuid())
    New-Item -ItemType Directory -Force -Path $tmp | Out-Null
    Expand-Archive -Path $zip -DestinationPath $tmp -Force
    $tops = @(Get-ChildItem $tmp -Directory)
    $src = if ($tops.Count -eq 1) { $tops[0].FullName } else { $tmp }
    if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
    New-Item -ItemType Directory -Force -Path (Split-Path $dest -Parent) | Out-Null
    Move-Item $src $dest
    Remove-Item $tmp -Recurse -Force
    return $dest
}

# --- JDK ---
Write-Host "==> JDK"
Expand-ZipTopDir (Join-Path $root "jdk-tmp\jdk21.zip") (Join-Path $tools "jdk") | Out-Null

# --- Gradle ---
Write-Host "==> Gradle"
Expand-ZipTopDir (Join-Path $tools "gradle-8.13-bin.zip") (Join-Path $tools "gradle") | Out-Null

# --- Android cmdline-tools ---
Write-Host "==> Android SDK cmdline-tools"
$sdk = Join-Path $tools "android-sdk"
$cm = Join-Path $sdk "cmdline-tools"
$cmLatest = Join-Path $cm "latest"
if (Test-Path $cmLatest) { Remove-Item $cmLatest -Recurse -Force }
Expand-ZipTopDir (Join-Path $tools "cmdline-tools.zip") $cmLatest | Out-Null

$env:JAVA_HOME = Join-Path $tools "jdk"
$env:ANDROID_HOME = $sdk
$env:ANDROID_SDK_ROOT = $sdk
$sdkmanager = Join-Path $cmLatest "bin\sdkmanager.bat"

Write-Host "==> licenses"
(('y' + "`n") * 40) | & $sdkmanager --licenses --sdk_root=$sdk 2>&1 | Out-Null

Write-Host "==> packages"
& $sdkmanager --sdk_root=$sdk "platform-tools" "platforms;android-35" "build-tools;35.0.0" 2>&1 | Select-Object -Last 3

$sdkDir = $sdk -replace '\\', '\\'
Set-Content -Path (Join-Path $root "local.properties") -Value "sdk.dir=$sdkDir" -Encoding ASCII

Write-Host "==> DONE"
Write-Host "JAVA_HOME=$env:JAVA_HOME"
Write-Host "SDK=$sdk"