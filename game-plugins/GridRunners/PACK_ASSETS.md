# Grid Runners: pack assets (imported from the MCC x Minecraft 15th Anniversary Bedrock pack)

Imported 2026-12-01 into the LIVE pack `plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip` (now 17.2 MB; the server computes the SHA-1 at startup).
Sources are versioned under `resourcepack/pack/assets/mcc15/...` (new files) and `resourcepack/pack_merge_mcc15/` (the merged copies of shared files: `sounds.json`, `models/item/bow|paper.json`, `items/bow|paper.json`). Build script: `resourcepack/src/import_mcc15.py` (+ `import_mcc15_merge.py`). Pack format 34 (1.21.1): items use `custom_model_data` overrides in `models/item/<base>.json`; the 1.21.4-style `items/<base>.json` is kept in sync.
Namespaces: new art lives in `mcc15`; sound events keep the conventions the game code already uses (`mcc.*` in the minecraft namespace for Grid Runners / Sands of Time, `mcc15:md.*` for Meltdown). **Never** show a glyph to a player without the pack (see `resourcepack/README.md`, `McmFx.hasPack`).

Everything below was converted from files that exist in the Bedrock pack unless the row says ORIGINAL. Sounds are Vorbis `.ogg` already (no conversion needed; a few mono copies were made for positional playback). Textures are the original PNGs. Bedrock `.geo.json` models were converted to Java item models (static pose; see Models).

## Sounds: new in this import
| Java sound key | Plays | Pack file(s) | Use for |
|---|---|---|---|
| `mcc.gr.room_beast` | one-shot | `mcc/gr/room_beast` | banner sting when the Beasts room is entered/started (1.7 s) |
| `mcc.gr.room_cake` | one-shot | `mcc/gr/room_cake` | sting for the Cake room |
| `mcc.gr.room_copy` | one-shot | `mcc/gr/room_copy` | sting for the Copy/Painting room |
| `mcc.music.grid_runners_full` | stream | `mcc/music/grid_runners_full` | full Grid Runners game music (139 s). The live mcc.music.grid_runners is a 30 s clip. |

## Sounds that were ALREADY in the live pack for Grid Runners (unchanged)
| Existing key (already in the live pack) | File |
|---|---|
| `mcc.checkpoint` | `mcc/checkpoint/checkpoint_pass` |
| `mcc.finish` | `mcc/checkpoint/finish` |
| `mcc.gate_open` | `mcc/checkpoint/gate_open` |
| `mcc.room_complete` | `mcc/checkpoint/room_complete` |
| `mcc.countdown` | `mcc/countdown/count_3_2_1` |
| `mcc.go` | `mcc/countdown/go` |
| `mcc.pad.launch` | `mcc/gameplay/blastoff` |
| `mcc.gr.cake_candle` | `mcc/gameplay/cake_candle` |
| `mcc.gr.cake_cherries` | `mcc/gameplay/cake_cherries` |
| `mcc.gr.cake_complete` | `mcc/gameplay/cake_complete` |
| `mcc.gr.cake_disappear` | `mcc/gameplay/cake_disappear` |
| `mcc.gr.cake_eat` | `mcc/gameplay/cake_eat` |
| `mcc.gr.cake_icing` | `mcc/gameplay/cake_icing` |
| `mcc.gr.cake_sponge` | `mcc/gameplay/cake_sponge` |
| `mcc.gr.food_correct` | `mcc/gameplay/food_correct` |
| `mcc.gr.glyph_complete` | `mcc/gameplay/glyph_complete` |
| `mcc.gr.glyph_solve` | `mcc/gameplay/glyph_solve` |
| `mcc.gr.paintbrush` | `mcc/gameplay/paintbrush`, `mcc/gameplay/paintbrush_2`, `mcc/gameplay/paintbrush_3` |
| `mcc.gr.paintpot` | `mcc/gameplay/paintpot` |
| `mcc.music.grid_runners` | `mcc/music/grid_runners` |
| `mcc.music.grid_runners_intro` | `mcc/music/grid_runners_intro` |
| `mcc.pad.pipe` | `mcc/pad_ring/pipe_suck` |
| `mcc.pad.teleport` | `mcc/pad_ring/pipe_teleport` |
| `mcc.ui.coins_big` | `mcc/ui/coins_big` |
| `mcc.ui.coins_small` | `mcc/ui/coins_small` |
| `mcc.ui.score` | `mcc/ui/score_acquired` |
| `mcc.victory.grid_runners` | `mcc/victory/gr_win` |
| `mcc.gr.room_beast` | `mcc/gr/room_beast` |
| `mcc.gr.room_cake` | `mcc/gr/room_cake` |
| `mcc.gr.room_copy` | `mcc/gr/room_copy` |
| `mcc.music.grid_runners_full` | `mcc/music/grid_runners_full` |

Bedrock source mapping (all identical to the existing files): `gr/blastoff`=`mcc.pad.launch`, `gr/finish`=`mcc.finish`, `gr/gate_open_short`=`mcc.gate_open`, `gr/room_complete`=`mcc.room_complete`, `gr/pipe_suck_start`/`pipe_teleport`=`mcc.pad.pipe`/`mcc.pad.teleport`, `gr/music/music_gr_intro`=`mcc.music.grid_runners_intro`, `gr/music/music_gr_win`=`mcc.victory.grid_runners`, `general/321`=`mcc.countdown`, `general/go`=`mcc.go`, `general/bigcoins`/`smallcoins`=`mcc.ui.coins_big`/`coins_small`.

## Sound events the Bedrock `sound_definitions.json` defines but whose .ogg is NOT in the pack
| Bedrock event | Missing file(s) | Use instead |
|---|---|---|
| `blockpush` | blockpush | `Sound.BLOCK_STONE_SLIDE` style (`BLOCK_PISTON_EXTEND`) |
| `blockpush_solve` | blockpush_solve | `mcc.gr.glyph_solve` |
| `golf_knockback` | golf_knockback1, golf_knockback2, golf_knockback3 | `Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK` |
| `home_stretch` | home_stretch | `mcc.ar.speed3` or `mcc.go` |
| `gr_key_pickup` | key_pickup | `mcc.sot.key_gold` |
| `key_unlock` | key_unlock | `mcc.sot.key_vault` |
| `playersrequired` | playersrequired | `mcc.queue.join` |
| `playersrequired_complete` | playersrequired_complete | `mcc.queue.success` |
| `room_clean` | room_clean | `mcc.gr.room_copy` |
| `room_complete_enemy` | room_complete_enemy | `mcc.teammate_down` / `Sound.BLOCK_NOTE_BLOCK_BASS` |
| `room_cook` | room_cook | `mcc.gr.room_cake` |
| `room_crossing` | room_crossing | `mcc.gr.room_beast` |
| `room_golf` | room_golf | `mcc.gr.room_copy` |
| `room_key` | room_key | `mcc.gr.room_copy` |
| `room_lamps` | room_lamps | `mcc.gr.room_copy` |
| `room_target` | room_target | `mcc.gr.room_beast` (same sting family) |
| `room_title` | room_title | `mcc.room_complete` |
| `target_hit` | target_hit1, target_hit2, target_hit3 | `mcc.ui.score` / `Sound.ENTITY_ARROW_HIT_PLAYER` |
| `teammate_finishline` | teammate_finishline | `mcc.finish` |

(Not imported on purpose: hub NPC voice lines `creator_grid.*`, `jagnes.help_grid_runners_portal*`.)

## Items (custom_model_data)
| Item model | custom_model_data | Base item | What it is |
|---|---|---|---|
| `mcc15:item/gr/bow` | 15201 | `bow` | target-room bow (same art in Sands of Time pack); draw states included |
| `mcc15:item/gr/brush_empty` | 15210 | `brush` | empty paintbrush |
| `mcc15:item/gr/brush_black` | 15211 | `brush` | black paintbrush |
| `mcc15:item/gr/brush_blue` | 15212 | `brush` | blue paintbrush |
| `mcc15:item/gr/brush_brown` | 15213 | `brush` | brown paintbrush |
| `mcc15:item/gr/brush_green` | 15214 | `brush` | green paintbrush |
| `mcc15:item/gr/brush_purple` | 15215 | `brush` | purple paintbrush |
| `mcc15:item/gr/brush_red` | 15216 | `brush` | red paintbrush |
| `mcc15:item/gr/brush_white` | 15217 | `brush` | white paintbrush |
| `mcc15:item/gr/brush_yellow` | 15218 | `brush` | yellow paintbrush |
| `mcc15:item/gr/egg` | 15220 | `egg` | cake-room egg |
| `mcc15:item/gr/milk_bucket` | 15221 | `milk_bucket` | cake-room milk bucket |

Paint colours (CMD order): empty 15210, then black 15211, blue 15212, brown 15213, green 15214, purple 15215, red 15216, white 15217, yellow 15218. `brush` is the vanilla Brush item.

3D models (ItemDisplay with a `paper` stack):

| Model (3D, for an `ItemDisplay`) | custom_model_data on `paper` | Scale to apply | Notes |
|---|---|---|---|
| `mcc15:item/gr/giant_cake` | 15400 | 2.375 (model was shrunk to fit Java's 48-unit limit) | giant cake - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game); multi-axis rotation reduced to one axis; rotation -15 approximated as 22.5; rotation -180 approximated as 45; rotation -52.00445 approximated as 45; rotation -90 approximated as 45; rotation 180 approximated as -45; rotation 19.60613 approximated as -22.5; rotation 20 approximated as 22.5; rotation 37.06227 approximated as -45; rotation 52.00445 approximated as -45; rotation 90 approximated as -45; rotation [-0.88045, -9.96156, 5.07673] dropped (<11 deg); rotation [0, -5, 0] dropped (<11 deg); rotation [2.5, 0, 0] dropped (<11 deg) |
| `mcc15:item/gr/lost_pearl` | 15401 | 1.0 | lost pearl |
| `mcc15:item/gr/cake_slice` | 15402 | 1.0 | cake slice - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game); multi-axis rotation reduced to one axis; rotation -180 approximated as 45; rotation 20 approximated as -22.5 |
| `mcc15:item/gr/paint_pot_black` | 15403 | 1.0 | black paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_black` | 15404 | 1.0 | black paint blob (projectile) |
| `mcc15:item/gr/paint_pot_blue` | 15405 | 1.0 | blue paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_blue` | 15406 | 1.0 | blue paint blob (projectile) |
| `mcc15:item/gr/paint_pot_brown` | 15407 | 1.0 | brown paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_brown` | 15408 | 1.0 | brown paint blob (projectile) |
| `mcc15:item/gr/paint_pot_green` | 15409 | 1.0 | green paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_green` | 15410 | 1.0 | green paint blob (projectile) |
| `mcc15:item/gr/paint_pot_purple` | 15411 | 1.0 | purple paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_purple` | 15412 | 1.0 | purple paint blob (projectile) |
| `mcc15:item/gr/paint_pot_red` | 15413 | 1.0 | red paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_red` | 15414 | 1.0 | red paint blob (projectile) |
| `mcc15:item/gr/paint_pot_white` | 15415 | 1.0 | white paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_white` | 15416 | 1.0 | white paint blob (projectile) |
| `mcc15:item/gr/paint_pot_yellow` | 15417 | 1.0 | yellow paint pot - approximations: rotation -47.5 approximated as 45 |
| `mcc15:item/gr/paint_blob_yellow` | 15418 | 1.0 | yellow paint blob (projectile) |

## HUD glyphs (font `mcc15:hud`)
| Font | Code point | Size (px) | Ascent | Use for |
|---|---|---|---|---|
| `mcc15:hud` | U+EA31 | 16x16 | 12 | Grid Runners game tile |

The Bedrock pack has no Grid Runners-specific HUD (the room timers/titles are chat/title text). Painting-room colour blocks, canvas and glass textures are included as textures only (Java cannot add blocks): use them on `BlockDisplay`/`ItemDisplay`-based decor or as references for the map.

## Textures (copied 1:1)
| Texture folder (`assets/mcc15/textures/...`) | Files |
|---|---|
| `block/gr/` | cake_slice, canvas_white, gr_glass2 |
| `block/gr/painting/` | black, blue, brown, green, purple, red, white, yellow |
| `entity/gr/` | arrows, giant_cake, lost_pearl |
| `entity/gr/paint/` | proj_black, proj_blue, proj_brown, proj_green, proj_purple, proj_red, proj_white, proj_yellow |
| `entity/gr/paint_pot/` | black, blue, brown, green, purple, red, white, yellow |
| `entity/gr/paintbrush/` | black, blue, brown, empty, green, purple, red, white, yellow |
| `gui/game/` | grid_runners |
| `item/gr/` | bow_pulling_0, bow_pulling_1, bow_pulling_2, bow_standby, egg, milk_bucket |
| `item/gr/brush/` | black, blue, brown, empty, green, purple, red, white, yellow |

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
