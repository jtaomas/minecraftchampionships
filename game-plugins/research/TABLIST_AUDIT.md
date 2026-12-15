# TAB list audit vs MCC (2026-12-15)

Owner: "audit the hud you built against the hud from the screenshots i gave you its supposed to take up the whole
screen the line spacing is way too small" / "The whole line spacing is messed up".

## References (not in git, third-party frames stay out of tracked paths)

- MCC: `tab_menu.png` (owner's frame, MCC: Absolute Zero, Meltdown, Feinberg POV, 2000 x 836 px video frame) in the
  earlier session's scratchpad:
  `C:\Users\LeonS\AppData\Local\Temp\claude\3ce71e194a20101d\adb21d58-93cf-493d-abe5-7c5a160bc899\scratchpad\meltdown_refs\tab_menu.png`
- Ours: the owner's screenshot of our list (925 x 713 px crop), extracted from the session transcript to
  `...\scratchpad\tabaudit\ours_owner.png` (same scratchpad).
- Owner's GUI scale: his full-window screenshots are 1917 x 1078 px and a vanilla toast is 96 px tall there, so he
  plays at **GUI scale 3** (639 x 359 GUI px). Our list in his screenshot: 9-px lines = 27 px, so scale 3 again.
- MCC frame scale: hotbar slots 62.1 video px apart (vanilla 20 GUI px) and 10 hearts 248 px wide (81 GUI px) give
  3.1 video px per GUI px; the game is 1490 x 836 px in the video = 1920 x 1080 at **GUI scale 4** (480 x 270 GUI).

Numbers below are screen px on a 1080 px tall window (MCC frame x 1080/836).

## Differences

| # | | MCC (tab_menu.png) | Ours before (ours_owner.png) |
|---|---|---|---|
| 1 | GUI scale / text size | scale 4; MCC's tab font is ~0.7 x vanilla (caps ~20 screen px) | scale 3, vanilla font (caps 21 screen px): **same on-screen text size** |
| 2 | Team block pitch | **76 px** | **54 px** (2 lines x 9 GUI px x 3) |
| 3 | Team row to its member row | 26 px | 24 px (members raised 1 GUI px by `mcc:tabname`) |
| 4 | Member row to the next team | **50 px** of air | **30 px**: the next team row sits right under the names |
| 5 | Height used | panel ~91 % of the screen (10 teams), bottom rule 971 px | panel 68 % of the screen (9 teams), bottom rule 720 px |
| 6 | Ranks | positional: Orange and Purple both 275 are "2." and "3." | ties share the rank, so 9 teams on 0 all read "1." |
| 7 | Player row under the teams | none | the viewer's own entry (icons + "aFein"): the plugin unlisted everyone but the viewer |
| 8 | Gap last members -> bottom rule | 76 px | ~99 px with the own entry and a blank footer line |

Same as MCC (kept): yellow title, red rule, white "GAME COINS:" / "TOTAL COINS:" line with one blank line under it,
"n. icon Team Name" left with "coins + coin icon" right-aligned, members spread across the width in the team colour
(dimmed when out), red rule at the bottom, no "Presented by" line. Width (~284 GUI px) is within 4 % of MCC's.

Why it looked right before: the first pass (`resourcepack/src/hud_preview.py`) compared both lists in GUI px at the
ref's scale 4, where our layout matched. The owner plays at scale 3, where our vanilla-size text is as big on screen
as MCC's but the 9-px lines are 25 % shorter, so the same text is packed into 70 % of the height.

## Fix (core `McmHud.tab`, `MinecraftMondayPlugin.tabTeams` / `unlistAll`)

- Each team block is now `hud.tab-block-lines` 9-px lines (default **3**: team row, members, blank). 2 = the old
  compact layout.
- Members are drawn in the vanilla font a full line under the team (no 1-px raise).
- Ranks are positional (1..n), ties too.
- The viewer's own entry is unlisted as well (only with `hud.tab-hide-players: true`, the default), so nothing is drawn
  between the teams and the bottom rule; the footer is just the rule (the client keeps one empty 9-px row above it).
- No resource pack change (the `mcc:tabname` font is no longer used by the tab list but stays in the pack).

## Verification (layout script, vanilla 1.21.1 PlayerTabOverlay math: lines from y = 10, 9 px each, +1 / 1 empty entry row / +1 before the footer)

Script: `...\scratchpad\tabaudit\tab_layout.py` (renders `render_before_s3.png`, `render_after_s3.png`, `_s4`, and
`sheet_mcc_before_after.png` = MCC frame | before | after on a 1920 x 1080 screen). 9 teams, title on 2 lines.

| screen px (1080 tall) | MCC (scale 4) | before, scale 3 | **after, scale 3** | after, scale 4 |
|---|---|---|---|---|
| block pitch | 76 | 54 | **81** | 108 |
| team -> members | 26 | 24 | **27** | 36 |
| members -> next team | 50 | 30 | **54** | 72 |
| first team row | 180 | 165 | **165** | 220 |
| bottom rule | 971 (10 teams; ~895 for 9) | 720 | **909** | 1212 (off screen) |
| panel height | ~91 % | 68 % | **86 %** (10 teams: 93 %) | 114 % |

At scale 3 the list now spaces like MCC and fills the screen. **At GUI scale 4 on 1080p** (the vanilla "auto" for a
full 1920 x 1080 window) 9 teams no longer fit: the last ~1.5 team blocks and the bottom rule are cut off. Set
`hud.tab-block-lines: 2` in `plugins/MinecraftMondayCore/config.yml` if most players use scale 4 (read on every HUD
tick, so a config reload is enough once the new core is running). A server cannot see a client's GUI scale, so there
is no per-player automatic choice.

Not verified in game (no client run; the server was not restarted): the real client rendering, the strikethrough rule
under the new footer position, and that unlisting the viewer's own entry has no side effect (Paper's `unlistPlayer`
on self only sends an UPDATE_LISTED=false packet; the tab is still shown on a remote server with 0 listed players).
