param([int]$TargetPid)
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class Con {
  [DllImport("kernel32.dll")] public static extern bool FreeConsole();
  [DllImport("kernel32.dll")] public static extern bool AttachConsole(uint pid);
  [DllImport("kernel32.dll")] public static extern bool SetConsoleCtrlHandler(IntPtr h, bool add);
  [DllImport("kernel32.dll")] public static extern bool GenerateConsoleCtrlEvent(uint ev, uint group);
}
'@
[Con]::FreeConsole() | Out-Null
if (-not [Con]::AttachConsole([uint32]$TargetPid)) { Write-Output "attach failed"; exit 1 }
[Con]::SetConsoleCtrlHandler([IntPtr]::Zero, $true) | Out-Null
$ok = [Con]::GenerateConsoleCtrlEvent(0, 0)
Write-Output "ctrl-c sent: $ok"
