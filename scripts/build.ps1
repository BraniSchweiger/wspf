# Сборка проекта портативным тулчейном из tools/.
# Использование:
#   scripts\build.ps1                    -> assembleRelease (universal + per-ABI APK)
#   scripts\build.ps1 assembleDebug      -> любые другие задачи Gradle
param([Parameter(ValueFromRemainingArguments = $true)][string[]]$GradleArgs = @("assembleRelease"))

$root = Split-Path $PSScriptRoot -Parent
$env:JAVA_HOME = Join-Path $root "tools\jdk"
$env:GRADLE_USER_HOME = Join-Path $root ".gradle-home"
$env:ANDROID_HOME = Join-Path $root "tools\android-sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

$gradle = Join-Path $root "tools\gradle\bin\gradle.bat"
if (-not (Test-Path $gradle)) {
    Write-Error "Gradle не найден: $gradle. Сначала запусти setup-tools.ps1"
}

Write-Host "gradle $($GradleArgs -join ' ') (JAVA_HOME=$env:JAVA_HOME)"
& $gradle @GradleArgs -p $root --console=plain
exit $LASTEXITCODE