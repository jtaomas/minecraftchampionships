# Nightly power save (owner 2026-12-13): run by the "MCC Network - nightly off" task at 12:45 AM.
# Warns players at 12:45, 12:55 and 12:59, stops every network server cleanly at 1:00, then puts the PC to sleep.
# The "MCC Network - morning on" task wakes the PC at 7:00 AM and starts the network again.
# The official MCC tournament server (port 25604) is never touched.
param([switch]$Now)   # -Now: skip the warnings and stop immediately (for testing)
$root = 'C:\Users\duoka\mcnetwork'
$log = "$root\tools\nightly.log"
function Write-Log($m) { "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $m" | Add-Content $log }
$servers = [ordered]@{ hub = 25601; practice = 25602; smp = 25603; mcmonday = 25605 }

function Test-Up($port) { [bool](Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) }
function Send-Rcon($name, $cmd) {
    try { & powershell -NoProfile -ExecutionPolicy Bypass -File "$root\tools\rcon.ps1" -Server $name -Command $cmd *> $null; return $LASTEXITCODE -eq 0 } catch { return $false }
}
function Send-Warning($text) {
    foreach ($s in $servers.Keys) { if (Test-Up $servers[$s]) { [void](Send-Rcon $s "say $text") } }
    Write-Log "warned: $text"
}
function Wait-Until($hh, $mm) {
    $t = (Get-Date).Date.AddHours($hh).AddMinutes($mm)
    if ((Get-Date).Hour -ge 12 -and $hh -lt 12) { $t = $t.AddDays(1) }
    while ((Get-Date) -lt $t) { Start-Sleep 5 }
}

Write-Log "nightly-off started"
if (-not $Now) {
    Send-Warning "The network shuts down for the night at 1:00 AM (back at 7:00 AM). 15 minutes left!"
    Wait-Until 0 55
    Send-Warning "The network shuts down in 5 minutes (back at 7:00 AM)."
    Wait-Until 0 59
    Send-Warning "The network shuts down in 1 minute. See you at 7:00 AM!"
    Wait-Until 1 0
}

# 1) every backend: clean /stop over RCON, else Ctrl-C to its java process
foreach ($s in $servers.Keys) {
    $port = $servers[$s]
    if (-not (Test-Up $port)) { continue }
    $ok = Send-Rcon $s 'stop'
    if (-not $ok) {
        $procId = (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue | Select-Object -First 1).OwningProcess
        if ($procId) { & powershell -NoProfile -ExecutionPolicy Bypass -File "$root\tools\send-ctrlc.ps1" -TargetPid $procId *> $null }
    }
    Write-Log "stopping $s (rcon: $ok)"
}
$deadline = (Get-Date).AddSeconds(120)
while ((Get-Date) -lt $deadline -and ($servers.Values | Where-Object { Test-Up $_ })) { Start-Sleep 3 }
foreach ($s in $servers.Keys) { if (Test-Up $servers[$s]) { Write-Log "WARNING: $s still running after 2 minutes" } }

# 2) the proxy (velocity) and the sleeping server starter
$proxy = (Get-NetTCPConnection -State Listen -LocalPort 24454 -ErrorAction SilentlyContinue | Select-Object -First 1).OwningProcess
if ($proxy -and (Get-Process -Id $proxy -ErrorAction SilentlyContinue).ProcessName -eq 'java') {
    & powershell -NoProfile -ExecutionPolicy Bypass -File "$root\tools\send-ctrlc.ps1" -TargetPid $proxy *> $null
    $d = (Get-Date).AddSeconds(30); while ((Get-Date) -lt $d -and (Get-Process -Id $proxy -ErrorAction SilentlyContinue)) { Start-Sleep 2 }
}
Get-Process -Name 'mcsleepingserverstarter-win-x64' -ErrorAction SilentlyContinue | Stop-Process -Force
Write-Log "network stopped"

# 3) sleep (S3 standby, not hibernate); the morning task's wake timer brings the PC back at 7:00
if (-not $Now -or $env:MCC_SLEEP_TEST -eq '1') {
    Start-Sleep 10
    Write-Log "PC going to sleep"
    Add-Type -AssemblyName System.Windows.Forms
    [void][System.Windows.Forms.Application]::SetSuspendState([System.Windows.Forms.PowerState]::Suspend, $false, $false)
}
