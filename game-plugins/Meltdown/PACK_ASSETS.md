# Meltdown: pack assets (imported from the MCC x Minecraft 15th Anniversary Bedrock pack)

Imported 2026-12-01 into the LIVE pack `plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip` (now 17.2 MB; the server computes the SHA-1 at startup).
Sources are versioned under `resourcepack/pack/assets/mcc15/...` (new files) and `resourcepack/pack_merge_mcc15/` (the merged copies of shared files: `sounds.json`, `models/item/bow|paper.json`, `items/bow|paper.json`). Build script: `resourcepack/src/import_mcc15.py` (+ `import_mcc15_merge.py`). Pack format 34 (1.21.1): items use `custom_model_data` overrides in `models/item/<base>.json`; the 1.21.4-style `items/<base>.json` is kept in sync.
Namespaces: new art lives in `mcc15`; sound events keep the conventions the game code already uses (`mcc.*` in the minecraft namespace for Grid Runners / Sands of Time, `mcc15:md.*` for Meltdown). **Never** show a glyph to a player without the pack (see `resourcepack/README.md`, `McmFx.hasPack`).

**Bug to fix in `Md15Game` (line ~932):** `McmFx.packSound(p, "mcc15:" + key, ...)` ends up as `minecraft:mcc15:md....` (McmFx prepends `minecraft:`), which is not a valid sound id. Use `"mcc15." + key` (every `mcc15:md.*` event is mirrored as `mcc15.md.*` in the minecraft namespace for exactly this reason) or call `p.playSound(loc, "mcc15:md." + key, ...)` directly. Then set `pack-sounds: true`.

Everything below was converted from files that exist in the Bedrock pack unless the row says ORIGINAL. Sounds are Vorbis `.ogg` already (no conversion needed; a few mono copies were made for positional playback). Textures are the original PNGs. Bedrock `.geo.json` models were converted to Java item models (static pose; see Models).

## What the Bedrock pack does NOT contain (honest list)
The Bedrock pack is the older 15th-Anniversary PvE Meltdown (mobs in rooms). It has **no** art or sounds for: the heater, the telepickaxe, coin-crate open/pickup, the capture/core crates, thaw / heater hum, door lowering, melt/lava blobs, "FROZEN" overlay, heat bar, the facility-map art, overtime music (`music_overtime_*` are defined in `sound_definitions.json` but the .ogg files are absent), or the team-wipe lockout sound. What was done instead:
* Heater / telepickaxe item icons, the FROZEN vignette, the FROZEN word and the heat bar were drawn **from scratch** (ORIGINAL) to match reference frames `meltdown/frames/rules_000155`, `rules_000204`, `rules_000034`.
* Use vanilla fallbacks for the rest: thaw = `BLOCK_FIRE_EXTINGUISH` / `BLOCK_POWDER_SNOW_BREAK`, heater placed = `BLOCK_CAMPFIRE_CRACKLE`, crate break = `BLOCK_WOOD_BREAK` + `ENTITY_EXPERIENCE_ORB_PICKUP`, telepickaxe call = `ENTITY_ENDERMAN_TELEPORT`, door lowering = `BLOCK_PISTON_CONTRACT` / `BLOCK_IRON_DOOR_CLOSE`, melt = `BLOCK_LAVA_AMBIENT` / `BLOCK_LAVA_EXTINGUISH`, overtime = reuse `md.meltdown_alarm_loop`, team lockout = `md.meltdown_frozen`.
* Skipped on purpose: the hub NPC voice lines (`creator_melt.*`, `jagnes.help_meltdown_portal*`), the PvE mob models, and the two `*_terracotta` md block textures (terracotta entries are off limits for now).

## Sounds
| Java sound key | Plays | Pack file(s) | Use for |
|---|---|---|---|
| `mcc15:md.meltdown_entrance` (also `mcc15.md.meltdown_entrance` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_entrance` | team entrance / round-release sting (8.5 s, stereo, UI-style) |
| `mcc15:md.meltdown_alarm_start` (also `mcc15.md.meltdown_alarm_start` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_alarm_start` | alarm start when a room begins to melt (8 s) |
| `mcc15:md.meltdown_alarm_loop` (also `mcc15.md.meltdown_alarm_loop` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_alarm_loop` | looping meltdown alarm bed (7 s; replay every 7 s) |
| `mcc15:md.meltdown_frozen` (also `mcc15.md.meltdown_frozen` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_frozen` | you were frozen / team lockout sting (4.75 s) |
| `mcc15:md.freeze_bow_hit` (also `mcc15.md.freeze_bow_hit` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/freeze_bow_hit` | frost-arrow hit freezes a target (2.5 s) |
| `mcc15:md.freeze_bow_fire` (also `mcc15.md.freeze_bow_fire` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/freeze_bow_fire1`, `md/freeze_bow_fire2`, `md/freeze_bow_fire3` | frost bow shot (3 random variants, mono) |
| `mcc15:md.enemy_shatter` (also `mcc15.md.enemy_shatter` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/enemy_shatter` | frozen target shatters (2.6 s) |
| `mcc15:md.enemy_spawn` (also `mcc15.md.enemy_spawn` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/enemy_spawn` | mob spawn (PvE meltdown only) |
| `mcc15:md.room_clear` (also `mcc15.md.room_clear` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/room_clear` | room cleared / survived stinger (6.8 s) |
| `mcc15:md.music` (also `mcc15.md.music` in the minecraft namespace, for `McmFx.packSound`) | stream | `md/music_md` | Meltdown game music (300 s, streamed) |
| `mcc15:md.freeze_hit_3d` (also `mcc15.md.freeze_hit_3d` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/freeze_bow_hit_mono` | mono version of freeze_bow_hit: use with world.playSound(location) so other players hear it from the right place |
| `mcc15:md.shatter_3d` (also `mcc15.md.shatter_3d` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/enemy_shatter_mono` | mono version of enemy_shatter for positional playback |
| `mcc15:md.freeze` (also `mcc15.md.freeze` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/freeze_bow_hit` | alias of md.freeze_bow_hit |
| `mcc15:md.shatter` (also `mcc15.md.shatter` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/enemy_shatter` | alias of md.enemy_shatter |
| `mcc15:md.alarm` (also `mcc15.md.alarm` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_alarm_start` | alias of md.meltdown_alarm_start |
| `mcc15:md.frozen` (also `mcc15.md.frozen` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_frozen` | alias of md.meltdown_frozen |
| `mcc15:md.entrance` (also `mcc15.md.entrance` in the minecraft namespace, for `McmFx.packSound`) | one-shot | `md/meltdown_entrance` | alias of md.meltdown_entrance |

Suggested mapping: freeze an enemy = `md.freeze_hit_3d` (positional, mono) + `md.freeze` to the shooter; shooting the bow = `md.freeze_bow_fire`; you got frozen = `md.meltdown_frozen`; team entrance / release = `md.meltdown_entrance`; room warning = `md.meltdown_alarm_start` once, then `md.meltdown_alarm_loop` every 7 s while melting; frozen player shatters = `md.shatter_3d`; round survived = `md.room_clear`; background music = `md.music`.

## Items (custom_model_data)
| Item model | custom_model_data | Base item | What it is |
|---|---|---|---|
| `mcc15:item/md/frost_bow` | 15101 | `bow` | FROST BOW (bow icon; draw states pulling_0/1/2 included). Original Bedrock icon "ft.fake_bow". |
| `mcc15:item/md/heater` | 15102 | `campfire` | HEATER item (ORIGINAL art - the Bedrock pack has no heater; modelled on rules_000204 frames) |
| `mcc15:item/md/telepickaxe` | 15103 | `diamond_pickaxe` | TELEPICKAXE, holder version (ORIGINAL art) |
| `mcc15:item/md/telepickaxe_call` | 15104 | `stone_pickaxe` | TELEPICKAXE, "right-click to call" version (grey, ORIGINAL art) |

3D decor / frozen-player models (use an `ItemDisplay` with a `paper` stack and the CMD below):

| Model (3D, for an `ItemDisplay`) | custom_model_data on `paper` | Scale to apply | Notes |
|---|---|---|---|
| `mcc15:item/md/coin_crate` | 15300 | 1.0 | COIN CRATE (wooden crate; 10-coin crate, capture/core crate skin) - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game) |
| `mcc15:item/md/barrel` | 15301 | 1.0 | lab barrel decor |
| `mcc15:item/md/melt_spawner` | 15302 | 1.0 | melting-machine decor (spawner) - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game) |
| `mcc15:item/md/alarm_light_off` | 15303 | 1.0 | rotating alarm light (idle) - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game) |
| `mcc15:item/md/alarm_light_on` | 15304 | 1.003 (model was shrunk to fit Java's 48-unit limit) | rotating alarm light geometry (the "on" art is a 128x1152 animation strip - see textures/block/md/rotating_light_on.png) - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game); rotation -112.5 approximated as 45; rotation -135 approximated as 45; rotation -157.5 approximated as 45; rotation -67.5 approximated as 45 |
| `mcc15:item/md/exit_a` | 15305 | 1.0 | EXIT sign A (doors / girders) |
| `mcc15:item/md/exit_b` | 15306 | 1.0 | EXIT sign B |
| `mcc15:item/md/exit_small` | 15307 | 1.0 | small exit sign |
| `mcc15:item/md/office_chair` | 15308 | 1.0 | office chair decor - approximations: 90/180 deg part rotated exactly; its texture may be turned (check in game) |
| `mcc15:item/md/ice_tall` | 15309 | 1.0 | FROZEN PLAYER ICE BLOCK (1x2 tall shell, 16x27x16) - put on an ItemDisplay over the frozen player |
| `mcc15:item/md/ice_wide` | 15310 | 1.0 | wide ice block (frozen mobs) |

`md/ice_tall` is the frozen-player block (16x27x16 px, i.e. 1 x 1.69 x 1 blocks): spawn an `ItemDisplay` at the player's feet with `paper` CMD of `md/ice_tall`, no rotation needed. Models are static; Bedrock animations (ice "melt" squash, light rotation) are not converted - animate with the display transformation (scale Y 1 -> 0.4 over 10 s matches `animation.n.ft.ice.melt`).

## HUD glyphs (font `mcc15:hud`, resource `assets/mcc15/font/hud.json`)
The font also contains the usual negative/positive space chars U+F801..F809 / U+F821..F829 (same widths as `minecraft:default`) and a normal space (4 px). Code points were checked against every other font in the pack: no clash.

| Font | Code point | Size (px) | Ascent | Use for |
|---|---|---|---|---|
| `mcc15:hud` | U+EA00..EA14 | 82x9 per level | 8 | heat bar 82x9, 21 levels (0..20 = 0..100%) |
| `mcc15:hud` | U+EA20 | 111x24 | 20 | big FROZEN word (title) |
| `mcc15:hud` | U+EA21 | 9x9 | 8 | snowflake icon 9x9 (frozen marker in chat/sidebar) |
| `mcc15:hud` | U+EA22 | 9x9 | 8 | flame / heat icon 9x9 (thaw progress, heater) |
| `mcc15:hud` | U+EA30 | 16x16 | 12 | Meltdown game tile |

### Frozen screen and heat bar: how to do it
1. **Snow vignette (screen frame):** vanilla draws a full-screen overlay from `textures/misc/powder_snow_outline.png` whenever the player's freeze ticks are high. The pack now replaces that texture with an original snowflake frame (480x270, 16:9, stretched to the screen). So on freeze: `p.setFreezeTicks(p.getMaxFreezeTicks()); p.lockFreezeTicks(true)` (Paper API; re-apply every 20 ticks), and `p.lockFreezeTicks(false); p.setFreezeTicks(0)` on thaw. Cancel `EntityDamageEvent` with `DamageCause.FREEZE` for frozen players (full freeze deals damage). The overlay fades in with the freeze percentage, so set max at once. Side effect: real powder snow looks the same (irrelevant on this server). Players without the pack just see vanilla's blue vignette.
2. **FROZEN word:** `p.showTitle(Title.title(Component.text("\uEA20").font(Key.key("mcc15","hud")), Component.empty(), Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(200))))` refreshed once per second (plan 6.4 already says so). Fallback for no-pack players: `Component.text("FROZEN", NamedTextColor.AQUA, TextDecoration.BOLD)`.
3. **Heat bar:** one action-bar glyph per 5 % step: character `(char)(0xEA00 + round(heat * 20))` in font `mcc15:hud` (21 pre-rendered 82x9 bars, 10 chunks, cyan fill, dark frame). Prefix with `Heat: ` in gold and suffix ` (NN%)` as in the reference frame. No-pack fallback: ten `▮` characters coloured aqua/dark gray.
4. **Ice hotbar:** fill the 9 hotbar slots with `Material.BLUE_ICE` (named `Frozen`) while frozen; restore the kit on thaw.
5. **Melt / thaw particles:** Java has no custom particles. Use `Particle.FALLING_WATER` + `SNOWFLAKE` under a thawing player; `frozen_shatter.png` is included only as reference.

## Textures (copied 1:1)
| Texture folder (`assets/mcc15/textures/...`) | Files |
|---|---|
| `block/md/` | a, b, blue_panel_a, blue_panel_b, blue_panel_c, blue_panel_d, box, box_bottom, box_side, box_side_tape, box_top, c, d, exit_a, exit_b, exit_small, fan_vent, floor_panel_a, floor_panel_b, floor_panel_c, floor_panel_d, g, gray_panel_a, gray_panel_b, gray_panel_c, gray_panel_d, light_blue_panel_a, light_blue_panel_b, light_blue_panel_c, light_blue_panel_d, light_blue_wool, light_navy_concrete, light_navy_panel_a, light_navy_panel_b, light_navy_panel_c, light_navy_panel_d, light_navy_wool, md_barrel, md_white_border, melt_spawner, melted_bars, melted_rigging, modern_light, navy_concrete, navy_panel_a, navy_panel_b, navy_panel_c, navy_panel_d, navy_wool, office_chair, rotating_light_off, rotating_light_on, vent_a, vent_b, wood_crate |
| `entity/md/` | ice |
| `gui/game/` | meltdown |
| `item/md/` | frost_bow |
| `particle/md/` | frozen_shatter |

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

## owner 2026-12-15: Meltdown HUD / model assets (resourcepack/src/meltdown_hud.py)

| What | Base item | custom_model_data | Model | Java |
|---|---|---|---|---|
| Coin crate skin (item display over the raw gold block) | raw_gold_block | 15601 | mcmmd:item/coin_crate | Md15Crates / Md15Displays.CRATE |
| Door siren bracket / lens off / lens lit | red_stained_glass | 15610 / 15611 / 15612 | mcmmd:item/siren_* | Md15Sirens |
| Frozen-player ice block (1 x 1.875) | ice | 15620 | mcmmd:item/frozen_ice | Md15Combat.spawnIce |

Fonts: `mcmmd:chat` (E000 game icon, E001 sword, E002 ice; Md15Chat), `mcmmd:minimap` (Md15Minimap; needs the HUD shader
line `MINIMAP_GLSL` in overlay_hud.py, then `mcc15.minimap.enabled: true`). Callout: `mcc:callout/icon_freeze` redrawn,
new E007/E008 (double/triple freeze, for the core). Sounds: `mcc.meltdown.alarm`, `mcc.meltdown.room_shut`
(resourcepack/sounds_game/meltdown, `python resourcepack/src/meltdown_hud.py --sounds` then add_game_sounds.py).
Pack order: `meltdown_hud.py --write` after callout_pack/overlay_hud (it rewrites mcc:callout.json's freeze entries).
