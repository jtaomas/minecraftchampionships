# Runs console commands on a local server through RCON. The password is read from that server's server.properties.
# Usage: powershell -File rcon.ps1 -Server smp -Command "op aFein" [-Command "..."]
param([Parameter(Mandatory)][string]$Server, [Parameter(Mandatory)][string[]]$Command)
$ErrorActionPreference = 'Stop'
$props = Get-Content "C:\Users\duoka\mcnetwork\$Server\server.properties"
function Get-Prop($k) { ($props | Where-Object { $_ -like "$k=*" } | Select-Object -First 1) -replace "^$([regex]::Escape($k))=", '' }
$port = [int](Get-Prop 'rcon.port'); $pw = Get-Prop 'rcon.password'
if ((Get-Prop 'enable-rcon') -ne 'true' -or -not $pw) { throw "RCON is not enabled on $Server" }
$c = New-Object Net.Sockets.TcpClient('127.0.0.1', $port); $s = $c.GetStream(); $s.ReadTimeout = 5000
function Send-Packet([int]$id, [int]$type, [string]$body) {
    $b = [Text.Encoding]::UTF8.GetBytes($body)
    $ms = New-Object IO.MemoryStream; $w = New-Object IO.BinaryWriter($ms)
    $w.Write([int](10 + $b.Length)); $w.Write($id); $w.Write($type); $w.Write($b); $w.Write([byte]0); $w.Write([byte]0)
    $a = $ms.ToArray(); $s.Write($a, 0, $a.Length)
}
function Read-Packet {
    $r = New-Object IO.BinaryReader($s)
    $len = $r.ReadInt32(); $id = $r.ReadInt32(); $type = $r.ReadInt32(); $body = $r.ReadBytes($len - 10); [void]$r.ReadBytes(2)
    [pscustomobject]@{ Id = $id; Body = [Text.Encoding]::UTF8.GetString($body) }
}
Send-Packet 1 3 $pw; $auth = Read-Packet
if ($auth.Id -eq -1) { throw 'RCON authentication failed' }
$n = 10
foreach ($cmd in $Command) { Send-Packet $n 2 $cmd; $resp = Read-Packet; "> $cmd"; if ($resp.Body) { $resp.Body -replace '§.', '' }; $n++ }
$c.Close()
