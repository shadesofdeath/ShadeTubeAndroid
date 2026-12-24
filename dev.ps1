<#
.SYNOPSIS
  Build, test and deploy ShadeTube using the project's Gradle wrapper.
.EXAMPLE
  .\dev.ps1 test --tests '*Player*'
.EXAMPLE
  .\dev.ps1 build --offline
#>
param([string]$Command = 'help')

$ErrorActionPreference = 'Stop'
$commands = [ordered]@{
    install       = @(':app:downloadDependencies', 'Download app and test dependencies')
    build         = @(':app:assembleDebug', 'Build the debug APK')
    release       = @(':app:assembleRelease', 'Build the release APK (unsigned without keystore.properties)')
    bundle        = @(':app:bundleRelease', 'Build the release Android App Bundle')
    r8test        = @(':app:assembleR8test', 'Build the optimized, debug-signed APK')
    deploy        = @(':app:installDebug', 'Install the debug APK on connected devices')
    test          = @(':app:testDebugUnitTest', 'Run debug unit tests')
    'test-device' = @(':app:connectedDebugAndroidTest', 'Run instrumented tests on connected devices')
    profile       = @(':app:generateReleaseBaselineProfile', 'Generate the Baseline Profile on a connected device')
    benchmark     = @(':baselineprofile:connectedBenchmarkReleaseAndroidTest', 'Measure startup with and without the Baseline Profile')
    lint          = @(':app:lintDebug', 'Run Android lint for debug')
    check         = @(':app:check', 'Run Gradle verification across variants')
    dependencies  = @(':app:dependencies', 'Show the dependency tree')
    clean         = @('clean', 'Remove Gradle build outputs')
    gradle        = @($null, 'Pass arguments directly to Gradle')
}

if ($Command -in 'help', '-h', '--help', '-?') {
    Write-Output 'Usage: .\dev.ps1 <command> [Gradle options]'
    Write-Output 'Requires Java and Android SDK 37. Run install after cloning.'
    foreach ($entry in $commands.GetEnumerator()) {
        Write-Output ('  {0,-15} {1}' -f $entry.Key, $entry.Value[1])
    }
    Write-Output 'Example: .\dev.ps1 test --tests "*Player*"'
    Write-Output 'Artifacts: app/build/outputs/apk and app/build/outputs/bundle'
    return
}
if (!$commands.Contains($Command)) {
    throw "Unknown command '$Command'. Run .\dev.ps1 help for available commands."
}

$gradleArgs = @($args)
if ($Command -ne 'gradle') {
    $gradleArgs = @($commands[$Command][0]) + $gradleArgs
}

$previousHome = $env:ANDROID_HOME
Push-Location -LiteralPath $PSScriptRoot
try {
    # Prefer explicit SDK settings over Android Studio's default Windows location.
    if (!$previousHome -and !$env:ANDROID_SDK_ROOT -and $env:LOCALAPPDATA -and
        !(Test-Path -LiteralPath 'local.properties')) {
        $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
        if (Test-Path -LiteralPath $sdk -PathType Container -ErrorAction SilentlyContinue) {
            $env:ANDROID_HOME = $sdk
        }
    }
    $wrapper = if ($env:OS -eq 'Windows_NT') { '.\gradlew.bat' } else { './gradlew' }
    & $wrapper @gradleArgs
    $result = $LASTEXITCODE
} finally {
    $env:ANDROID_HOME = $previousHome
    Pop-Location
}
exit $result
