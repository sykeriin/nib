# Builds the debug APK with x86_64 too (so the model runs natively on a PC emulator) and runs the unit tests.
# Usage: powershell -File tools\emu\build.ps1
$starter = Resolve-Path "$PSScriptRoot\..\.."
$jbr = "C:\Program Files\Android\Android Studio\jbr"
if (-not $env:JAVA_HOME -and (Test-Path $jbr)) { $env:JAVA_HOME = $jbr }
Push-Location $starter
try {
    .\gradlew.bat assembleDebug testDebugUnitTest "-Pnib.emulator=true" --console=plain
    "BUILD_EXIT=$LASTEXITCODE"
} finally { Pop-Location }
