# Samples CPU and memory while a load test runs: one CSV row every few seconds.
# CPU % is of the whole machine (all logical processors = 100 %), so the app, MySQL and JMeter columns add up to
# at most machine_cpu_pct. Heap comes from "jcmd <pid> GC.heap_info".
# Example: .\Docs\perf\sample-resources.ps1 -AppPid 38076 -Out target\perf-results\load-100-resources.csv `
#              -StopWhenFile target\perf-results\load-100-report\index.html
param(
    [Parameter(Mandatory)][int]$AppPid,
    [Parameter(Mandatory)][string]$Out,
    [string]$StopWhenFile,
    [int]$IntervalSec = 5,
    [int]$MaxMinutes = 12,
    [string]$Jcmd = 'C:\Program Files\Java\jdk-27\bin\jcmd.exe'
)
$cores = [Environment]::ProcessorCount
'time,app_cpu_pct,mysql_cpu_pct,jmeter_cpu_pct,machine_cpu_pct,app_threads,app_memory_mb,heap_used_mb,heap_committed_mb' |
    Set-Content -Path $Out -Encoding ascii

function Get-CpuSeconds([int[]]$Ids) {
    $total = 0.0
    foreach ($id in $Ids) { $p = Get-Process -Id $id -ErrorAction SilentlyContinue; if ($p) { $total += $p.TotalProcessorTime.TotalSeconds } }
    $total
}
function Find-JMeterPid {
    (Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'ApacheJMeter' } |
        Select-Object -First 1).ProcessId
}

$jmeterPid = Find-JMeterPid
$prev = @{ app = Get-CpuSeconds @($AppPid); jmeter = $(if ($jmeterPid) { Get-CpuSeconds @($jmeterPid) } else { 0 }) }
$prevTime = Get-Date
$end = (Get-Date).AddMinutes($MaxMinutes)

while ((Get-Date) -lt $end) {
    Start-Sleep -Seconds $IntervalSec
    if (-not $jmeterPid) { $jmeterPid = Find-JMeterPid; if ($jmeterPid) { $prev.jmeter = Get-CpuSeconds @($jmeterPid) } }
    $now = Get-Date
    $elapsed = ($now - $prevTime).TotalSeconds
    $cur = @{ app = Get-CpuSeconds @($AppPid); jmeter = $(if ($jmeterPid) { Get-CpuSeconds @($jmeterPid) } else { 0 }) }
    $pct = @{}
    foreach ($k in 'app', 'jmeter') { $pct[$k] = [math]::Round(100 * ($cur[$k] - $prev[$k]) / ($elapsed * $cores), 1) }
    # MySQL runs as a service account: its CPU time is not readable, its performance counter is (% of one core)
    $mysqlCounter = (Get-CimInstance Win32_PerfFormattedData_PerfProc_Process -Filter "Name like 'mysqld%'" |
        Measure-Object -Property PercentProcessorTime -Sum).Sum
    $pct['mysql'] = [math]::Round($mysqlCounter / $cores, 1)
    $machine = (Get-CimInstance Win32_PerfFormattedData_PerfOS_Processor -Filter "Name='_Total'").PercentProcessorTime
    $app = Get-Process -Id $AppPid -ErrorAction SilentlyContinue
    if (-not $app) { break }
    $heapUsed = ''; $heapCommitted = ''
    $heap = (& $Jcmd $AppPid GC.heap_info 2>$null | Select-String 'committed (\d+)K, used (\d+)K' | Select-Object -First 1)
    if ($heap) { $heapCommitted = [math]::Round([double]$heap.Matches[0].Groups[1].Value / 1024); $heapUsed = [math]::Round([double]$heap.Matches[0].Groups[2].Value / 1024) }
    '{0},{1},{2},{3},{4},{5},{6},{7},{8}' -f $now.ToString('HH:mm:ss'), $pct.app, $pct.mysql, $pct.jmeter, $machine,
        $app.Threads.Count, [math]::Round($app.WorkingSet64 / 1MB), $heapUsed, $heapCommitted | Add-Content -Path $Out -Encoding ascii
    $prev = $cur; $prevTime = $now
    if ($StopWhenFile -and (Test-Path $StopWhenFile)) { break }
}
