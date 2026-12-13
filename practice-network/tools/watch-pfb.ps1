# Waits for the next /pfb on any server and prints it, then exits (rerun to keep watching).
# Cursor per file in tools\pfb-cursor.json so nothing is missed between runs.
$files = @{
  practice   = 'C:\Users\duoka\mcnetwork\practice\plugins\MinecraftMondayCore\feedback\feedback.jsonl'
  mcmonday   = 'C:\Users\duoka\mcnetwork\mcmonday\plugins\MinecraftMondayCore\feedback\feedback.jsonl'
  tournament = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships\plugins\MinecraftMondayCore\feedback\feedback.jsonl'
}
$cf = 'C:\Users\duoka\mcnetwork\tools\pfb-cursor.json'
$cur = @{}
if (Test-Path $cf) { (Get-Content $cf -Raw | ConvertFrom-Json).PSObject.Properties | ForEach-Object { $cur[$_.Name] = [int]$_.Value } }
function Get-Lines($p) { if (Test-Path $p) { @(Get-Content $p | Where-Object { $_.Trim() }) } else { @() } }
foreach ($k in $files.Keys) { if (-not $cur.ContainsKey($k)) { $cur[$k] = (Get-Lines $files[$k]).Count } }
$deadline = (Get-Date).AddHours(6)
while ((Get-Date) -lt $deadline) {
  $found = $false
  foreach ($k in $files.Keys) {
    $l = Get-Lines $files[$k]
    if ($l.Count -gt $cur[$k]) {
      foreach ($line in $l[$cur[$k]..($l.Count - 1)]) {
        try { $j = $line | ConvertFrom-Json; "[$k] $($j.time) $($j.player) in $($j.gameName)/$($j.mapName) at $($j.world) $([math]::Round($j.x,1)),$([math]::Round($j.y,1)),$([math]::Round($j.z,1)) looking at $($j.lookBlock) ($($j.lookX),$($j.lookY),$($j.lookZ)): $($j.message)" } catch { "[$k] $line" }
      }
      $cur[$k] = $l.Count; $found = $true
    }
  }
  if ($found) { ($cur | ConvertTo-Json) | Set-Content $cf -Encoding ascii; exit 0 }
  Start-Sleep 5
}
"no new /pfb in 6 hours"
