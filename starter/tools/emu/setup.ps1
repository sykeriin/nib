# Installs the debug APK on the running emulator, copies the model if it's missing, turns Nib on and waits for the model.
# Usage: powershell -File tools\emu\setup.ps1 [path\to\gemma-4-E2B-it.litertlm]
param([string]$Model = "$env:USERPROFILE\Downloads\nib-model\gemma-4-E2B-it.litertlm")
$apk = Resolve-Path "$PSScriptRoot\..\..\app\build\outputs\apk\debug\app-debug.apk"
$dir = "/sdcard/Android/data/com.hush.nib/files"
"APK built " + (Get-Item $apk).LastWriteTime
adb -e install -r $apk
adb -e shell mkdir -p $dir
if (-not (adb -e shell ls "$dir/gemma-4-E2B-it.litertlm" 2>$null)) {
    if (Test-Path $Model) { adb -e push $Model "$dir/" } else { "NO MODEL at ${Model}, so Nib will run in Basic mode" }
}
adb -e logcat -c
adb -e shell settings put secure enabled_accessibility_services com.hush.nib/com.hush.nib.NibService
adb -e shell settings put secure accessibility_enabled 1
$t0 = Get-Date
foreach ($i in 1..30) {
    Start-Sleep 2
    if (adb -e logcat -d -s Nib:I | Select-String "Phone model loaded") { "MODEL LOADED in ~{0}s" -f [int]((Get-Date) - $t0).TotalSeconds; break }
}
"Nib pid=" + (adb -e shell pidof com.hush.nib)
