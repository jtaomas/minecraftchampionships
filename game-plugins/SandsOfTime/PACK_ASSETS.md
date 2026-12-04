# Sands of Time: pack assets (imported from the MCC x Minecraft 15th Anniversary Bedrock pack)

Imported 2026-12-01 into the LIVE pack `plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip` (now 17.2 MB; the server computes the SHA-1 at startup).
Sources are versioned under `resourcepack/pack/assets/mcc15/...` (new files) and `resourcepack/pack_merge_mcc15/` (the merged copies of shared files: `sounds.json`, `models/item/bow|paper.json`, `items/bow|paper.json`). Build script: `resourcepack/src/import_mcc15.py` (+ `import_mcc15_merge.py`). Pack format 34 (1.21.1): items use `custom_model_data` overrides in `models/item/<base>.json`; the 1.21.4-style `items/<base>.json` is kept in sync.
Namespaces: new art lives in `mcc15`; sound events keep the conventions the game code already uses (`mcc.*` in the minecraft namespace for Grid Runners / Sands of Time, `mcc15:md.*` for Meltdown). **Never** show a glyph to a player without the pack (see `resourcepack/README.md`, `McmFx.hasPack`).

Everything below was converted from files that exist in the Bedrock pack unless the row says ORIGINAL. Sounds are Vorbis `.ogg` already (no conversion needed; a few mono copies were made for positional playback). Textures are the original PNGs. Bedrock `.geo.json` models were converted to Java item models (static pose; see Models).

There are no mummy, sphinx or ambience sound files in the Bedrock pack (the ambience of the real game is the music bed and the hourglass ticks below). Sphinx / tomb / mummy art does not exist in this pack either; the pack's Sands of Time art is the temple block set, hourglass, treasure chests, key podiums, armour podiums, coin piles and sand piles.

## Sounds: new in this import
| Java sound key | Plays | Pack file(s) | Use for |
|---|---|---|---|
| `mcc.music.sands_of_time_full` | stream | `mcc/music/sands_of_time_full` | full Sands of Time game music (253 s). The live mcc.music.sands_of_time is a 30 s clip. |
| `mcc.sot.sparkle_set` | one-shot | `mcc/sot/sparkle_2`, `mcc/sot/sparkle_3`, `mcc/sot/sparkle_4`, `mcc/sot/sparkle_5`, `mcc/sot/sparkle_6`, `mcc/sot/sparkle_8` | six extra sparkle variants (coin/treasure sparkle); the original sparkle1 is mcc.sot.sparkle. Play a random one for variety. |

## Sounds that were ALREADY in the live pack for Sands of Time (unchanged)
| Existing key (already in the live pack) | File |
|---|---|
| `mcc.lock_in` | `mcc/countdown/lock_in` |
| `mcc.gameplay.armor_upgrade` | `mcc/gameplay/armor_upgrade` |
| `mcc.sot.chest_open` | `mcc/gameplay/chest_open` |
| `mcc.sot.chest_wrong` | `mcc/gameplay/chest_wrong` |
| `mcc.sot.key_gold` | `mcc/gameplay/key_gold` |
| `mcc.sot.key_vault` | `mcc/gameplay/key_vault` |
| `mcc.sot.rescue` | `mcc/gameplay/rescue` |
| `mcc.sot.sand_place` | `mcc/gameplay/sand_place`, `mcc/gameplay/sand_place_2`, `mcc/gameplay/sand_place_3` |
| `mcc.sot.sparkle` | `mcc/gameplay/sparkle` |
| `mcc.sot.team_vault` | `mcc/gameplay/team_vault` |
| `mcc.sot.timer_10` | `mcc/gameplay/timer_10` |
| `mcc.sot.timer_20` | `mcc/gameplay/timer_20` |
| `mcc.sot.timer_30` | `mcc/gameplay/timer_30` |
| `mcc.music.sands_of_time` | `mcc/music/sands_of_time` |
| `mcc.ui.coins_big` | `mcc/ui/coins_big` |
| `mcc.ui.coins_small` | `mcc/ui/coins_small` |
| `mcc.victory.big_success` | `mcc/victory/big_success` |
| `mcc.victory.end` | `mcc/victory/game_end` |
| `mcc.victory.grid_runners` | `mcc/victory/gr_win` |
| `mcc.victory.small_success` | `mcc/victory/small_success` |
| `mcc.victory.win` | `mcc/victory/win` |
| `mcc.music.sands_of_time_full` | `mcc/music/sands_of_time_full` |
| `mcc.sot.sparkle_set` | `mcc/gameplay/sparkle`, `mcc/sot/sparkle_2`, `mcc/sot/sparkle_3`, `mcc/sot/sparkle_4`, `mcc/sot/sparkle_5`, `mcc/sot/sparkle_6`, `mcc/sot/sparkle_8` |

Bedrock source mapping (identical files): `sot/key_pickup_gold`=`mcc.sot.key_gold`, `key_pickup_vault`=`mcc.sot.key_vault`, `lock_in`=`mcc.lock_in`, `rescue`=`mcc.sot.rescue`, `sand_place1-3`=`mcc.sot.sand_place`, `sandtimer_10/20/30sec`=`mcc.sot.timer_10/20/30`, `teamvault_open`=`mcc.sot.team_vault`, `treasure_chest_open/wrong`=`mcc.sot.chest_open/chest_wrong`.

## Sound events defined in the Bedrock pack but whose .ogg is NOT shipped in it
| Bedrock event | Missing file(s) | Use instead |
|---|---|---|
| `door_vault` | door_vault | `mcc.sot.key_vault` + `Sound.BLOCK_IRON_DOOR_OPEN` |
| `door_wood` | door_wood | `Sound.BLOCK_WOODEN_DOOR_OPEN` |
| `gate_close` | gate_close | `Sound.BLOCK_IRON_DOOR_CLOSE` |
| `gate_open` | gate_open | `mcc.gate_open` |
| `gold_drop` | gold_drop1, gold_drop2, gold_drop3 | `Sound.ENTITY_ITEM_PICKUP` / `mcc.ui.coins_small` |
| `puzzle_complete` | puzzle_complete | `mcc.gr.glyph_complete` |
| `sand_falling` | sand_falling1, sand_falling2 | `Sound.BLOCK_SAND_BREAK` |
| `sand_full` | sand_full | `mcc.sot.timer_30` |
| `sand_sacrifice` | sand_sacrifice | `mcc.sot.sand_place` |
| `sands_grace_period` | sands_grace_period | `mcc.lock_in` |
| `sparkle` | sparkle7 | covered: `mcc.sot.sparkle_set` has sparkle1-6,8 |
| `statue_break` | statue_break1, statue_break2, statue_break3 | `Sound.BLOCK_STONE_BREAK` / `BLOCK_DEEPSLATE_BRICKS_BREAK` |
| `tomb_open` | tomb_open | `Sound.BLOCK_STONE_BUTTON_CLICK_ON` + `mcc.sot.team_vault` |
| `vault_open` | vault_open | `mcc.sot.team_vault` |

(Not imported on purpose: hub NPC voice lines `creator_sands.*`.)

## Items (custom_model_data)
| Item model | custom_model_data | Base item | What it is |
|---|---|---|---|
| `mcc15:item/sot_key_iron` | 15001 | `trial_key` | iron key (from staged conversion mcc15_sandsoftime) |
| `mcc15:item/sot_key_gold` | 15002 | `trial_key` | gold key (from staged conversion mcc15_sandsoftime) |
| `mcc15:item/sot_key_diamond` | 15003 | `trial_key` | diamond key (from staged conversion mcc15_sandsoftime) |
| `mcc15:item/sot_key_netherite` | 15004 | `trial_key` | netherite key (from staged conversion mcc15_sandsoftime) |

3D models (ItemDisplay with a `paper` stack): chests, key podiums, armour podium pieces, coin piles, sand pile, hourglass, flower.

| Model (3D, for an `ItemDisplay`) | custom_model_data on `paper` | Scale to apply | Notes |
|---|---|---|---|
| `mcc15:item/sot/chest_iron` | 15500 | 1.0 | iron treasure chest - approximations: multi-axis rotation reduced to one axis; rotation -17.5 approximated as 22.5; rotation 14.76689 approximated as -22.5 |
| `mcc15:item/sot/key_podium_iron` | 15501 | 1.044 (model was shrunk to fit Java's 48-unit limit) | iron key podium |
| `mcc15:item/sot/chest_gold` | 15502 | 1.0 | gold treasure chest - approximations: multi-axis rotation reduced to one axis; rotation -17.5 approximated as 22.5; rotation 14.76689 approximated as -22.5 |
| `mcc15:item/sot/key_podium_gold` | 15503 | 1.089 (model was shrunk to fit Java's 48-unit limit) | gold key podium |
| `mcc15:item/sot/chest_diamond` | 15504 | 1.0 | diamond treasure chest - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game); multi-axis rotation reduced to one axis; rotation -17.5 approximated as 22.5; rotation 14.76689 approximated as -22.5 |
| `mcc15:item/sot/key_podium_diamond` | 15505 | 1.027 (model was shrunk to fit Java's 48-unit limit) | diamond key podium |
| `mcc15:item/sot/chest_netherite` | 15506 | 1.0 | netherite treasure chest - approximations: multi-axis rotation reduced to one axis; rotation -17.5 approximated as 22.5; rotation 14.76689 approximated as -22.5 |
| `mcc15:item/sot/key_podium_netherite` | 15507 | 1.089 (model was shrunk to fit Java's 48-unit limit) | netherite key podium |
| `mcc15:item/sot/armor_boots` | 15508 | 1.0 | armour podium piece: boots - approximations: multi-axis rotation reduced to one axis; rotation -45.38688 approximated as 45 |
| `mcc15:item/sot/armor_chestplate` | 15509 | 1.0 | armour podium piece: chestplate - approximations: multi-axis rotation reduced to one axis; rotation -48.54712 approximated as 45 |
| `mcc15:item/sot/armor_leggings` | 15510 | 1.088 (model was shrunk to fit Java's 48-unit limit) | armour podium piece: leggings - approximations: multi-axis rotation reduced to one axis; rotation -49.92928 approximated as 45 |
| `mcc15:item/sot/coin_small` | 15511 | 1.0 | small gold coin pile |
| `mcc15:item/sot/coin_medium` | 15512 | 1.0 | medium gold coin pile |
| `mcc15:item/sot/coin_large` | 15513 | 1.0 | large gold coin pile |
| `mcc15:item/sot/sand_blocks` | 15514 | 1.094 (model was shrunk to fit Java's 48-unit limit) | sand block pile - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game) |
| `mcc15:item/sot/hourglass` | 15515 | 4.202 (model was shrunk to fit Java's 48-unit limit) | HOURGLASS (sand timer), 67 cubes - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game) |
| `mcc15:item/sot/flower` | 15516 | 1.0 | temple flower decor - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game); rotation -160 approximated as 45; rotation -20 approximated as -22.5; rotation -20 approximated as 22.5 |

The hourglass (`sot/hourglass`, 67 cubes) is large: the stored model is 0.238x real size, so set the `ItemDisplay` transformation scale to 4.2. Its sand-level animation (`animation.sand_timer`) is not converted; fake it by swapping `sot/hourglass` for a second display or by scaling a coloured block display inside.

## HUD glyphs (font `mcc15:hud`)
| Font | Code point | Size (px) | Ascent | Use for |
|---|---|---|---|---|
| `mcc15:hud` | U+EA32 | 16x16 | 12 | Sands of Time game tile |
| `mcc15:hud` | U+EA33 | 16x16 | 12 | hourglass HUD icon |

## Textures (copied 1:1)
| Texture folder (`assets/mcc15/textures/...`) | Files |
|---|---|
| `block/sot/` | a, b, c, d, e, f, flower, g, h, i, j, k, l, m, n, o, p, q, r, s, sot_portal, t |
| `entity/sot/` | armor_podium, coin_stack, key_podium, sand_blocks, sand_timer, treasure_chest |
| `gui/` | sand_timer |
| `gui/game/` | sands_of_time |
| `particle/sot/` | sandtimer_up |

## Java snippets (copy-paste)

```java
import com.mcm.api.McmFx;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

/** Personal sound: pack sound if the client has the pack, vanilla otherwise. */
static void sfx(Player p, String packKey, Sound fallback, float vol, float pitch) {
    // McmFx.packSound ALREADY prefixes "minecraft:", so pass the key WITHOUT a namespace colon:
    //   mcc.* keys (Grid Runners / Sands of Time / shared)   -> "mcc.gr.room_beast"
    //   Meltdown keys                                         -> "mcc15.md.freeze"   (mirror of mcc15:md.freeze)
    if (!McmFx.packSound(p, packKey, vol, pitch)) p.playSound(p.getLocation(), fallback, vol, pitch);
}

/** Positional sound (everyone near hears it from the right place): use the mono *_3d keys. */
static void sfxAt(Location loc, String namespacedKey, Sound fallback, float vol, float pitch, double radius) {
    for (Player q : loc.getWorld().getPlayers()) {
        if (q.getLocation().distanceSquared(loc) > radius * radius) continue;
        if (McmFx.hasPack(q)) q.playSound(loc, namespacedKey, org.bukkit.SoundCategory.PLAYERS, vol, pitch); // e.g. "mcc15:md.freeze_hit_3d"
        else q.playSound(loc, fallback, vol, pitch);
    }
}

// usage
sfx(p, "mcc15.md.freeze", Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
sfxAt(target.getLocation(), "mcc15:md.freeze_hit_3d", Sound.BLOCK_GLASS_BREAK, 1f, 1.3f, 48);

// custom item (custom_model_data) - pack-less clients just see the base item
ItemStack bow = new ItemStack(Material.BOW);
bow.editMeta(m -> { m.setCustomModelData(15101); m.displayName(Component.text("Frost Bow", NamedTextColor.AQUA)); m.setUnbreakable(true); });

// font glyph (only for players with the pack: McmFx.hasPack(p)); plain-text fallback otherwise
Component heat = Component.text("Heat: ", NamedTextColor.GOLD)
        .append(Component.text(String.valueOf((char) (0xEA00 + Math.round(heat01 * 20))), NamedTextColor.WHITE).font(Key.key("mcc15", "hud")))
        .append(Component.text(" (" + Math.round(heat01 * 100) + "%)", NamedTextColor.WHITE));
p.sendActionBar(heat);
```

Wiring checklist: (1) track pack state with `PlayerResourcePackStatusEvent` -> `McmFx.packLoaded` (the core already does); (2) every sound call needs a vanilla fallback; (3) glyph text only for `McmFx.hasPack(p)` players; (4) models/CMDs are harmless without the pack (players just see the base item).
