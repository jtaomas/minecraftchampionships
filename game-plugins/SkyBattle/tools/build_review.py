"""Build the Sky Battle review page (review/index.html) from tools/out/review.json and previews/*.jpg."""
import html
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
d = json.load(open(os.path.join(HERE, "out", "review.json"), encoding="utf-8"))
OUT = os.path.join(ROOT, "review")
os.makedirs(OUT, exist_ok=True)
tables = {t["id"]: t for t in d["tables"]}
islands = {i["id"]: i for i in d["islands"]}
imgs = set(os.listdir(os.path.join(ROOT, "previews")))

E = html.escape


def item(s):
    """'2x wooden_sword {sharpness 1}' -> readable"""
    s = s.replace("_", " ")
    return E(s)


def fixed_list(t):
    return "".join(f"<li>{item(x)}</li>" for x in t["fixed"])


def category(c):
    rows = "".join(
        f"<tr><td>{item(e['items'])}</td><td class=num>{e['pct']}%</td></tr>" for e in c["entries"])
    picks = c["picks"]
    label = f"{E(c['name'])} <span class=muted>({picks} pick{'s' if picks != '1' else ''} per chest)</span>"
    return f"<div class=cat><div class=catname>{label}</div><table>{rows}</table></div>"


def table_block(tid, heading=None):
    t = tables[tid]
    parts = [f"<h4>{E(heading or t['title'])}</h4>"]
    if t["fixed"]:
        parts.append(f"<div class=catname>Always</div><ul class=fixed>{fixed_list(t)}</ul>")
    for c in t["categories"]:
        parts.append(category(c))
    if t["categories"]:
        samples = "".join("<li>" + ", ".join(item(x) for x in s) + "</li>" for s in t["samples"])
        parts.append(f"<details><summary>Example rolls</summary><ul class=samples>{samples}</ul></details>")
    return "<div class=pool>" + "".join(parts) + "</div>"


def pics(iid):
    views = [("front", "Front"), ("back", "Back"), ("cut", "Cut open"), ("xray", "X-ray (ores only)"), ("keep", "Keep cut open"), ("vault", "Vault (ceiling removed)"), ("vault_top", "Vault from above")]
    out = []
    for v, label in views:
        f = f"{iid}_{v}.jpg"
        if f in imgs:
            out.append(f"<figure><img src=\"img/{f}\" alt=\"{E(iid)} {label}\" loading=lazy><figcaption>{label}</figcaption></figure>")
    return "<div class=pics>" + "".join(out) + "</div>"


def stats(iid):
    i = islands[iid]
    bits = [E(i["size"])]
    if i.get("walk"):
        bits.append("walk test: " + i["walk"])
    if i["ores"]:
        bits.append("ores: " + ", ".join(f"{v} {k.replace('_', ' ')}" for k, v in i["ores"].items()))
    return "<p class=meta>" + " · ".join(bits) + "</p>"


ISLANDS = [
    ("spawn", "Spawn island", "One per team, always the same distance (220 blocks) from mid and evenly spaced. Deep grass and dirt so saplings go anywhere. Team-colour concrete on the front edge and the trader's roof (white in the preview). The green/emerald column is a stand-in for the log-trading villager.", ["spawn"]),
    ("mid", "Mid: The Archmage's Keep (sample)", "About 49 across. Round curtain wall with battlements and a wall-walk you can run along, 4 gates. 4 corner towers with purple cone roofs: a ladder goes from the ground to the wall-walk and up to a loot room at the top (1 chest each). Central keep with 3 levels: hall (2 chests), upper floor (2 chests) and a roof with battlements and a spire, joined by stairs. A grand stair in the hall goes down into the vault under the keep (4 chests, pillars, soul lanterns); two more stairwells come up into the courtyard, so the vault has 3 exits. 12 chests in total. Lore: an unnamed archmage owns the keep and has cursed it, so none of the island's own blocks can be broken. Nobody can tunnel into the vault or dig around a fight. Walk test: every chest, the wall-walk, the tower tops and the vault reachable from the gate.", []),
    ("cave_crag1", "Ore Crag 1: Headframe", "Resource island, ~25 across and ~30 tall, rock spires on the peak side. Plank deck with a timber headframe over a ladder shaft down into the timbered chamber (miner's cache chest there). A timbered tunnel runs out to a wooden balcony on the front, and a second ladder goes from that tunnel back up to the top, so there are two ways in and out. Timber ledges with framed mine entrances on two sides. Ores come in veins, about 65 coal and 44 iron ore per crag, and every vein shows on a surface (outside faces, chamber, tunnels). 3-6 diamond ores (random per cave) in the deepslate keel, each behind exactly one block of rock.", ["cave_cache"]),
    ("cave_crag2", "Ore Crag 2: Twin adits", "Same mine as variant 1 with the peak on the other side, plus a second tunnel and balcony out the right-hand side.", []),
    ("cave_crag3", "Ore Crag 3: Quarry", "No headframe: an open quarry pit on top, stepped down in three terraces with timber walls and stair steps, a crane over the pit, and the ladder shaft from the bottom terrace into the chamber.", []),
    ("cave_dripstone", "Cave: Dripstone Hollow", "Resource island. Open grotto at the front with dripstone; ore veins (about 45 coal, 33 iron), all showing on a surface, 3-6 diamond ores (random per cave) in the keel, each behind exactly one block. No chest.", []),
    ("dungeon_pit", "Dungeon: Bone Pit", "Keeping this look, as the easy early-game dungeon: 5 skeletons, one chest with poor loot. Mobs spawn when a player walks in; kill them or knock them off the edge, then the chest unlocks.", ["dungeon_bonepit"]),
    ("dungeon_crypt", "Dungeon: Crypt", "Roofed crypt with one doorway. Mobs wait inside; the reward chest at the back unlocks when they're cleared. Placeholder look until the 5 dungeon types are built. Each dungeon type has its own mobs and its own themed reward pool (all four shown here); only the Bone Pit gives a bow.", ["dungeon_jungle", "dungeon_fortress", "dungeon_ice", "dungeon_trial"]),
    ("treasure_clay", "Treasure: Clay Mesa", "Banded terracotta butte with a glazed terracotta mosaic.", ["treasure_clay"]),
    ("treasure_prismarine", "Treasure: Sunken Shrine", "Prismarine islet, small pool lit by sea lanterns, broken columns.", ["treasure_prismarine"]),
    ("treasure_nether", "Treasure: Ember Rock", "Netherrack and nether brick ruin with magma cracks and nether wart.", ["treasure_nether"]),
    ("treasure_desert", "Treasure: Dune Spire", "Loot replaced (proposal): an archaeology dig. The chest gives a brush; 4 suspicious sand blocks on the island hide one find each. Visuals not redone yet.", ["treasure_desert", "dig_site"]),
    ("treasure_snow", "Treasure: Frost Cap", "Snow and packed ice with an ice spike.", ["treasure_snow"]),
    ("treasure_mushroom", "Treasure: Mycel Knoll", "Mycelium hump under a big red mushroom.", ["treasure_mushroom"]),
    ("treasure_lush", "Treasure: Moss Hollow", "Moss, azaleas, a little pool and hanging roots.", ["treasure_lush"]),
    ("treasure_geode", "Treasure: Amethyst Geode", "Cracked-open geode; the chest sits in the amethyst bowl.", ["treasure_geode"]),
    ("sacrifice", "Sacrifice: Soul Altar", "Step into the soul campfire: you take half your current health as damage and your hunger drops to 3 bars with no saturation. Each sacrifice brings back one random dead teammate. If nobody on your team is dead, you get a reward instead (pool below). Default: each altar works once, then the fire goes out.", []),
    ("enchanting", "Rare: Scholar's Grove", "At most one per map (60% chance). Built from oak logs, the only island that is, so players can strip it for the log trader. Enchanting table with 4 bookshelves, anvil, grindstone, and 6 lapis ore in the stone core underneath.", ["enchanting"]),
    ("wizard_tower", "Magic: Wizard Tower", "Ground floor: brewing stand and the common spell chest. Ladder up through the middle floor to the top room (open balcony at the front) with the rare spell chest. Spells are the Battle Box charges and bursts, reused.", ["magic_ground", "magic_top"]),
    ("rubble_gravel", "Filler: Gravel heap", "Small stepping stone, no chest. Gravel for flint, cobble for building.", []),
    ("rubble_sand", "Filler: Sand spit", "Small stepping stone, no chest. Sand for glass.", []),
    ("rubble_dirt", "Filler: Dirt clump", "Small stepping stone, no chest. Grass and dirt for saplings.", []),
    ("rubble_snow", "Filler: Snow drift", "New. Snow-block hump with snow layers. Snow for snowballs.", []),
    ("rubble_ice", "Filler: Ice shard", "New. Packed and blue ice chunk with a leaning spike.", []),
    ("rubble_prismarine", "Filler: Prismarine chunk", "New. Broken prismarine bricks with a sea lantern and a little water.", []),
    ("rubble_oasis", "Filler: Oasis", "New. Sand ring around a small pool with sugar cane and a lily pad. Free water and cane.", []),
]

cards = []
for iid, title, desc, pools in ISLANDS:
    pool_html = "".join(table_block(p) for p in pools)
    cards.append(f"""<section class=island id="{iid}">
<div class=ihead><h3>{E(title)}</h3>{stats(iid)}</div>
<p>{E(desc)}</p>
{pics(iid)}
{('<div class=pools>' + pool_html + '</div>') if pool_html else ''}
</section>""")

# mid
mid = d["mid"]
mid_cats = "".join(category(c) for c in mid["perChest"])
deal4 = mid["deals"][0]
bag4 = ", ".join(f"{v}x {k.replace('_', ' ')}" for k, v in deal4["bag"].items())
bag8 = ", ".join(f"{v}x {k.replace('_', ' ')}" for k, v in mid["deals"][1]["bag"].items())
st = deal4["stats"]
chest_rows = "".join(
    f"<tr><td class=num>{n + 1}</td><td>{', '.join(item(x) for x in ch)}</td></tr>" for n, ch in enumerate(deal4["chests"]))
mid_html = f"""<div class=pool><h4>Mid island (12 chests)</h4>
<p>The whole island holds a fixed bag that's spread evenly over the 12 chests (no chest gets two of the same armour piece). Chainmail stands in for copper (copper gear doesn't exist on 1.21.1), stone tools/weapons for copper tools.</p>
<div class=catname>Bag with 4 teams</div><p class=bag>{E(bag4)}</p>
<div class=catname>Bag with 8 teams</div><p class=bag>{E(bag8)}</p>
<div class=catname>Plus, in every chest</div>
{mid_cats}
<p class=meta>Simulated over {st['games']} games: {st['avgDiamondsPerChest']} diamonds per chest on average ({st['avgDiamondsPerGame']} per game), never more than {st['maxDiamondsInOneChest']} in one chest, diamond boots in {st['gamesWithDiamondBootsPct']}% of games.</p>
<details><summary>Example mid island, 4 teams</summary><div class=scroll><table class=deal>{chest_rows}</table></div></details>
</div>"""

sac = d["sacrifice"]
sac_html = "<div class=pool><h4>Sacrifice reward (only when nobody on your team is dead)</h4>" + category(sac) + "</div>"
spells = "".join(f"<li><b>{E(k.replace('spell_', '').title())}</b>: {E(v)}</li>" for k, v in d["spells"].items())
trades = "".join(f"<li>{item(t)}</li>" for t in d["trades"])
rosters = "".join(f"<li><b>{E(k)}</b>: {E(', '.join(v))}</li>" for k, v in d["rosters"].items())

maps = []
for m in d["maps"]:
    n = m["notes"]
    f = f"map{m['teams']}_full_top.jpg"
    maps.append(f"""<figure class=map><img src="img/{f}" alt="{m['teams']}-team map from above" loading=lazy>
<figcaption><b>{m['teams']} teams</b> · {n['islands']} islands · {E(n['by-theme'].strip('{}').replace('=', ' '))} · closest gap {n['gap.min']} blocks, typical gap to nearest island {n['gap.nearest.avg']}</figcaption></figure>""")

page = f"""<title>Sky Battle Island Review</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@500;700&family=Inter:wght@400;600&display=swap">
<style>
/* Layout: one column of island sections, previews in a wrapping strip, pools as compact tables. */
:root {{
  --bg: #eef3f8; --panel: #ffffff; --fg: #1b2330; --muted: #5d6b7e; --line: #d5dde8; --accent: #6b3fd1; --sky: #dce8f5;
  --display: "Space Grotesk", system-ui, sans-serif; --body: Inter, system-ui, sans-serif;
}}
@media (prefers-color-scheme: dark) {{ :root:not([data-theme="light"]) {{
  --bg: #11151c; --panel: #1a2029; --fg: #e6ebf2; --muted: #98a4b5; --line: #2c3442; --accent: #b39bff; --sky: #1f2834; color-scheme: dark }} }}
:root[data-theme="dark"] {{ --bg: #11151c; --panel: #1a2029; --fg: #e6ebf2; --muted: #98a4b5; --line: #2c3442; --accent: #b39bff; --sky: #1f2834; color-scheme: dark }}
body {{ background: var(--bg); color: var(--fg); font: 15px/1.55 var(--body); }}
.wrap {{ max-width: 1180px; margin: 0 auto; padding-block: 28px 64px; padding-left: max(16px, env(safe-area-inset-left, 0px)); padding-right: max(16px, env(safe-area-inset-right, 0px)); display: flex; flex-direction: column; gap: 28px; }}
h1, h2, h3, h4 {{ font-family: var(--display); text-wrap: balance; margin: 0; }}
h1 {{ font-size: 30px; }}
h2 {{ font-size: 22px; padding-top: 8px; border-top: 2px solid var(--line); }}
h3 {{ font-size: 19px; }}
h4 {{ font-size: 15px; color: var(--accent); }}
p {{ margin: 0; max-width: 75ch; }}
nav {{ display: flex; flex-wrap: wrap; gap: 6px 14px; font-size: 13px; }}
nav a {{ color: var(--accent); text-decoration: none; }}
nav a:hover, nav a:focus-visible {{ text-decoration: underline; }}
.island {{ background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 18px; display: flex; flex-direction: column; gap: 12px; }}
.ihead {{ display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 14px; }}
.meta {{ color: var(--muted); font-size: 13px; }}
.muted {{ color: var(--muted); font-weight: 400; }}
.pics {{ display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 10px; }}
figure {{ margin: 0; display: flex; flex-direction: column; gap: 4px; }}
figure img {{ width: 100%; height: 300px; object-fit: contain; background: var(--sky); border-radius: 6px; cursor: zoom-in; }}
figcaption {{ font-size: 12px; color: var(--muted); }}
.pools, .poolgrid {{ display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 12px; }}
.pool {{ border: 1px solid var(--line); border-radius: 8px; padding: 12px; display: flex; flex-direction: column; gap: 8px; min-width: 0; }}
.catname {{ font-size: 12px; font-weight: 600; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }}
.cat {{ display: flex; flex-direction: column; gap: 2px; }}
table {{ border-collapse: collapse; width: 100%; font-size: 13.5px; }}
td {{ padding: 3px 0; border-bottom: 1px solid var(--line); vertical-align: top; }}
td.num {{ text-align: right; font-variant-numeric: tabular-nums; color: var(--muted); padding-left: 10px; white-space: nowrap; }}
.deal td.num {{ text-align: left; padding: 3px 10px 3px 0; }}
ul {{ margin: 0; padding-left: 18px; }}
ul.fixed li, ul.samples li {{ font-size: 13.5px; }}
.bag {{ font-size: 13px; }}
details summary {{ cursor: pointer; font-size: 13px; color: var(--accent); }}
.scroll {{ overflow-x: auto; }}
.maps {{ display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 14px; }}
.map img {{ height: auto; aspect-ratio: 1; }}
.note {{ background: var(--panel); border: 1px solid var(--line); border-radius: 10px; padding: 14px 18px; display: flex; flex-direction: column; gap: 6px; }}
dialog {{ border: none; padding: 0; background: transparent; max-width: 96vw; max-height: 94vh; }}
dialog::backdrop {{ background: rgba(0,0,0,.8); }}
dialog img {{ max-width: 96vw; max-height: 94vh; display: block; }}
</style>
<div class=wrap>
<header style="display:flex;flex-direction:column;gap:10px">
<h1>Sky Battle: islands and loot</h1>
<p>Every island template with 3D previews, and every item pool with its odds. Nothing here is in the server yet; tell me what to change. Click any picture to enlarge it.</p>
<p class=meta>Preview renderer quirks: flowers, skulls, chains and other small blocks are drawn as full cubes in odd colours, and water doesn't flow (each waterfall shows as a single blue source block).</p>
<nav>{''.join(f'<a href="#{i[0]}">{E(i[1])}</a>' for i in ISLANDS)}<a href="#maps">Sample maps</a><a href="#pools">Other pools</a></nav>
</header>
<div class=note><h3>Round 2</h3>
<p>Done: Ore Crag rebuilt (3 variants, ladders in and out, timber deck, headframe, ledges), all the loot changes from your notes (dungeon and Bone Pit pools, Clay cobwebs, Shrine fish, Ember Rock flint and steel / obsidian / netherrack, Dune Spire bow removed, more snowballs, mooshrooms + bowls + 1-3 golden apples, Moss Hollow spectral arrows and glow berries instead of the shield, geode minerals, unbreaking instead of feather falling, rare spells in dungeons and some treasure islands), caves more common, exactly one sacrifice island per team.</p>
<p>Next, one at a time: the mid castle (sample first), then the 5 dungeon types, then each treasure island. Islands not redone yet still show their round 1 look.</p>
<p class=meta>Fences, ladders and lanterns are drawn as full cubes in these previews, so the headframe and railings look chunkier than they will in game.</p></div>
<h2>Islands</h2>
{''.join(cards)}
<h2 id=maps>Sample maps (from above)</h2>
<p>Spawn islands sit on a fixed ring. Everything else is placed at random positions and heights, with at least 10 blocks of air between any two islands. Pity rule: every spawn gets at least 2 treasure, 1 sacrifice and 1 cave island nearer to it than to any other spawn (held on all 24 test maps). Caves: one per team from the pity rule plus 0 to teams more, so every map has between 1x and 2x the team count. Every map also gets at least max(2, teams/2) dungeons and max(2, teams/4 + 1) wizard towers, and has a 60% chance of the Scholar's Grove.</p>
<div class=maps>{''.join(maps)}</div>
<h2 id=pools>Other item pools</h2>
<div class=poolgrid>
{mid_html}
{sac_html}
<div class=pool><h4>Spells (Wizard Tower)</h4><ul>{spells}</ul></div>
<div class=pool><h4>Log trader (villager on every spawn island)</h4><ul>{trades}</ul><p class=meta>Unlimited uses. Trees grow faster during the game (random tick speed raised in the game world only), so saplings and leaf decay keep up.</p></div>
<div class=pool><h4>Dungeon mobs (by dungeon type)</h4><ul>{rosters}</ul></div>
</div>
</div>
<dialog id=zoom><img alt=""></dialog>
<script>
const dlg = document.getElementById('zoom');
document.querySelectorAll('figure img').forEach(im => im.addEventListener('click', () => {{
  dlg.querySelector('img').src = im.src; dlg.querySelector('img').alt = im.alt; dlg.showModal();
}}));
dlg.addEventListener('click', () => dlg.close());
</script>
"""
open(os.path.join(OUT, "index.html"), "w", encoding="utf-8").write(page)
print("wrote", os.path.join(OUT, "index.html"), len(page), "chars")
