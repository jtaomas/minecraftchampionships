# MCC skill rating (team balancing)

`python tools/mcc_elo/elo.py` rebuilds `ratings.json` from every `plugins/MinecraftMondayCore/results/mcc<N>.json`.
`python tools/mcc_elo/elo.py --teams teams.json` (`{"Red": ["name", ...], ...}`) checks requested teams against the cap and
prints the fewest 1-for-1 swaps that bring every team under it.

## Rating
- One overall rating per player. MCC 1 seeded everyone on 1000 (worst) to 3000 (best); since 2026-12-15 there is no ceiling (floor 1000 stays). New players start at 2000.
- MCC 1 seeds everyone: ratings are fitted to that event, then stretched so the best player is 3000 and the worst 1000.
- A player's first 4 MCCs move their rating by up to 1200 each (a brand-new player's first MCC counts most), every MCC after that by up to 600 (doubled 2026-12-04).
- Zero-sum: in every MCC the points gained add up to the points lost. After the changes are worked out, everyone's change
  is shifted by the same amount until the total is 0 (caps and the 1000-3000 range still apply).

## How a game moves your rating
Results are percentiles (your place among everyone), not raw coins, so game multipliers and coin values don't matter.
Each game has a team weight w: 0 for individual games (TGTTOS, HITW, Rocket Spleef, Ace Race, Parkour Warrior),
0.4-0.7 for mixed ones (SG, Sky Battle, Parkour Tag, Battle Box, Meltdown), 1 for pure team games (Bingo, Build Mart,
Grid Runners, Sands of Time).

    game score = (1-w) x (your place - expected place)
               + w x [ (team place - expected team place) + 0.5 x (your place inside the team - expected) ]

Expected places come from ratings (Elo logistic, 800 points = 10x odds). So:
- a strong team that does as well as expected gains nothing; its weakest scorer loses;
- a weak team that beats its expectation gains, its top scorer the most;
- the "inside the team" part is ignored in games where everyone on a team gets the same coins.

## Team cap
Benchmark = average rating of everyone playing. A team may play together if its average is at most
benchmark + 141 (the point where it would out-place an average team 60% of the time). Teams below that, however weak,
are allowed.
