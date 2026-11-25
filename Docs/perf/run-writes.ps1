# Story 2.2: many users comment on one post at the same time; checks that no comment is lost.
# Example: .\Docs\perf\run-writes.ps1 -Users 200 -Comments 10 -Port 8080 -PostId 50040
# Raw results (never overwritten) go to target\perf-results\<Name>.*
param(
    [int]$Users = 200,
    [int]$Comments = 10,
    [int]$Port = 8080,
    [long]$PostId = 50040,
    [string]$Name = "writes-$Users",
    [string]$JMeter = 'C:\Tools\apache-jmeter-5.6.3\bin\jmeter.bat',
    [string]$Jdk = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
)
$ErrorActionPreference = 'Stop'
$env:JAVA_HOME = $Jdk
$env:Path = "$Jdk\bin;$env:Path"
$plan = Join-Path $PSScriptRoot 'blog-writes.jmx'
Set-Location (Resolve-Path (Join-Path $PSScriptRoot '..\..'))

$results = 'target\perf-results'
$out = "$results\$Name"
New-Item -ItemType Directory -Force $results | Out-Null
if (Test-Path "$out.jtl") { throw "$out.jtl already exists. Pick another -Name; results are never overwritten." }

function Get-CommentCount {
    (Invoke-RestMethod "http://localhost:$Port/api/posts/$PostId/comments/count").data
}

$before = Get-CommentCount
$started = Get-Date
# Java's stderr notes must not stop the script (Windows PowerShell 5.1): see run-load.ps1
$ErrorActionPreference = 'Continue'
& $JMeter -n -t $plan -l "$out.jtl" -j "$out.log" "-Jusers=$Users" "-Jcomments=$Comments" "-Jport=$Port" "-JpostId=$PostId" 2>&1 |
    ForEach-Object { "$_" } | Tee-Object -FilePath "$out-console.txt"
$ErrorActionPreference = 'Stop'
$seconds = ((Get-Date) - $started).TotalSeconds
$after = Get-CommentCount

$rows = Import-Csv "$out.jtl" | Where-Object label -eq '01 Add comment'
$ok = @($rows | Where-Object success -eq 'true').Count
$expected = $Users * $Comments
$result = [ordered]@{
    users = $Users; comments_each = $Comments; sent = $rows.Count; answered_201 = $ok
    saved = $after - $before; expected = $expected; lost = $ok - ($after - $before)
    avg_ms = [math]::Round(($rows | Measure-Object -Property elapsed -Average).Average)
    seconds = [math]::Round($seconds, 1)
}
$result.GetEnumerator() | ForEach-Object { "{0,-14} {1}" -f $_.Key, $_.Value }
($result.Keys -join ',') | Set-Content "$out-summary.csv"
($result.Values -join ',') | Add-Content "$out-summary.csv"
if ($result.lost -eq 0 -and $ok -eq $expected) { Write-Host 'PASS: every comment was saved exactly once' -ForegroundColor Green }
else { Write-Host 'CHECK: some comments failed or were lost' -ForegroundColor Red }
