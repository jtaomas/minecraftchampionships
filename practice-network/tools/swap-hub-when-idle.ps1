# Waits until the live hub (port 25601) is stopped, then swaps in the staged hub-new folder:
# hub -> hub-old-<date>, hub-new -> hub. The proxy starts the new hub on the next join (same hub\start.bat path).
$root = 'C:\Users\duoka\mcnetwork'
if (-not (Test-Path "$root\hub-new")) { 'no hub-new staged'; exit 1 }
while ($true) {
    $up = Get-NetTCPConnection -State Listen -LocalPort 25601 -ErrorAction SilentlyContinue
    if (-not $up) {
        Start-Sleep 3
        $up = Get-NetTCPConnection -State Listen -LocalPort 25601 -ErrorAction SilentlyContinue
        if (-not $up) { break }
    }
    Start-Sleep 10
}
$old = "$root\hub-old-" + (Get-Date -Format 'yyyyMMdd-HHmm')
Rename-Item "$root\hub" $old
Rename-Item "$root\hub-new" "$root\hub"
"swapped at $(Get-Date): old hub kept in $old" | Out-File "$root\state\hub-swap.log" -Append -Encoding utf8
