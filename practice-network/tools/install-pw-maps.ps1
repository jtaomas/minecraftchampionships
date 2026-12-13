param([string[]]$Maps = @('mcc28_full'))
# Copies Parkour Warrior maps (course.txt + *.mcmi.gz) from the tournament repo into the PRACTICE server and puts the practice
# Parkour Warrior config (with its map pool) in place. Run on the hosting PC after 'git pull' in the tournament repo, with the
# practice server stopped (it sleeps after 15 min empty). Next start: the practice game and free play offer the maps.
$ErrorActionPreference = 'Stop'
$root = 'C:\Users\duoka\mcnetwork'
$mcc = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships'
$pw = "$root\practice\plugins\McmParkourWarrior"
foreach ($m in $Maps) {
    $src = "$mcc\game-plugins\ParkourWarrior\maps\$m"
    if (-not (Test-Path "$src\course.txt")) { $src = "$mcc\plugins\McmParkourWarrior\maps\$m" }
    if (-not (Test-Path "$src\course.txt")) { throw "map $m not found in the tournament repo (git pull first)" }
    New-Item -ItemType Directory -Force "$pw\maps\$m" | Out-Null
    Copy-Item "$src\*" "$pw\maps\$m" -Recurse -Force
    "installed $m -> $pw\maps\$m"
}
Copy-Item "$mcc\practice-network\practice\plugins\McmParkourWarrior\config.yml" "$pw\config.yml" -Force
"practice Parkour Warrior config updated (pool: $((Select-String -Path "$pw\config.yml" -Pattern '^\s*pool:').Line.Trim()))"
