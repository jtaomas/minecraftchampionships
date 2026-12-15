# HUD changes × client versions (2026-12-15)

Owner: "make sure every single hud change is compatible with every version 1.21.1+ ... i dont see so many of the hud
changes i told you to make" (owner plays on 26.3 through ViaVersion / ViaBackwards on the Paper 1.21.1 server).

## Why 26.3 saw nothing

Two separate causes:

1. The screen-anchored pieces (team row, kill counter, team logo, Sky Battle status, Meltdown minimap) are boss-bar
   glyphs that a **core text vertex shader** moves to the screen corners. The pack had that shader only for pack
   format 34 (1.21 / 1.21.1), in the `mcm_hud_1211` overlay.
2. `McmTopHud.shaderClient()` accepted only protocol 767 (1.21 / 1.21.1). Every other version got **nothing**: no
   overlay, no status bar, and no fallback.

Shader systems per version (read from the client jars):

| Version | Shader system | Text shader |
|---|---|---|
| 1.21.1 | GLSL 150, `.json` programs | `rendertype_text` |
| 1.21.11 | GLSL 330, uniform blocks, no json | `rendertype_text` |
| 26.3 | "renderpearl", shaderc → SPIR-V | `core/text` + `IS_GUI` define |

Each version therefore needs its own shader file.

## Feature × version, before → after

Version groups:

| Name | Versions | Protocol | Pack format |
|---|---|---|---|
| A | 1.21 / 1.21.1 | 767 | 34 |
| B | 1.21.11 | 774 | 75 |
| C | 26.3 | 777 | 97.1 |
| D | 1.21.2 – 1.21.10, 26.1, 26.2, 26.4+ | — | no jar on disk, no shader overlay |

| HUD piece | A | B | C | D |
|---|---|---|---|---|
| Team row, top left (crossed = out) | ✓ → ✓ | nothing → ✓ shader | nothing → ✓ shader | nothing → in the top boss bar, left of the timer |
| Kill counter, top right (+ skull/deaths in Meltdown) | ✓ → ✓ | nothing → ✓ shader | nothing → ✓ shader | nothing → in the top boss bar, right of the timer |
| Own team logo between hearts and hunger | ✓ → ✓ | nothing → ✓ shader | nothing → ✓ shader | nothing → own team icon first in the top boss bar |
| Sky Battle gold / diamond counters above the hunger bar | top edge wrong → ✓ (row fix) | nothing → ✓ shader | nothing → ✓ shader | nothing → plain "icon N icon M" right of the timer |
| Meltdown minimap (top right) | ✓ → ✓ | nothing → shader ready, plugin still off ¹ | nothing → shader ready, plugin still off ¹ | nothing → nothing ¹ |
| Tab list fills the screen at every GUI scale | ✓ → ✓ | vanilla scale → vanilla scale ² | vanilla scale → vanilla scale ² | vanilla scale ² |
| Tab list content (MCC blocks, icons, mcc:tabname font) | ✓ | ✓ | ✓ | ✓ (fonts only) |
| Hearts / hunger / armour / hotbar sprites (89 gui sprite overrides) | ✓ | ✓ | ✓ | ✓ expected ³ |
| Empty armour-slot outline icons | missing → ✓ ⁴ | ✓ | ✓ | ✓ expected |
| Boss bar timer plate, sidebar, nametags, chat icons, titles | ✓ | ✓ | ✓ | ✓ (fonts / text only) |
| Team row with teammates' skin faces, VS, other teams (2026-12-16, every game) | ✓ shader | ✓ shader | ✓ shader | in the top boss bar (same faces, inline) |
| MCC event banner (icon box + red two-line text, 2026-12-16) | ✓ | ✓ | ✓ | ✓ (no shader needed) |

**Team row skin faces and event banners (2026-12-16).** Details in `BANNER_AUDIT.md`.

- Faces are 64 one-pixel glyphs of `mcc:pos` (one text run per colour, colours rounded to multiples of 17 so they never
  hit a shader marker colour). On A, B and C the face glyphs sit 8192 px up; the shader spots y > 6000, moves them back
  and anchors them top left. On D the same faces are drawn inline in the top boss bar (normal-ascent copies).
- The 1.21.9+ `object` text component (player sprite) is not used: Paper 1.21.1 cannot send it, and ViaVersion does
  not create it when it translates up. The pixel glyphs look the same on every version.
- Banners are font `mcm:banner`, drawn into the core's top boss-bar name with net advance 0, so they follow that bar's
  row and need no shader. Without the pack, the banner is a red bold subtitle.

**¹ Meltdown minimap.** The pack shader now handles the minimap glyphs on A, B and C (the transform test checks this).
But `Md15Minimap.supported()` (game-plugins/Meltdown/src/.../mcc15/Md15Minimap.java:161) still returns true only for
protocol 767, and that folder was off-limits for this pass.

- One-line follow-up: `return v < 0 || v == 767 || v == 774 || v == 777;`, then rebuild Meltdown.
- Group D has no fallback for the minimap. The map is a picture; nothing like it fits in a boss-bar line.

**² Tab list scaling (A only).** On 1.21.6+ the GUI has no z layers: every GUI vertex is at z 0. The 1.21.1 shader
found the tab list by its z 2800, and that marker no longer exists. The tab background fill (0x80000000) is shared
with chat, advancements, maps and the command-block screen, so it cannot mark the tab list either.

- B, C and D show the tab list at vanilla scale.
- The layout was made at the owner's GUI scale 3 (1080p), so on those versions it is complete and readable, just not
  stretched at other GUI scales.

**³ Sprites (D).** All 89 sprite paths exist in the 1.21.11 and 26.3 jars with the same sizes. The D versions sit
between those two, but there is no jar to confirm it.

**⁴ Armour icons (A).** 1.21.1 has no `gui/sprites/container/slot/*`. It uses `textures/item/empty_armor_slot_*.png`, so
the `mcm_hud_1211` overlay now carries copies of the pack's outlined icons there.

Bug found by the transform test and fixed: the HEAD 1.21.1 shader looked for each glyph's boss-bar row from 6 px above
the text line. The 16 px Sky Battle status glyph's top edge is 9 px above it, so the shader assigned that edge to the
row above, which put it in the wrong place. Modes 3 and 4 now search from 10 px above.

## How it is built

`resourcepack/src/overlay_hud.py` has one shared GLSL function, `mcm_hud`, used by three wrappers:

| Overlay dir | Format | File |
|---|---|---|
| `mcm_hud_1211` | 34 | `rendertype_text.vsh` (+ the tab list shaders) |
| `mcm_hud_12111` | 75 | `rendertype_text.vsh` |
| `mcm_hud_263` | 97 | `text.vsh` |

- The 26.3 wrapper is the vanilla file. The HUD code runs only under `#ifdef IS_GUI`, so world, see-through and OIT
  text stay vanilla.
- Overlay entries use exact single formats only: `[34]`, `[75]`, `[97]`.
  - Entries ≥ 65 also carry `min_format` / `max_format`, with `formats` equal to them (the 1.21.9+ rule).
  - A shader that fails to compile on 1.21.2+ can drop the whole pack, so no untested version gets one.
- The minimap's corner test now uses the vertex's y instead of `gl_VertexIndex % 4`. 26.3 draws with a base vertex
  that is not a multiple of 4, so the index test was unreliable there.

Plugin side:

- `McmTopHud.SHADER_PROTOCOLS = {767, 774, 777}`.
- Every other version gets `McmTopHud.inline(...)`. `McmHud.bossBar` places it in the top boss bar: left part before
  the timer, right part after it, both padded to the same width so the timer stays centred.
- No extra boss-bar row, so `BorderBanner` row counts are unchanged.
- The status line comes from the new `McmGameContext.setHotbarStatus(p, c, plain)` (Sky Battle sends a plain line).
- The server log says once per player which mode they get.

## Verification

`python resourcepack/src/hud_versions_check.py` (or `--fresh` for what the script would write) uses no client.

1. **pack.mcmeta.** Applies each jar's own overlay rules. A loads only `mcm_hud_1211`, B only `mcm_hud_12111`, C only
   `mcm_hud_263`.
2. **Compile.**
   - A and B: compiled and linked with this PC's OpenGL driver (NVIDIA) against the jar's vanilla fragment shader. The
     1.21.1 json declares every uniform used.
   - C: compiled with LWJGL shaderc 3.4.3, the same library and options as 26.3's `GlslCompiler` (Vulkan 1.2,
     auto-bind, no optimisation, `#include` from the jar). This covers all 9 define sets of the core/text pipelines,
     with vanilla as a control and a deliberately broken copy as a negative control. The IS_GUI variant is also linked
     on GL.
3. **Transform.** Runs on the GPU through transform feedback.
   - Input: every glyph kind on boss-bar rows 0–2 (team icons, plate, sword, digit, logo, status, hidden copy,
     shadows, minimap panel/cell/arrow, plain text, white text).
   - Screens: 1920×1080@3, 1366×768@2, 2560×1440@4, 1365×767@2 (fractional GUI size), 1280×720@1.
   - Every vertex lands where McmTopHud's layout says, on A, B and C.
   - Every vertex matches the HEAD 1.21.1 shader, except the fixed status glyphs.
   - World (perspective) text with marker colours is unchanged. The 1.21.1 tab vertices are scaled exactly as before.

Result: **ALL PASSED** (60 checks), on the live pack after `overlay_hud.py --write`.

Not verified in a real client:

- the actual look in-game on 1.21.11 / 26.3;
- that 26.3's boss-bar names really go through the `gui_text` pipeline (read from bytecode only);
- the inline fallback layout on a D client;
- ViaBackwards' handling of the font-glyph boss-bar names (plain text components, so expected fine).

## Versions without a jar on disk

1.21.2, 1.21.3, 1.21.4, 1.21.5, 1.21.6, 1.21.7, 1.21.8, 1.21.9, 1.21.10, 26.1, 26.2 (and 26.4-pre-2, whose folder has
only the json).

To give one of them the shader HUD:

1. Put its client jar in `~/.minecraft/versions`.
2. Add `(dir, pack_format, {file: wrapper})` to `OVERLAYS` (1.21.2–1.21.10 differ in GLSL / uniform layout).
3. Add the version to `hud_versions_check.py` and run it.
4. Add the protocol to `McmTopHud.SHADER_PROTOCOLS`.

Until then those versions get the boss-bar fallback.
