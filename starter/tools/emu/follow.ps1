# Asks a question, then plays the person: taps whatever Nib circles, step after step, until Nib says it's done,
# gives up, or -Steps run out. Prints each step, its source (quick pick or model) and its time.
# Usage: powershell -File tools\emu\follow.ps1 "how do I turn on wifi" [-Steps 6] [-ShotDir dir]
param([Parameter(Mandatory)][string]$Question, [int]$Steps = 6, [string]$ShotDir, [string]$Device = "e") # -Device d runs it on the USB phone instead
$D = "-$Device"
function Get-Answer([datetime]$since) {
    foreach ($i in 1..120) {
        Start-Sleep -Milliseconds 500
        $l = adb $D logcat -d -s Nib:D | Select-String "Quick pick|Model reply|Model failed|Target:|Finished" | Select-Object -Last 1
        if ($l) { return $l }
    }
}
adb $D logcat -c
adb $D shell am broadcast -n com.hush.nib/.AskReceiver --es q "'$Question'" | Out-Null
for ($n = 1; $n -le $Steps; $n++) {
    $t0 = Get-Date
    $null = Get-Answer $t0
    Start-Sleep 1
    $log = adb $D logcat -d -s Nib:D
    $said = [string]($log | Select-String "Quick pick|Model reply|Model failed|Finished" | Select-Object -Last 1) -replace '.* D Nib\s+: ', ''
    $target = ($log | Select-String "Target: " | Select-Object -Last 1) -replace '.* D Nib\s+: Target: ', ''
    "STEP ${n} after {0}s: {1}" -f [math]::Round(((Get-Date) - $t0).TotalSeconds - 1, 1), $said
    if ($ShotDir) { adb $D shell screencap -p /sdcard/f.png; adb $D pull /sdcard/f.png "$ShotDir\step$n.png" 2>&1 | Out-Null }
    $crash = adb $D logcat -d -b crash; if ($crash) { "CRASH:"; $crash; break }
    if ($said -eq 'Finished') { "DONE: Nib said the task is finished."; break }
    if (-not $target) { "No target to tap (done, or Nib said it can't see it)."; break }
    $x, $y = $target -split ','
    adb $D logcat -c
    adb $D shell input tap $x $y
}
