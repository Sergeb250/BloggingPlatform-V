# Runs Docs/perf/blog-load.jmx with JMeter in command-line mode and builds JMeter's HTML report.
# Example: .\Docs\perf\run-load.ps1 -Users 1000 -RampUp 120 -Duration 300 -Port 8080
# Raw results (never overwritten) go to target\perf-results: <Name>.jtl, <Name>.log, <Name>-console.txt, <Name>-report\index.html
param(
    [int]$Users = 1000,
    [int]$RampUp = 120,
    [int]$Duration = 300,
    [int]$Port = 8080,
    # pause before each request: Think + a random 0..ThinkRandom ms (1-2 s like a reader; 0 / 0 = saturation test)
    [int]$Think = 1000,
    [int]$ThinkRandom = 1000,
    [string]$Name = "load-$Users",
    [string]$JMeter = 'C:\Tools\apache-jmeter-5.6.3\bin\jmeter.bat',
    [string]$Jdk = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
)
$ErrorActionPreference = 'Stop'
$Host.UI.RawUI.WindowTitle = "JMeter - $Users users"
$env:JAVA_HOME = $Jdk
$env:Path = "$Jdk\bin;$env:Path"
$plan = Join-Path $PSScriptRoot 'blog-load.jmx'
Set-Location (Resolve-Path (Join-Path $PSScriptRoot '..\..'))   # project root

$results = 'target\perf-results'
$out = "$results\$Name"
New-Item -ItemType Directory -Force $results | Out-Null
foreach ($existing in "$out.jtl", "$out-report") {
    if (Test-Path $existing) { throw "$existing already exists. Rename it or pick another -Name; results are never overwritten." }
}

Write-Host "JMeter: $Users users on port $Port, ramp-up $RampUp s, duration $Duration s. A summary line appears every 30 s." -ForegroundColor Cyan
# Java prints notes on stderr (e.g. "Picked up JDK_JAVA_OPTIONS"); in Windows PowerShell 5.1 a stderr line is an
# error record, and with 'Stop' it would end this script while JMeter keeps running. So: 'Continue' for this call,
# and each line turned into plain text. The script returns only when JMeter has finished.
$ErrorActionPreference = 'Continue'
& $JMeter -n -t $plan -l "$out.jtl" -j "$out.log" -e -o "$out-report" `
    "-Jusers=$Users" "-Jrampup=$RampUp" "-Jduration=$Duration" "-Jport=$Port" "-Jthink=$Think" "-JthinkRandom=$ThinkRandom" 2>&1 |
    ForEach-Object { "$_" } | Tee-Object -FilePath "$out-console.txt"
$ErrorActionPreference = 'Stop'

if (Test-Path "$out-report\index.html") {
    Write-Host "DONE. HTML report: $out-report\index.html" -ForegroundColor Green
} else {
    Write-Host "No HTML report: the run did not finish normally. See $out.log and $out-console.txt" -ForegroundColor Red
}
