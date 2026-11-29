param(
  [string]$Dir = "C:\Users\LeonS\AppData\Local\Temp\claude\3ce71e194a20101d\adb21d58-93cf-493d-abe5-7c5a160bc899\scratchpad\looplake_test",
  [string]$Java = "C:\Users\LeonS\Desktop\java\bin\java.exe"
)
$cmdFile = Join-Path $Dir "cmd.txt"
Set-Content -Path $cmdFile -Value "" -Encoding ascii
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = $Java
$psi.Arguments = "-Xms1G -Xmx3G -jar paper.jar --nogui"
$psi.WorkingDirectory = $Dir
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$p = [System.Diagnostics.Process]::Start($psi)
"[looplake] started java pid $($p.Id)"
$stdin = New-Object System.IO.StreamWriter($p.StandardInput.BaseStream, (New-Object System.Text.UTF8Encoding $false))
$stdin.AutoFlush = $true
$sent = 0
while (-not $p.HasExited) {
  Start-Sleep -Milliseconds 400
  $lines = @(Get-Content -Path $cmdFile -ErrorAction SilentlyContinue)
  while ($sent -lt $lines.Count) {
    $c = $lines[$sent].Trim(); $sent++
    if ($c -ne "") { "[looplake] > $c"; $stdin.WriteLine($c) }
  }
}
"[looplake] java exited code $($p.ExitCode)"
