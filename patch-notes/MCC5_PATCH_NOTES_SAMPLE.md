# MCC 5 Patch Notes
*All changes since MCC 4 (14 Dec)*

---

## Event-wide

**General**
- Coins now scale with lobby size. Every game targets roughly the same coins per player, whether there are 20 or 50 of us.
- Short-team boosts (team of 3 = x4/3) and the ELO-cap nerf now apply to **team coins only**. Your individual coins are always your own, unboosted.
- Teams can now have up to 6 players (admin-set). Big teams take no coin penalty.
- Late joiners now play the current round where fair, otherwise the next one. Their team keeps its short-team boost while they wait.
- Team moves mid-game now happen instantly in every game.
- New: `/tc <message>` for team chat. `/tc` on its own toggles team chat; start a message with `!` to talk to everyone.
- Shields are craftable again (old 1.8 combat plugin removed).

**Presentation**
- New: **COIN MULTIPLIER** splash whenever the multiplier changes between games.
- New: **FINAL DUELISTS** reveal before the final standings, naming the two Dodgebolt teams.
- New: **Moving Up! / Personal Best!** at the end of a game when you beat your own average for that game.
- The 3rd/2nd/1st reveal is replaced by MCC's single **Game Over!** title. Rounds now end with **Round Over!** and MCC's round-end music.
- "<Team> was eliminated!" now plays MCC's team-eliminated sound.

---

## HUD (all games)
- New: **team row** top-left. Your team's icon, your teammates as their real skin faces (skull when dead or out), then every other team. Eliminated teams go grey with a red cross.
- New: **kill counter** top-right in PvP games.
- New: **event banners** in MCC style (red icon box and red text) for big moments like border shrinks, TNT Time and overtime. See each game below for its banners.
- Your team logo now sits between your hearts and hunger. MCC-style hearts, hunger and hotbar.
- MCC-style inventory screen in every game.
- Tab list redone in MCC's layout: ranked teams with members underneath. It now fills the screen at any GUI scale.
- HUD works on 1.21.1, 1.21.11 and 26.3. Every other version gets the team row and kills in the top bar instead.

---

## Ace Race
- The trident is now permanent for the whole race: one trident, never taken away, can't break.
- **Clouds 2: Riptide I.** All other maps: Riptide II.
- Riptiding into another racer no longer kills your momentum.
- Falling off the course now sends you straight back to your checkpoint, instead of after ~4 s of falling.
- Respawn points only move forward. Fixes being sent from checkpoint 9 back to 4.
- Fixed checkpoints 3, 7 and 8 on Clouds 2. Elytras are taken away at the end of each flight section.
- Speed and jump pad effects now clear when you respawn.
- MCC-style **Lap n/N** titles with your time difference.
- Checkpoint, lap, finish and placement coins halved. Coins are now spread more evenly across the field.

## Battle Box
- Benched players now earn a bench share: the average of what their playing teammates earned that match. It counts for the team, not the benched player's individual coins.
- Short teams get their own boost in matches again.
- With a 6-player team, 2 players sit out each round. Who sits out rotates evenly.
- New sounds: gates opening, wool placed, centre filled.

## Bingo but Fast
- Item coins now drop by claim order: 1st team to claim gets 100%, then 87.5%, 75%, 62.5% and 50%.
- MCC countdown, go and victory sounds.

## Build Mart
- Every build room now has 5 furnaces (instant smelting), 5 crafting tables and 5 stonecutters.
- Banner: **GOLDEN BUILD AVAILABLE!**
- New build sounds.

## Decision Dome
- New: game cubes replace the ceiling boxes and flip on reveal, plus a COIN MULTIPLIER board.
- New: roll call before voting. The reveal shows each game's vote breakdown ("5 votes (6 chickens, 1 frog)").
- **Curse of Dunking is in.** A dunked team's pod crumbles and they drop into a pool, with a title and chat call-out.
- Thrown chickens and frogs glow in your team colour.
- Every power-up now announces itself ("<team> used <item>") and shows a visible effect.
- Fixes:
  - Sticking holds chickens for the whole vote.
  - Swapping can't double pick.
  - Coin of Fate flips 3 times.
  - Caged teams can't throw.
  - Late joiners get their items.

## Dodgebolt
- 16 new sounds: shots, hits, pickups, lava falls, player out, arena shrink, round win/lose, match point, last standing, champion.
- Crowd reactions.
- The top strip now shows players as their skin faces.
- Banner: **ARENA SHRINKING!**
- A 6-player team plays 4 at a time. The extras watch from the stands and rotate in.

## Hole in the Wall
- New arena: NORTH / EAST / SOUTH / WEST bays. Walls come out of their side's bay.
- Every wall is now rated 1–10. Difficulty climbs smoothly from 3 to 8 over 3 minutes instead of jumping between easy, medium and hard pools. Hard walls can still show up early, but rarely.
- Wall speed climbs on the same curve (3.3 → 8 blocks/s).
- Wall coins back to MCC's value.
- Banners: **WALL SPEED INCREASED!**, **WALL DIFFICULTY INCREASED!**, **PLATFORM SHRINKING!**, **DOUBLE WALLS!**, **TRIPLE WALLS!**
- New wall-pass sound.

## Meltdown
- A round now ends as soon as one team is left. Before, the last team could keep mining core crates alone.
- Anyone in a doorway when its shutter comes down is eliminated, frozen or not.
- New: **brittle ice.** 14 patches per round crack under you and drop you into the lava.
- New: **minimap** top-left showing rooms, crates, heaters and melting rooms.
- New: **door sirens** spin and wail when a room starts melting.
- Shorter connector tunnels (5 blocks). Rebuilt central room.
- Telepickaxe now has Efficiency II, so crates take ~0.9 s.
- Crate coins go to every team member.
- A thaw now takes back exactly what the freeze paid.
- Picking up your own heater starts its 10 s cooldown (real MCC). Heaters can be placed in connectors.
- Banners: **MELTDOWN WARNING!**, **ROOM MELTING!**, **CORE DOORS OPEN!**, **CAPTURE CRATES UNLOCKED!**, **FULL MELTDOWN IMMINENT!**, **OVERTIME!**, plus **FREEZE / DOUBLE / TRIPLE FREEZE** call-outs.
- Your death counter shows how many times you've been frozen.

## Parkour Tag
- MCC sounds and chat.
- Tagged players show as skulls on the team row.

## Parkour Warrior
- Banner: **OVERTIME! ONE FALL ENDS IT**
- New medal sound.

## Race & TGTTOS
- Finish coins now start at the number of racers and drop by 1 per place. Every finisher earns at least 1.
- MCC finish chat lines. The top-5 list at the end stays.
- Late joiners now actually get a racer (they were being dropped).
- The results page shows every finisher's time and gap to 1st.

## Rocket Spleef
- Banners: **ELYTRAS BREAK IN 5S!**, **TNT TIME!**
- Survival coins now scale with lobby size.
- New rocket and TNT sounds.

## Sky Battle
- New: **SKYMART.** The shop now opens from the crafting area of your inventory instead of the hotbar emerald.
- Prices now match the MCC wiki. Only change: no free leggings, Leather Pants cost 30.
- Gold sources: ore 5, raw gold block 10, gold block 25. Raw gold blocks now spawn by spawn and centre barrels.
- **Diamonds are now a team pool**, like gold (still +1 per kill). Diamond ore sits under most gold deposits.
- Gold and diamond counters next to your team logo, with +/− popups.
- Crouching for 10 s straight makes you glow in your team colour for 30 s (anti-tunnelling).
- Metro: soul sand elevators in all 18 towers.
- Fixed: bubble columns now work. Glass panes, bars and fences now connect on all MCC maps.
- Banners: **BORDER SHRINKING!**, **BORDER LOWERING!**, **BORDER REACHED THE MIDDLE!**, **FINAL FIGHT!**, **OVERTIME!**

## Survival Games
- Players are now in adventure mode, so no placing or breaking blocks.
- 30 crafting tables are now placed around every map. The 2x2 inventory grid crafts nothing.
- TNT: right-click a block to drop it lit.
- Cake removed from loot.
- New: **death recap.** When you die you see who you damaged and who damaged you most in your last 30 seconds, in hearts.
- Banners: **GRACE PERIOD OVER!**, **BORDER SHRINKS IN 30S**, **BORDER SHRINKING!**, **FINAL SHRINK!**, **HEIGHT LIMIT COMING DOWN!**, **MIDDLE CHESTS REFILLED!**, **COIN CRATE INCOMING!**, **COIN CRATE LANDED!**, **LAST STAND! HEALTH DRAINING**, **OVERTIME!**
- New border and airdrop sounds.

---

## Website (glenaven.com)
- Individual standings and the plaza top 10 now use **base coins**: your own coins, without the game multiplier or team boosts.
- ELO is now based on the same base coins. The 3000 rating cap is gone.
- Team picker: one team lock per person. Admin can set teams of up to 6.
- Results page: Sky Battle, Meltdown and Ace Race now have their own round-by-round views. Race and TGTTOS show everyone's finish time.
