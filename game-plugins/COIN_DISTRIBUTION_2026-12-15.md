# Coin distribution after the 2026-12-15 scaling: how top-heavy is each game?

Made with `python tools/mcc_coins/simulate.py --trials 200` (live configs) and `--rev HEAD` (the configs before this change),
seed 20261215. Base coins only (before the event multiplier, the short-team boost and the ELO nerf).

**How to read it**
- **top 10% / top 25%**: share of the game's coins earned by the best 10% / 25% of players (an even game would be 10% / 25%).
- **top ÷ median**: the best player's coins divided by the median player's.
- **median ÷ bottom 10%**: the median divided by the 10th-percentile player (how far the bottom falls behind).
- **Gini**: 0 = everyone earns the same, 1 = one player earns everything.
- **1st team ÷ last**: the best team's total divided by the worst team's.
- **Verdict** by Gini: under 0.22 flat, 0.22-0.32 moderately top-heavy, 0.32-0.42 top-heavy, over 0.42 very top-heavy.

**Caveat.** The simulator uses one simple performance model for every game (hidden skill + noise, see the script header). It
reproduces the real MCC 4 averages within about 10% (checked with `--rev HEAD --players 29`), but its spread is only an
estimate: it gives the kill games (Sky Battle, Rocket Spleef) a little more spread than the real events showed. Compare games
with each other and old with new **within the same model**; the real payouts are listed for reference.

## Summary at 30 players (teams of 4), new rules

| Game | Gini N=20/30/40/50 | top 10% | top 25% | top ÷ median | median ÷ bottom 10% | 1st team ÷ last | old Gini (same model, N=30) | real Gini, last event (old rules) | verdict |
|---|---|---|---|---|---|---|---|---|---|
| TGTTOS | 0.30/0.31/0.32/0.32 | 21% | 47% | 2.8 | 2.4 | 3.2 | 0.28 | 0.33 (MCC 4) | moderately top-heavy |
| Race | 0.30/0.31/0.31/0.31 | 21% | 47% | 2.8 | 2.3 | 3.0 | 0.30 | 0.40 (MCC 4) | moderately top-heavy |
| **Ace Race** | 0.44/0.45/0.44/0.44 | 25% | 55% | 3.3 | **11.0** | 5.5 | 0.32 | 0.32 (MCC 4) | **very top-heavy** |
| Survival Games | 0.22/0.23/0.24/0.24 | 20% | 42% | 2.6 | 1.6 | 2.9 | 0.22 | 0.21 (MCC 4) | moderately top-heavy (nearly flat) |
| Battle Box | 0.24/0.26/0.23/0.23 | 18% | 42% | 2.1 | 2.3 | 4.9 | 0.26 | 0.27 (MCC 4) | moderately top-heavy |
| Sky Battle | 0.38/0.38/0.39/0.39 | 27% | 53% | 4.3 | 2.8 | 5.4 | 0.40 | 0.31 (MCC 4) | top-heavy |
| Hole in the Wall | 0.31/0.30/0.30/0.29 | 21% | 46% | 2.6 | 2.7 | 2.8 | 0.32 | 0.30 (MCC 4) | moderately top-heavy |
| Rocket Spleef | 0.40/0.40/0.40/0.40 | 25% | 54% | 3.7 | 3.6 | 3.8 | 0.42 | 0.42 (MCC 4) | top-heavy |
| Bingo | 0.19/0.21/0.22/0.22 | 17% | 40% | 1.8 | 1.9 | 4.1 | 0.17 | 0.15 (MCC 4) | flat |
| Meltdown | 0.20/0.22/0.22/0.23 | 18% | 41% | 2.2 | 1.8 | 3.7 | 0.21 | 0.25 (MCC 4) | flat to moderately top-heavy |
| Parkour Warrior | (not simulated: individual, no player-count effect) | | | | | | | 0.16 (MCC 3) | flat |
| Parkour Tag | (not simulated: always 9 rounds, per-member pools) | | | | | | | 0.28 (MCC 2) | moderately top-heavy |
| Build Mart | (unchanged, owner) | | | | | | | 0.17 (MCC 1) | flat |

**Verdicts in plain English**
- **TGTTOS, Race:** moderately top-heavy, unchanged in character. The full MCC top-10 bonus (now x 6 / rounds instead of x0.6 /
  x0.8) makes the top a little richer than before in TGTTOS (Gini 0.28 -> 0.31); nobody who finishes gets 0.
- **Ace Race: very top-heavy, the outlier.** Cutting the checkpoint coins (owner) means a racer who does not finish (a third of
  the field in MCC 4) now gets only ~25 coins (2 per checkpoint) against ~350 for an average finisher; the median player earns
  11x the bottom 10%. Before, the 10-coin checkpoints gave non-finishers 100-170. If that is too harsh, raise `checkpoint` (each
  +1 adds ~20 coins per player on average) and lower the total with a weight, or pay checkpoint coins only to racers who do not
  finish.
- **Survival Games:** nearly flat (placement is half the game and paid to every team member). Unchanged.
- **Battle Box:** moderately top-heavy; the round-win pool dominates, so the team gap (best ÷ worst team ~5x) is larger than the
  player gap. Unchanged in character.
- **Sky Battle:** top-heavy (kills are ~45% of the game), slightly **less** than before: the x1.25 kill-heavy skew is gone, and the
  outlive coins (which everyone alive earns) are back to MCC's share at every player count.
- **Hole in the Wall:** moderately top-heavy, slightly flatter than before (the 140/100/45 placement went back to MCC 100/70/30;
  the target is reached through walls, which everyone survives).
- **Rocket Spleef:** top-heavy by design (MCC Rush's placement pays the top quarter well), unchanged in character.
- **Bingo:** still the flattest team game, a little less flat than before (the claim-order decay rewards the first team to a
  square). The team gap grows with the team count (more teams share the decayed claims).
- **Meltdown:** flat to moderately top-heavy (team crates and placement are shared), unchanged in character.

**Flag:** Ace Race is now clearly more top-heavy than every other game (Gini 0.44, the next is Rocket Spleef at 0.40 by design).
Sky Battle and Rocket Spleef are the other top-heavy games; both are kill / placement games in MCC too.

## Every player count (teams of 4)

| Game | N | top 10% | top 25% | top ÷ median | median ÷ bottom 10% | Gini | 1st team ÷ last |
|---|---|---|---|---|---|---|---|
| TGTTOS | 20 / 30 / 40 / 50 | 21 / 21 / 22 / 22% | 45 / 47 / 46 / 44% | 2.6 / 2.8 / 2.9 / 2.9 | 2.2 / 2.4 / 2.4 / 2.4 | 0.30 / 0.31 / 0.32 / 0.32 | 2.4 / 3.2 / 3.2 / 3.8 |
| Race | 20 / 30 / 40 / 50 | 21 / 21 / 22 / 22% | 44 / 47 / 45 / 44% | 2.6 / 2.8 / 2.9 / 2.9 | 2.1 / 2.3 / 2.2 / 2.4 | 0.30 / 0.31 / 0.31 / 0.31 | 2.3 / 3.0 / 3.0 / 3.5 |
| Ace Race | 20 / 30 / 40 / 50 | 25 / 25 / 24 / 24% | 53 / 55 / 52 / 50% | 3.5 / 3.3 / 3.0 / 3.1 | 9.8 / 11.0 / 10.7 / 10.9 | 0.44 / 0.45 / 0.44 / 0.44 | 3.9 / 5.5 / 4.8 / 7.3 |
| Survival Games | 20 / 30 / 40 / 50 | 19 / 20 / 20 / 20% | 40 / 42 / 41 / 40% | 2.4 / 2.6 / 2.9 / 3.0 | 1.6 / 1.6 / 1.6 / 1.6 | 0.22 / 0.23 / 0.24 / 0.24 | 2.3 / 2.9 / 3.0 / 3.5 |
| Battle Box | 20 / 30 / 40 / 50 | 18 / 18 / 17 / 17% | 39 / 42 / 38 / 37% | 2.0 / 2.1 / 2.0 / 2.1 | 2.4 / 2.3 / 2.1 / 2.1 | 0.24 / 0.26 / 0.23 / 0.23 | 3.5 / 4.9 / 3.9 / 4.4 |
| Sky Battle | 20 / 30 / 40 / 50 | 27 / 27 / 28 / 28% | 51 / 53 / 51 / 50% | 3.9 / 4.3 / 4.9 / 5.1 | 2.8 / 2.8 / 2.9 / 2.8 | 0.38 / 0.38 / 0.39 / 0.39 | 3.7 / 5.4 / 5.5 / 6.7 |
| Hole in the Wall | 20 / 30 / 40 / 50 | 22 / 21 / 21 / 20% | 45 / 46 / 43 / 41% | 2.6 / 2.6 / 2.6 / 2.6 | 2.5 / 2.7 / 2.7 / 2.7 | 0.31 / 0.30 / 0.30 / 0.29 | 2.1 / 2.8 / 2.5 / 2.9 |
| Rocket Spleef | 20 / 30 / 40 / 50 | 26 / 25 / 25 / 26% | 52 / 54 / 51 / 50% | 3.7 / 3.7 / 3.9 / 4.1 | 3.4 / 3.6 / 3.4 / 3.4 | 0.40 / 0.40 / 0.40 / 0.40 | 2.7 / 3.8 / 3.6 / 4.5 |
| Bingo | 20 / 30 / 40 / 50 | 15 / 17 / 18 / 18% | 36 / 40 / 39 / 37% | 1.6 / 1.8 / 1.9 / 2.0 | 1.8 / 1.9 / 1.7 / 1.7 | 0.19 / 0.21 / 0.22 / 0.22 | 2.8 / 4.1 / 4.0 / 4.7 |
| Meltdown | 20 / 30 / 40 / 50 | 17 / 18 / 18 / 19% | 37 / 41 / 39 / 38% | 1.9 / 2.2 / 2.3 / 2.5 | 1.7 / 1.8 / 1.8 / 1.8 | 0.20 / 0.22 / 0.22 / 0.23 | 2.6 / 3.7 / 3.6 / 4.3 |

The full tables (including the old rules simulated and every real event from `mcc1-4.json`) are printed by the script.

## Update (same day): Ace Race rebalanced
Owner: raise checkpoint coins so non-finishers earn more, cut the rest to stay consistent. Now checkpoint 7, lap 10,
finish 200 (-5 per place, stretched to the field), placement table halved (150/120/90/60x6/30x5/8x5).
Simulated: average 251 / 248 / 245 / 246 at 20 / 30 / 40 / 50 racers; Gini 0.29 at every size (was 0.45),
top 25% get ~42% (was 55%), a non-finisher earns ~100 (was ~40) against ~320 for an average finisher.
Ace Race is now "moderately top-heavy", in line with TGTTOS and Race.
