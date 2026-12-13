param([Parameter(Mandatory)][string]$Name, [Parameter(Mandatory)][string[]]$Dest)
# Compiles src\<Name> (Java + plugin.yml/config.yml) against the Paper 1.21.1 API and copies <Name>.jar into each Dest plugins folder.
$ErrorActionPreference = 'Stop'
$jdk = 'C:\Program Files\Java\jdk-25.0.5.0.2\bin'
$root = 'C:\Users\duoka\mcnetwork'
$mcc = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships'
$src = "$root\src\$Name"; $out = "$root\build\$Name"
$cp = @("$mcc\versions\1.21.1\paper-1.21.1.jar") + (Get-ChildItem "$mcc\libraries" -Recurse -Filter *.jar).FullName
if (Test-Path "$src\lib") { $cp += (Get-ChildItem "$src\lib" -Filter *.jar).FullName }
if ($Name -ne 'practicecore' -and (Test-Path "$root\build\practicecore.jar")) { $cp += "$root\build\practicecore.jar" }
Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $out | Out-Null
$cpFile = "$out.cp.txt"; ($cp -join ';') | Set-Content $cpFile -Encoding ascii
$srcs = (Get-ChildItem $src -Recurse -Filter *.java).FullName
& "$jdk\javac.exe" --release 21 -proc:none -nowarn -encoding UTF-8 -cp "@$cpFile" -d $out $srcs
if ($LASTEXITCODE -ne 0) { throw "javac failed for $Name" }
Remove-Item $cpFile
Get-ChildItem $src -File | Where-Object { $_.Extension -in '.yml', '.properties', '.json', '.txt' } | Copy-Item -Destination $out
if (Test-Path "$src\resources") { Copy-Item "$src\resources\*" $out -Recurse -Force }
$jar = "$root\build\$Name.jar"; Remove-Item $jar -ErrorAction SilentlyContinue
Push-Location $out; & "$jdk\jar.exe" cf $jar .; Pop-Location
foreach ($d in $Dest) { New-Item -ItemType Directory -Force "$d\plugins" | Out-Null; Copy-Item $jar "$d\plugins\$Name.jar" -Force }
"built $Name.jar ($((Get-Item $jar).Length) bytes) -> $($Dest -join ', ')"
