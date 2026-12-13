param([string]$Message = "")
# Backs up the network's scripts, configs and plugin sources to the GitHub repo (branch main, folder practice-network/).
# Never copies jars, worlds, logs, databases, the whitelist or secrets (secret: lines are redacted).
# Commits without touching the tournament server's working tree (builds the commit with a temporary git index).
$ErrorActionPreference = 'Stop'
$root = 'C:\Users\duoka\mcnetwork'
$repo = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships'
$git  = 'C:\Users\duoka\OneDrive\Desktop\mcc\tools\git\cmd\git.exe'
$prefix = 'practice-network'
$tmp = Join-Path $env:TEMP "mcnetwork-backup"
New-Item -ItemType Directory -Force $tmp | Out-Null

# ---- what to back up (paths relative to $root)
$files = New-Object System.Collections.Generic.List[string]
function Add-Files($pattern, [switch]$Recurse) {
    $items = if ($Recurse) { Get-ChildItem (Join-Path $root $pattern) -Recurse -File -ErrorAction SilentlyContinue }
             else { Get-ChildItem (Join-Path $root $pattern) -File -ErrorAction SilentlyContinue }
    foreach ($i in $items) { $files.Add($i.FullName.Substring($root.Length + 1)) }
}
Add-Files 'README.md'; Add-Files 'START NETWORK.bat'
Add-Files 'src' -Recurse
Add-Files 'tools\*.ps1'
Add-Files 'sss\sleepingSettings.yml'
Add-Files 'proxy\velocity.toml'; Add-Files 'proxy\start.bat'; Add-Files 'proxy\plugins\netcore\*.properties'
foreach ($s in 'hub', 'practice', 'smp', 'mcmonday') {
    Add-Files "$s\server.properties"; Add-Files "$s\start.bat"; Add-Files "$s\config\paper-global.yml"
    Add-Files "$s\plugins\*\config.yml"
}
$skip = '\\(lib|build|bStats)\\|\.jar$|\.db$|whitelist|secret'
$files = @($files | Where-Object { $_ -notmatch $skip } | Sort-Object -Unique)

Push-Location $repo
try {
    & $git fetch -q origin main
    if ($LASTEXITCODE -ne 0) { throw "git fetch failed" }
    $base = (& $git rev-parse origin/main).Trim()
    $env:GIT_INDEX_FILE = Join-Path $tmp 'index'
    Remove-Item $env:GIT_INDEX_FILE -ErrorAction SilentlyContinue
    & $git read-tree $base
    foreach ($rel in $files) {
        $full = Join-Path $root $rel
        $text = $null
        if ($rel -match '\.(yml|yaml|toml|properties|bat|ps1|md|java|json|txt)$') {
            $text = [IO.File]::ReadAllText($full)
            $red = [regex]::Replace($text, "(?m)^(\s*secret:\s*).+$", '${1}''<redacted>''')
    $red = [regex]::Replace($red, "(?m)^(rcon\.password=).+$", '${1}<redacted>')
    $red = [regex]::Replace($red, "(?m)^(\s*BotToken:\s*).+$", '${1}"<redacted>"')
            if ($red -ne $text) { $full = Join-Path $tmp 'redacted.tmp'; [IO.File]::WriteAllText($full, $red, (New-Object Text.UTF8Encoding $false)) }
        }
        $hash = (& $git hash-object -w --no-filters $full).Trim()
        $path = "$prefix/" + ($rel -replace '\\', '/')
        & $git update-index --add --cacheinfo "100644,$hash,$path"
    }
    # practice changes to the MCC core and games: one patch against the main commit they were copied from
    $srcRoot = "$root\mcc-src"
    if (Test-Path "$srcRoot\BASE_COMMIT.txt") {
        $srcBase = (Get-Content "$srcRoot\BASE_COMMIT.txt").Trim()
        $srcPaths = @('plugin-src') + (Get-ChildItem "$srcRoot\game-plugins" -Directory | % { "game-plugins/$($_.Name)" })
        $mainIndex = $env:GIT_INDEX_FILE
        $env:GIT_INDEX_FILE = Join-Path $tmp 'src-index'
        Remove-Item $env:GIT_INDEX_FILE -ErrorAction SilentlyContinue
        & $git read-tree $srcBase
        $ErrorActionPreference = 'Continue'; & $git -c core.autocrlf=true -c core.safecrlf=false "--work-tree=$srcRoot" add -A -- @srcPaths 2>&1 | Out-Null; $ErrorActionPreference = 'Stop'
        $patch = (& $git diff --cached --no-renames --ignore-cr-at-eol $srcBase -- @srcPaths) -join "`n"
        $env:GIT_INDEX_FILE = $mainIndex
        $patchFile = Join-Path $tmp 'mcc-practice.patch'
        [IO.File]::WriteAllText($patchFile, "# Practice-server changes to the MCC core/games, against main $srcBase`n# Apply in a checkout: git apply mcc-practice.patch`n$patch`n", (New-Object Text.UTF8Encoding $false))
        $hash = (& $git hash-object -w --no-filters $patchFile).Trim()
        & $git update-index --add --cacheinfo "100644,$hash,$prefix/mcc-practice.patch"
    }
    $tree = (& $git write-tree).Trim()
    Remove-Item Env:GIT_INDEX_FILE
    $baseTree = (& $git rev-parse "$base^{tree}").Trim()
    if ($tree -eq $baseTree) { "Nothing changed since the last backup."; return }
    if (-not $Message) { $Message = "Network backup from the hosting PC (" + (Get-Date -Format 'yyyy-MM-dd HH:mm') + ")" }
    $msgFile = Join-Path $tmp 'msg.txt'
    [IO.File]::WriteAllText($msgFile, "$Message`n`nCo-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`n", (New-Object Text.ASCIIEncoding))
    $commit = (& $git -c user.name=andrewgoodguy3226 -c user.email=andrewgoodguy3226@users.noreply.github.com commit-tree $tree -p $base -F $msgFile).Trim()
    & $git push -q origin "${commit}:refs/heads/main"
    if ($LASTEXITCODE -ne 0) { throw "push failed (someone pushed meanwhile?) - run the backup again" }
    "Backed up $($files.Count) files to GitHub: $($commit.Substring(0,8)) ($prefix/)"
} finally {
    Remove-Item Env:GIT_INDEX_FILE -ErrorAction SilentlyContinue
    Pop-Location
}
