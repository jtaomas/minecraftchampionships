param([Parameter(Mandatory)][string]$Game, [string]$Dest = "")
# Builds the PRACTICE copy of an MCC game plugin (mcc-src\game-plugins\<Game>) against the practice core classes.
# Output: build\<finalName>.jar. -Dest <server folder> copies it to <folder>\plugins. Never deploys to the tournament server.
$ErrorActionPreference = 'Stop'
$root = 'C:\Users\duoka\mcnetwork'
$jdk = 'C:\Program Files\Java\jdk-25.0.5.0.2\bin'
$mcc = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships'
$proj = "$root\mcc-src\game-plugins\$Game"
if (-not (Test-Path "$proj\pom.xml")) { throw "no project $proj" }
$name = ([regex]::Match((Get-Content "$proj\pom.xml" -Raw), '<finalName>([^<]+)</finalName>')).Groups[1].Value
if (-not $name) { $name = ([regex]::Match((Get-Content "$proj\pom.xml" -Raw), '<artifactId>(Mcm[^<]+)</artifactId>')).Groups[1].Value }
$core = "$root\build\core-classes"
if (-not (Test-Path $core)) { throw "build the core first (tools\build-mcc-core.ps1)" }
$cp = @($core, "$mcc\versions\1.21.1\paper-1.21.1.jar") + (Get-ChildItem "$mcc\libraries" -Recurse -Filter *.jar | % FullName)
# games that use another game's classes (Sky Battle MCC uses Sky Battle)
foreach ($dep in (Get-ChildItem "$root\build" -Filter 'Mcm*.jar' -ErrorAction SilentlyContinue)) { if ($dep.BaseName -ne $name) { $cp += $dep.FullName } }
$out = "$root\build\game-$Game"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue; New-Item -ItemType Directory -Force $out | Out-Null
$list = "$root\build\game-$Game-sources.txt"
Get-ChildItem "$proj\src\main\java" -Recurse -Filter *.java | % { '"' + ($_.FullName -replace '\\', '/') + '"' } | Set-Content $list -Encoding ascii
$ErrorActionPreference = 'Continue'
& "$jdk\javac.exe" --release 21 -proc:none -nowarn -encoding UTF-8 -cp ($cp -join ';') -d $out "@$list" 2>&1 | ForEach-Object { "$_" } | Where-Object { $_ -notmatch '^Note:' }
if ($LASTEXITCODE -ne 0) { throw "javac failed for $Game" }
$ErrorActionPreference = 'Stop'
if (Test-Path "$proj\src\main\resources") { Copy-Item "$proj\src\main\resources\*" $out -Recurse -Force }
$jar = "$root\build\$name.jar"
Remove-Item $jar -ErrorAction SilentlyContinue
& "$jdk\jar.exe" --create --file $jar -C $out .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
"built $jar"
if ($Dest) {
    if ($Dest -like "$mcc*") { throw "refusing to deploy a practice build into the tournament server" }
    Copy-Item $jar (Join-Path $Dest "plugins\$name.jar") -Force; "deployed to $Dest\plugins"
}
