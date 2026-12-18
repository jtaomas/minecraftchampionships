# Sky Battle: Skymart prices and ore values

Checked 2026-12-15 against the MCC wiki. Code: `Skymart.java` (`PRICE`, `BOW_PRICE`, `ROD_PRICE`, `CROSSBOW_PRICE`,
`HAT_PRICE`, `ARROW_PRICE`, `onBreak`), node placement in `MccLoot.java` (`addNodes`, `diamondsUnderGold`).

## Sources

- **W1**: official MC Championship wiki, https://mcchampionship.wiki.gg/wiki/Sky_Battle, sections "Gold and Diamonds" and
  "Skymart Shop". The page was last edited on 19 November 2026; read on 2026-12-15. An older saved copy
  (`game-plugins/research/mcc_archive/sky_battle/sb-2/downloads/mcc-wiki_sky-battle.html`) has the same numbers.
- **Fandom** (https://mcc.fandom.com/wiki/Sky_Battle): the page predates the Skymart (it lists maps up to MCC 21 and no
  shop or ore values), so it is no source for prices. `mcchampionship.wiki.gg/wiki/Skymart` does not exist (404).
- **Refs**: the owner's MCC footage (scratchpad `skybattle_refs/`): 06 = "Leather Pants" tooltip, "Cost: 280/30";
  07 = "Stone Sword" tooltip, "Cost: 240/60"; 08 = chat "purchased Chainmail Leggings for 60 Gold!".

## Ore values (W1; unchanged, already right)

| Block | Value |
|---|---|
| Gold ore | 5 gold |
| Raw gold block | 10 gold |
| Gold block | 25 gold |
| Diamond ore | 1 diamond |
| Diamond block | 9 diamonds |
| Kill | +1 diamond (W1: "one diamond per elimination"; `skymart.diamonds-per-kill: 1`) |

Gold is one pool per team; diamonds are personal (owner 2026-12-18). Diamond ore goes under every second gold deposit (owner 2026-12-18, was every deposit). The wiki does not say whether the pools are shared.

## Upgrades (gold), whole team, for the round

| Slot | Starter | Tier I | Tier II | Tier III | Tier IV | Source |
|---|---|---|---|---|---|---|
| Sword | Wooden | Golden 40 | Stone 80 | Iron 160 | Diamond 300 | W1 (see conflict below) |
| Chestplate | none | Leather Tunic 30 | Chainmail 60 | Iron 120 | Diamond 240 | W1 |
| Leggings | **none** | **Leather Pants 30** | Chainmail 60 | Iron 120 | Diamond 240 | W1, refs 06 + 08 |
| Boots | Leather | Chainmail (Feather Falling I) 30 | Iron (FF II) 60 | Diamond (FF III) 120 | - | W1 |
| Pickaxe | Iron (Efficiency III) | Diamond (Eff III) 50 | Golden (Eff X) 100 | - | - | W1 |

## Items and hats

| Item | Price | Source |
|---|---|---|
| Bow | 30 gold | W1 |
| Fishing Rod | 40 gold | W1 (15 before MCC AZ) |
| Crossbow (Quick Charge I) | 60 gold | W1 |
| 8 Arrows | 15 gold | **not on the wiki**: our own item (owner 2026-12-11), price kept |
| Hat (Archer's Hood / Foam Helmet / Sharp Helmet) | 2 diamonds, one per player per round | W1 |

## Changes made on 2026-12-15

| What | Before | After | Why |
|---|---|---|---|
| Leggings path | Leather Pants (starter) -> Chainmail 60 -> Iron 120 -> Diamond 240 | none (starter) -> Leather Pants 30 -> Chainmail 60 -> Iron 120 -> Diamond 240 | W1 lists Leather Pants at 30, and ref 06 shows them for sale at 30. The start kit no longer has leggings. |

Every other price and ore value already matched W1 and was left as it was.

## Conflicts and gaps

- **Stone Sword: 80 (W1) or 60 (ref 07)?** Ref 07 is MCC footage from the event (MCC AZ), and its tooltip shows "Cost: 240/60"
  for the Stone Sword. W1 lists 80, and its history has no price change for the sword. We follow the wiki as the owner asked,
  so the price is **80**. If the owner trusts the footage more, change `PRICE[SWORD][1]` to 60 in `Skymart.java`.
- Arrows: not sold in MCC according to W1. The 8-arrow bundle for 15 gold is ours, so its price is kept.
- W1 gives no prices for starter items (Wooden Sword, Leather Boots, Iron Pickaxe). They are free in the start kit.
- W1 does not say where the nodes are or how many there are. Our placement: spawn barrels get 1 gold ore and 1 raw gold
  block, outer barrels get 1 gold block, and centre barrels get 2 raw gold blocks. The maps keep their own gold blocks and
  ores. Under each gold deposit with solid floor beneath it, the lowest supporting block becomes diamond ore. A deposit is
  one gold block, or a group of touching gold blocks.
