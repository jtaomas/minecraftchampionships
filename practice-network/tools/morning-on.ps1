# Run by the "MCC Network - morning on" task at 7:00 AM (it wakes the PC): starts the network the same way START NETWORK.bat does.
$root = 'C:\Users\duoka\mcnetwork'
"$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') morning-on" | Add-Content "$root\tools\nightly.log"
if (Get-Process -Name 'mcsleepingserverstarter-win-x64' -ErrorAction SilentlyContinue) { exit 0 }
if (Get-NetTCPConnection -State Listen -LocalPort 24454 -ErrorAction SilentlyContinue) { exit 0 }
Start-Process -FilePath "$root\START NETWORK.bat" -WorkingDirectory $root
