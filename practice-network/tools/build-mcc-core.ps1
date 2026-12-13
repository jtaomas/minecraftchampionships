param([string]$Dest = "")
# Builds the PRACTICE copy of the MCC core (mcc-src\plugin-src) into build\MinecraftMondayCore.jar.
# Never deploys to the tournament server. -Dest <server folder> copies the jar into <folder>\plugins.
$ErrorActionPreference = 'Stop'
$root = 'C:\Users\duoka\mcnetwork'
$jdk = 'C:\Program Files\Java\jdk-25.0.5.0.2\bin'
$src = "$root\mcc-src\plugin-src"
$mcc = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships'
$cp = @("$mcc\versions\1.21.1\paper-1.21.1.jar") + (Get-ChildItem "$mcc\libraries" -Recurse -Filter *.jar | % FullName)
$out = "$root\build\core-classes"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue; New-Item -ItemType Directory -Force $out | Out-Null
$list = "$root\build\core-sources.txt"
Get-ChildItem $src -Recurse -Filter *.java | % { '"' + ($_.FullName -replace '\\','/') + '"' } | Set-Content $list -Encoding ascii
& "$jdk\javac.exe" --release 21 -proc:none -nowarn -encoding UTF-8 -cp ($cp -join ';') -d $out "@$list"
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
foreach ($r in 'plugin.yml', 'briefings.yml', 'results\page.html') {
    $t = Join-Path $out $r; New-Item -ItemType Directory -Force (Split-Path $t) | Out-Null; Copy-Item (Join-Path $src $r) $t
}
$jar = "$root\build\MinecraftMondayCore.jar"
Remove-Item $jar -ErrorAction SilentlyContinue
& "$jdk\jar.exe" --create --file $jar -C $out .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
"built $jar ($([int]((Get-Item $jar).Length/1KB)) KB)"
if ($Dest) {
    if ($Dest -like "$mcc*") { throw "refusing to deploy a practice build into the tournament server" }
    Copy-Item $jar (Join-Path $Dest 'plugins\MinecraftMondayCore.jar') -Force; "deployed to $Dest\plugins"
}
