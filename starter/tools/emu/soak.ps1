# Runs the wifi and send-photo scenarios again and again and checks Nib never crashed or restarted.
# Usage: powershell -File tools\emu\soak.ps1 [-Runs 10]   (needs a picture on the emulator; setup.ps1 first)
param([int]$Runs = 10)
$here = Split-Path $MyInvocation.MyCommand.Path
$pid0 = adb -e shell pidof com.hush.nib
adb -e logcat -b crash -c
$photo = [regex]::Match("$(adb -e shell content query --uri content://media/external/images/media --projection _id | Select-Object -First 1)", '_id=(\d+)').Groups[1].Value
$fails = 0
for ($i = 1; $i -le $Runs; $i++) {
    if ($i % 2) {
        adb -e shell svc wifi disable; adb -e shell am force-stop com.android.settings
        adb -e shell am start -a android.settings.SETTINGS | Out-Null; Start-Sleep 3
        $out = & powershell -ExecutionPolicy Bypass -File "$here\follow.ps1" "how do I turn on wifi"
        $ok = ($out -match 'DONE') -and ((adb -e shell settings get global wifi_on) -eq '1')
        $name = 'wifi'
    } else {
        adb -e shell am force-stop com.google.android.apps.photos
        adb -e shell am start -a android.intent.action.VIEW -d "content://media/external/images/media/$photo" -t image/png -p com.google.android.apps.photos | Out-Null; Start-Sleep 5
        $out = & powershell -ExecutionPolicy Bypass -File "$here\follow.ps1" "how do I send this photo to my son" -Steps 1
        $ok = [bool]($out -match 'Quick pick: Share')
        $name = 'photo'
        adb -e shell input keyevent KEYCODE_BACK; adb -e shell input keyevent KEYCODE_BACK
    }
    $crash = adb -e logcat -d -b crash
    $pid1 = adb -e shell pidof com.hush.nib
    if ($crash -or $pid1 -ne $pid0) { "RUN ${i} ($name): CRASH or restart (pid $pid0 -> $pid1)"; $crash; exit 1 }
    if (-not $ok) { $fails++ }
    "RUN ${i} ($name): " + $(if ($ok) { 'PASS' } else { 'FAIL' }) + "  " + (($out | Select-Object -Last 2) -join ' | ')
}
"SOAK: $Runs runs, $fails wrong, 0 crashes, pid $pid0 unchanged"
