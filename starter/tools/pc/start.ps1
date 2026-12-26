# Runs Nib's AI on this PC, for phones too small for the model. Leave the window open; Ctrl-C stops it.
#   powershell -ExecutionPolicy Bypass -File starter\tools\pc\start.ps1 [-Model path\to\model.litertlm]
# Needs nib.pcUrl and nib.pcKey in starter\local.properties, and the phone on the same Wi-Fi.
param([string]$Model = "$HOME\Downloads\nib-model\gemma-4-E4B-it.litertlm")
$ErrorActionPreference = "Stop"
$props = Get-Content "$PSScriptRoot\..\..\local.properties"
$url = ($props | Where-Object { $_ -like "nib.pcUrl=*" }) -replace "^nib.pcUrl=", ""
if (-not $url) { throw "Put nib.pcUrl=http://<this PC's address>:8017/v1/chat/completions in starter\local.properties, then rebuild the app" }
$pcHost = ([uri]$url).Host
if (-not (Get-NetIPAddress -IPAddress $pcHost -ErrorAction SilentlyContinue)) { throw "This PC is no longer at $pcHost. Run ipconfig, put the new address in nib.pcUrl, rebuild and reinstall the app" }
if (-not (Test-Path $Model)) { throw "No model at $Model" }
$venv = "$HOME\Downloads\nib-model\venv"
if (-not (Test-Path "$venv\Lib\site-packages\litert_lm")) {
    py -3.12 -m venv --clear $venv # the engine needs Python 3.11 or newer
    & "$venv\Scripts\python.exe" -m pip install --quiet "litert-lm==0.21.0"
}
& "$venv\Scripts\python.exe" -X utf8 "$PSScriptRoot\nib_server.py" $Model --host $pcHost
