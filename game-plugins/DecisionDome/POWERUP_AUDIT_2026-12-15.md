# Decision Dome power-up audit (2026-12-15)

Owner's report: a wedge had 6 chickens and a frog. The owner expected the frog to make it 9 votes, but the result said 6.

## The frog: what the code does

- The frog is **-1 vote**. That is the MCC rule (`research/dome/mechanics_vote/README.md` item 24, wiki S1, H confidence), our `SPEC.md` item 5, the item name "Frog Egg (-1 vote)" and the power-up lore "Spawns a frog: -1 vote". **+3 is the Mega Chicken Egg.** So 6 chickens plus a frog should give **5**, not 9. Expecting 9 would mean the frog adds 3, which no MCC source supports. If you want a different rule, that needs a separate design decision. I did not change the values.
- I traced the frog end to end: grant, `EggService.makeEgg(FROG)`, right-click, `DomeSession.tryThrowEgg`, `VoteEngine.throwEgg`, the projectile hit, `landEgg`, `Chicken(kind=FROG)`, the `Frog` entity, `VoteTally.count`, `Wedge.addVote(-1)`, and the label shown at the reveal. The engine counts the frog as -1 in the wedge where its logical position is. The visible frog is teleported onto that logical position every tick, and wandering stops before the tally. The winner is chosen on the same signed score that the label shows.
- There is **no code path where a hatched frog counts as 0**. Without a vote log from that vote I could not reproduce "6".
  - `plugins/McmDecisionDome/logs/` only has votes from 2026-11-29. The newest one has no frog.
  - The likeliest explanation is two chickens standing on the same spot. The dial is small (radius 8.3), so 7 chickens could look like 6, and 7 - 1 = 6.
- **What probably made it look broken:**
  1. The dial label showed only the net number, so the frog's -1 was invisible.
  2. The Frog Egg's lore said "Right-click to throw at a game", the same as a normal egg. Players naturally throw it at the game they want, and the frog then takes a vote away from that game.
  3. The grant message ("received a Frog Egg") did not say what the egg does.

  All three are fixed below.

## Every item

| Item | How it's given | Expected | Path checked | Status |
|---|---|---|---|---|
| Decision Egg (base) | 1 per player at vote start | +1 where its chicken is at tally | throw → land → hatch → tally → label | **worked**; a missed egg was not refunded if the player held another dome egg → **fixed** |
| Frog Egg | power-up (egg), item goes to the team's first online member | -1 | as above, Frog entity | **counted correctly (-1)**; misleading lore, no breakdown on the label, a miss lost the egg → **fixed** |
| Mega Chicken Egg | power-up (egg) | +3, 170 % chicken | as above | **worked** (test: 6 + mega = 9); same lore, miss and label fixes |
| Mega Frog Egg | power-up (egg) | -3, 170 % frog | as above | **worked** (test: 6 + mega frog = 3); same fixes |
| Spell of Glacia | right-click item, 1 per team | freeze 1 random mob for the rest of the vote | `freezeChicken` (60 s) → `wander` skips it | **worked** |
| Spell of Mitosis | item | copy 1 random mob, the copy votes too | `duplicateChicken` keeps the kind (a frog copy is -1 too), visual spawned by `sync` | **worked** (test) |
| Spell of Waxing / Waning | item | 1 mob larger / smaller | `scale` ±25/-20 %, synced to `GENERIC_SCALE` | **worked** (cosmetic only, as the lore says; the vote value does not change) |
| Spell of Swapping | item | swap 2 random mobs | `swapChickens`; refunded when there are fewer than 2 mobs or it rolls the same mob twice | **worked** |
| Spell of Sticking | item | 1 random wedge sticky for 10 s | `stickyWedge(200)`; in that wedge 75 % of wander steps are skipped | **worked** |
| Coin of Fate | item (relic) | 50/50: every member gets an extra egg, or your own pod is dunked | `grantEggItem(CHICKEN)` / `dunk` + `strip` | **fixed**: using it after voting closed handed out eggs that can't be thrown (or still dunked). It is now kept until voting is open |
| Spellcheck | item (relic) | block spells/curses | `spellLockUntil` = 6 s | **worked**; lore said "ten seconds" → **fixed** to six |
| Swinging Watch | item (relic) | freeze every mob | `freezeAll(100)` = 5 s | **worked**; lore said "ten seconds" → **fixed** to five |
| Levitas, Infernus, Petrification, Transmutation, Entrapment, Freezing, Dunking | phase 2, off (`powerups.phase-2: false`) | — | code read only; `transmute` flips the sign and is counted (engine test) | **unverified in game** (not enabled) |

Display: the dial label, the new chat line and the tally all use `VoteTally.Line.score()`, the same signed total the winner is picked on. The title shows only the game name. No display shows a different number.

## Fixes (all marked `// owner 2026-12-15`)

- `Wedge`, `VoteTally`: mega chickens and mega frogs are counted per wedge. New `Line.breakdown()` returns text like "6 chickens, 1 frog".
- `DomeVenue`, `HubDialView`, `FallbackDialView`, `DomeArena.labelText`: at the reveal, the label shows the net count with a grey breakdown line under it.
- `DomeSession.showCounts`: passes the breakdown. `announceWinnerName`: one chat line with the winner's count, e.g. "5 votes (6 chickens, 1 frog)".
- `DomeSession.handleEggHit`: a missed egg is always given back while voting is open. Before, the `!hasDomeEgg` condition dropped a missed Frog/Mega egg whenever the thrower still held their normal egg.
- `EggService.makeEgg`: the lore depends on the kind. Frog eggs say "throw at a game you **don't want**: -1 vote", and mega eggs say +3 / -3.
- `PowerUpRegistry`: the Frog and Mega Frog lore now says to throw them at a game you don't want. Spellcheck lore now says 6 s and Swinging Watch 5 s, matching the code.
- `PowerUpService.grant`: the egg power-up announcement includes what the egg does. `coin_of_fate`: refused (and kept) outside VOTING.

## How it was verified

- `VoteEngineTest.ownerFrogReport()` (new) runs the real `throwEgg` → `landEgg` path for six chicken eggs and a Frog Egg into one wedge, then the phase clock up to the tally. It checks:
  - the score is 5 and the frog is recorded;
  - the winner is decided on the signed score;
  - the breakdown reads "6 chickens, 1 frog";
  - 6 + mega chicken = 9 and 6 + mega frog = 3;
  - a Mitosis copy of a frog is a frog (3 chickens + 2 frogs = 1).
- Run: `java -cp "target/classes;target/test-classes" com.mcm.games.decisiondome.VoteEngineTest`, result **106 passed, 0 failed** (83 before, plus the new cases).
- Built with `mvn -q -B -o package`. The jar was copied to `plugins/McmDecisionDome.jar` and `plugins/update/McmDecisionDome.jar`. The server was not restarted.
- Not verified in game: the label/chat text, the egg lore and the miss refund are Bukkit-side. Check them in the next `/dome test hub` with a Frog Egg.
