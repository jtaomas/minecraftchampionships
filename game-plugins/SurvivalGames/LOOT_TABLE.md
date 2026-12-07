# Survival Games loot (1.21 MCC combat variety)

**Chest sizes:** outer 5-7 items, good 6-8, cornucopia/centre 7-10. Each chest rolls distinct items with at most one piece per armour slot. There are no refills (`timings.refill-middle: false`).

## Outer & Good Chests
- **Weapons & Ranged:** Stone Sword, Iron Sword, Stone Axe, Iron Axe, Bow, Crossbow, Arrows (8-16), Spectral Arrows (4-8), Tipped Arrows (Slowness), Shield, Fishing Rod
- **Armour:** Leather, Chainmail, Iron Boots (incl. Feather Falling I in Good), Iron Helmet / Leggings
- **Blocks & Utility:** Oak Planks (8-14), Cobblestone (8-14), Scaffolding (6-12), Snowballs (4-8), Wind Charges (3-6), Cobwebs, Water Bucket, Flint and Steel, Experience Bottles (Good), Light Enchanted Books (Protection I / Sharpness I / Quick Charge I in Good)
- **Food & Potions:** Steak, Porkchop, Bread, Golden Carrot, Golden Apple (Good), Chorus Fruit, Cake, Splash Healing / Swiftness / Slow Falling, Lingering Poison (Good), Splash Harming (low weight)

## Cornucopia / Centre Chests
- **Weapons & Ranged:** Iron Sword, Sharpness I Iron Sword, Diamond Sword (rare), Iron Axe, Power I Bow, Quick Charge I Crossbow, Trident (rare), Shield, Heavy Mace (rare, 0.06x rate), Tactical TNT (1-2), Tipped Arrows (Harming / Slowness)
- **Armour:** Chainmail, Iron (including Iron Chestplate & Feather Falling I Boots), rare Diamond piece
- **Utility & Consumables:** Golden Apple, Golden Carrots, Ender Pearl, Wind Charges (4-8), Experience Bottles (3-6), Enchanted Books (Protection I / Sharpness I / Power I / Quick Charge I), Splash Healing / Regeneration / Swiftness / Harming (reduced weight), Lingering Poison, Lava Bucket, Cobwebs

## Owner changes (2026-11-30 evening)
- Diamond gear: each of diamond sword / helmet / chestplate / leggings / boots is a flat 5% extra roll in every chest (any tier), about 23% for at least one piece.
- Crafting materials: iron ingots (1-3, all chests), leather (2-4, outer/good), planks and cobblestone (outer/good only, not the Cornucopia). String is a flat 3% extra (1-2).
- Trident has Loyalty I.
- Removed: Arrows of Harming, chorus fruit, water bucket, scaffolding, cobwebs, oak boat, flint and steel (no block placement in Hunger Games).

## Owner changes (2026-12-07)
All of these are flat, independent extras rolled in every chest (any tier) on top of the normal item count; they go into the empty slots after the rolled items, so a chest never overflows its 27 slots (worst case 26). Chances and amounts are in `config.yml` `loot:` (read at every round start; the defaults below are in `LootTable.java`).
- Diamond sword / helmet / chestplate / leggings / boots: 2 % each (was 5 %), about 10 % of chests with at least one piece.
- Trident (Loyalty I): removed from the weighted pool, flat 1 %.
- Multishot I book: flat 2 %. Flame I book: added to the weighted pool with the same weights as Power I and Quick Charge I.
- Raw resources (the old weighted iron ingot / leather entries and the 3 % string and 4 % lapis extras are gone):

| Item | Chance | Amount |
|---|---|---|
| Sticks | 60 % | 3-8 |
| Iron ingots | 30 % | 8-12 |
| Gold ingots | 20 % | 3-6 |
| Leather | 15 % | 8-12 |
| String | 20 % | 3-6 |
| Feathers | 20 % | 4-8 |
| Flint | 15 % | 2-4 |
| Lapis lazuli | 12 % | 2-4 |
| Diamonds | 4 % | 1-2 |
