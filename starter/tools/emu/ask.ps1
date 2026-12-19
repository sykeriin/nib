# Types a question into Nib (debug builds), waits for its answer, and reports what it chose, how long it took,
# whether anything crashed, and a screenshot.
# Usage: powershell -File tools\emu\ask.ps1 "how do I turn on wifi" [-Expect "Network & internet"] [-Shot out.png]
param([Parameter(Mandatory)][string]$Question, [string]$Expect, [string]$Shot, [string]$Device = "e") # -Device d runs it on the USB phone instead
$D = "-$Device"
adb $D logcat -c
$pidBefore = adb $D shell pidof com.hush.nib
$t0 = Get-Date
adb $D shell am broadcast -n com.hush.nib/.AskReceiver --es q "'$Question'" | Out-Null
$line = $null
foreach ($i in 1..60) {
    Start-Sleep -Milliseconds 500
    $line = adb $D logcat -d -s Nib:D | Select-String "Quick pick|Model reply|Model failed" | Select-Object -First 1
    if ($line) { break }
}
$secs = [math]::Round(((Get-Date) - $t0).TotalSeconds, 1)
Start-Sleep 1 # let the ink animation finish
if ($Shot) { adb $D shell screencap -p /sdcard/nib-shot.png; adb $D pull /sdcard/nib-shot.png $Shot 2>&1 | Out-Null }
$said = adb $D logcat -d -s Nib:D | Select-String "Quick pick|Model reply|Model failed" | ForEach-Object { ($_ -split ' D Nib     : ')[-1] }
"ANSWER after ${secs}s: " + ($said -join ' | ')
$crash = adb $D logcat -d -b crash
if ($crash) { "CRASH:"; $crash }
$pidAfter = adb $D shell pidof com.hush.nib
if ($pidBefore -ne $pidAfter) { "NIB RESTARTED (pid $pidBefore -> $pidAfter)" }
if ($Expect) { if (($said -join ' ') -like "*$Expect*") { "PASS" } else { "FAIL: expected '$Expect'" } }
