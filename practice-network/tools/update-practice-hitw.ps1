# Puts the Hole in the Wall wall fix (shuffle bag, main commit f071c091) into the PRACTICE copy of the game and deploys it.
# Run on the hosting PC after 'git pull' in the tournament repo, while the practice server is asleep (it stops after
# 15 min empty), so the jar is not in use. Safe to run twice: an already applied patch is skipped.
$ErrorActionPreference = 'Stop'
$root = 'C:\Users\duoka\mcnetwork'
$mcc = 'C:\Users\duoka\OneDrive\Desktop\mcc\minecraftchampionships'
$git = 'C:\Users\duoka\OneDrive\Desktop\mcc\tools\git\cmd\git.exe'
$patch = "$mcc\practice-network\patches\hitw-wall-bag.patch"
if (-not (Test-Path $patch)) { throw "no $patch (git pull the tournament repo first)" }
Push-Location "$root\mcc-src"
try {
    $ErrorActionPreference = 'Continue'
    & $git apply --check --ignore-whitespace $patch 2>$null
    $canApply = $LASTEXITCODE -eq 0
    & $git apply --check --reverse --ignore-whitespace $patch 2>$null
    $applied = $LASTEXITCODE -eq 0
    $ErrorActionPreference = 'Stop'
    if ($canApply) {
        & $git apply --ignore-whitespace $patch
        if ($LASTEXITCODE -ne 0) { throw "git apply failed" }
        "patch applied to mcc-src\game-plugins\HoleInTheWall"
    } elseif ($applied) {
        "patch already in mcc-src, rebuilding only"
    } else {
        throw "the patch does not fit mcc-src\game-plugins\HoleInTheWall (changed by hand?) - nothing was changed"
    }
} finally { Pop-Location }
& "$PSScriptRoot\build-mcc-game.ps1" -Game HoleInTheWall -Dest "$root\practice"
"done: the practice server uses the new Hole in the Wall from its next start"
