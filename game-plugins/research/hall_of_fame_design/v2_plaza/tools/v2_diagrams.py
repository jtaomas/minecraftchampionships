"""2D diagrams for v2: whole-hub before/after, freed-space options, state switch. Run: python v2_diagrams.py [hub|free|switch]"""
import os, sys, math
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "tools")))
from engine import font, DYE_RGB, DYES

OUT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
BG = (22, 26, 38)
SEA = (62, 112, 176)

PATHS = [((-40, 80), (-58, 74), (-70, 60), (-74, 57)), ((-110, 56), (-122, 40), (-118, 20), (-128, 4), (-134, -6)),
         ((40, 80), (56, 76), (70, 62), (84, 46), (92, 38)), ((28, 109), (44, 122), (66, 128), (88, 124), (108, 120)),
         ((0, 121), (0, 132), (2, 148), (14, 158), (32, 156)), ((-28, 109), (-44, 118), (-58, 112), (-70, 104)),
         ((-52, -6), (-66, -40), (-62, -84), (-40, -112), (0, -122), (40, -112), (62, -84), (66, -40), (52, -6))]
PEAKS = [(-112, -112, 62), (18, -168, 64), (128, -98, 56), (-150, -40, 40), (74, -150, 44)]


def hub_panel(S, after, opt="1"):
    x0, x1, z0, z1 = -200, 200, -175, 205
    W, H = int((x1 - x0) * S), int((z1 - z0) * S)
    img = Image.new("RGB", (W, H), SEA)
    d = ImageDraw.Draw(img, "RGBA")
    X = lambda x: (x - x0) * S
    Z = lambda z: (z - z0) * S

    def circ(cx, cz, r, fill, outline=None, w=1):
        d.ellipse([X(cx - r), Z(cz - r), X(cx + r), Z(cz + r)], fill=fill, outline=outline, width=w)

    def rect(a, b, c, e, fill, outline=None, w=1):
        d.rectangle([X(a), Z(b), X(c), Z(e)], fill=fill, outline=outline, width=w)

    for k, col, rad in ((0, (230, 215, 160), 0), (1, (120, 165, 90), 12)):
        pts = []
        for i in range(0, 360, 3):
            a = math.radians(i)
            r = 172 + 10 * max(0, math.sin(a)) - rad + 8 * math.sin(a * 3 + 1) + 5 * math.sin(a * 5)
            pts.append((X(r * math.cos(a)), Z(r * math.sin(a))))
        d.polygon(pts, fill=col)
    for px, pz, r in PEAKS:
        circ(px, pz, r * 0.8, (130, 125, 115, 200))
    d.ellipse([X(-140), Z(86), X(-60), Z(150)], fill=(70, 130, 200))
    d.line([(X(-100), Z(118)), (X(-150), Z(165))], fill=(70, 130, 200), width=int(10 * S))
    for pts in PATHS:
        d.line([(X(p[0]), Z(p[1])) for p in pts], fill=(200, 185, 140), width=max(2, int(3 * S)))
    # apron + approach + dome
    rect(-31, -30, 31, 40, (205, 200, 190))
    rect(-58, -30, -32, 40, (140, 160, 110)); rect(32, -30, 58, 40, (140, 160, 110))
    circ(0, -62, 29, (70, 70, 90), (240, 200, 70), 2)
    d.text((X(0), Z(-62)), "DECISION\nDOME", font=font(13), fill=(255, 255, 255), anchor="mm")
    circ(0, 80, 40, (205, 160, 130), (60, 120, 50), 3)
    circ(0, 80, 16.5, (60, 70, 160), (240, 200, 70), 2)
    d.text((X(0), Z(80)), "PLAZA", font=font(13), fill=(255, 255, 255), anchor="mm")
    # kept sights
    circ(116, 118, 8.5, (150, 150, 160), (60, 60, 70), 1)
    d.text((X(116), Z(133)), "lighthouse", font=font(11), fill=(20, 20, 20), anchor="mm")
    circ(-136, -14, 7.5, (210, 190, 90), (120, 90, 20), 1)
    d.text((X(-136), Z(-27)), "champions' shrine", font=font(11), fill=(20, 20, 20), anchor="mm")
    rect(-46.5, 3.5, -37.5, 12.5, (240, 200, 70), (100, 80, 0)); rect(37.5, 3.5, 46.5, 12.5, (240, 160, 40), (100, 80, 0))
    d.text((X(-42), Z(18)), "cup", font=font(10), fill=(20, 20, 20), anchor="mm"); d.text((X(42), Z(18)), "crown cube", font=font(10), fill=(20, 20, 20), anchor="mm")
    d.rectangle([X(-24), Z(139), X(24), Z(141.5)], fill=(255, 255, 255, 200))
    d.text((X(0), Z(148)), "rainbow arch", font=font(11), fill=(20, 20, 20), anchor="mm")
    d.text((X(30), Z(170)), "harbour / pier", font=font(11), fill=(20, 20, 20), anchor="mm")
    items = [("aquarium", -92, 56, 19.5, (60, 170, 180)), ("volcano", 118, 26, 34, (220, 110, 40))]
    for nm, cx, cz, r, col in items:
        if not after:
            circ(cx, cz, r, col + (230,), (255, 255, 255), 2)
            d.text((X(cx), Z(cz)), nm.upper(), font=font(13), fill=(255, 255, 255), anchor="mm")
            d.line([(X(cx - r), Z(cz - r)), (X(cx + r), Z(cz + r))], fill=(255, 40, 40), width=3)
            d.line([(X(cx - r), Z(cz + r)), (X(cx + r), Z(cz - r))], fill=(255, 40, 40), width=3)
        else:
            circ(cx, cz, r, (200, 220, 160, 255), (255, 255, 255, 200), 1)
            d.text((X(cx), Z(cz - 3)), "freed", font=font(12), fill=(40, 60, 20), anchor="mm")
            d.text((X(cx), Z(cz + 5)), f"({nm})", font=font(11), fill=(40, 60, 20), anchor="mm")
    # mascot
    if not after:
        rect(-55.5, 94.5, -44.5, 105.5, (210, 60, 60), (255, 255, 255), 2)
        d.text((X(-50), Z(110)), "BLOXY\nmascot", font=font(11), fill=(150, 20, 20), anchor="mm")
    else:
        rect(-55.5, 94.5, -44.5, 105.5, (200, 220, 160), (255, 255, 255))
        d.text((X(-50), Z(100)), "freed", font=font(10), fill=(40, 60, 20), anchor="mm")
    if after:
        # new stuff in the plaza (drawn exaggerated by an outline)
        d.arc([X(-34), Z(46), X(34), Z(114)], 140, 220, fill=(60, 255, 120), width=9)
        d.arc([X(-34), Z(46), X(34), Z(114)], -50, 50, fill=(60, 255, 120), width=9)
        d.text((X(-58), Z(80)), "PLAYER\nRANKINGS", font=font(13), fill=(0, 90, 30), anchor="mm")
        d.text((X(58), Z(80)), "TEAMS", font=font(13), fill=(0, 90, 30), anchor="mm")
        if opt == "1":
            circ(-92, 56, 22, (190, 80, 200, 170), (255, 255, 255), 2)
            d.text((X(-92), Z(56)), "MAP\nGALLERY", font=font(13), fill=(255, 255, 255), anchor="mm")
            d.line([(X(-40), Z(80)), (X(-72), Z(64))], fill=(190, 80, 200), width=5)
        else:
            circ(-92, 56, 22, (90, 190, 140, 170), (255, 255, 255), 2)
            circ(118, 26, 34, (90, 190, 140, 120), (255, 255, 255), 1)
            d.text((X(-92), Z(56)), "PARK", font=font(13), fill=(255, 255, 255), anchor="mm")
    return img


def hub_sheet():
    S = 2.1
    a = hub_panel(S, False)
    b = hub_panel(S, True, "1")
    W = a.size[0] * 2 + 30
    sheet = Image.new("RGB", (W, a.size[1] + 190), BG)
    sheet.paste(a, (0, 80)); sheet.paste(b, (a.size[0] + 30, 80))
    d = ImageDraw.Draw(sheet)
    d.text((14, 26), "WHOLE HUB - BEFORE (left) and AFTER (right)", font=font(25), fill=(255, 215, 80), anchor="lm")
    d.text((14, 58), "2.1 px per block, north up. Red crosses = removed. Green arcs = new plaza wings. Pale discs = freed ground. Purple = freed-space option 1 (map gallery); option 2 = park (see 10_freed_space_options.png).", font=font(14, False), fill=(190, 200, 220), anchor="lm")
    ly = a.size[1] + 92
    L = ["REMOVED: aquarium (-92,56) r19.5 + flatten pad r20; volcano (118,26) R34, 46 high; 'Bloxy' mascot pedestal (-50,100) 11x11, about 24 high.",
         "ADDED in the plaza: Player Rankings riser + sign on the west arc, Teams columns + sign on the east arc, Your Placement pillar. Ring, emblem, hedge, gate, booths' footprint unchanged.",
         "KEPT: dome, gate towers, cup + crown cube terraces, lighthouse, shrine, rainbow arch, harbour. Path ends at the aquarium/volcano need re-rooting (west and east paths)."]
    for t in L:
        d.text((14, ly), t, font=font(14, False), fill=(235, 238, 245))
        ly += 24
    sheet.save(os.path.join(OUT, "01_hub_before_after_site_plan.png"))


def free_sheet():
    S = 7.5
    x0, x1, z0, z1 = -145, -35, 15, 125
    W, H = int((x1 - x0) * S), int((z1 - z0) * S)
    panels = []
    for opt in (1, 2):
        img = Image.new("RGB", (W, H), (120, 165, 90))
        d = ImageDraw.Draw(img, "RGBA")
        X = lambda x: (x - x0) * S
        Z = lambda z: (z - z0) * S
        d.ellipse([X(-140), Z(86), X(-60), Z(150)], fill=(70, 130, 200))
        d.ellipse([X(-40 - 40.5), Z(80 - 40.5), X(40.5 - 40 + 40), Z(80 + 40.5)], fill=(205, 160, 130)) if False else None
        d.ellipse([X(-40.5), Z(39.5), X(40.5), Z(120.5)], fill=(205, 160, 130), outline=(60, 120, 50), width=4)
        d.line([(X(-40), Z(80)), (X(-58), Z(74)), (X(-74), Z(60))], fill=(200, 185, 140), width=int(5 * S))
        d.line([(X(-110), Z(56)), (X(-122), Z(40)), (X(-118), Z(20))], fill=(200, 185, 140), width=int(3 * S))
        # ghosts
        d.ellipse([X(-92 - 19.5), Z(56 - 19.5), X(-92 + 19.5), Z(56 + 19.5)], outline=(255, 255, 255, 160), width=2)
        d.text((X(-92), Z(30)), "aquarium (removed) r19.5", font=font(12), fill=(255, 255, 255), anchor="mm")
        d.rectangle([X(-55.5), Z(94.5), X(-44.5), Z(105.5)], outline=(255, 255, 255, 160), width=2)
        d.text((X(-50), Z(109)), "Bloxy (removed)", font=font(12), fill=(255, 255, 255), anchor="mm")
        if opt == 1:
            cx, cz = -92, 56
            d.ellipse([X(cx - 22), Z(cz - 22), X(cx + 22), Z(cz + 22)], fill=(60, 60, 80), outline=(240, 200, 70), width=4)
            d.ellipse([X(cx - 5), Z(cz - 5), X(cx + 5), Z(cz + 5)], fill=(240, 200, 70))
            d.text((X(cx), Z(cz)), "MCC", font=font(15), fill=(30, 30, 30), anchor="mm")
            n = 0
            for ring, r, cnt, size in ((0, 15.5, 10, 6), (1, 9, 6, 4.5)):
                for i in range(cnt):
                    a = math.radians(-90 + i * 360 / cnt + (18 if ring == 0 else 30))
                    px, pz = cx + r * math.cos(a), cz + r * math.sin(a)
                    n += 1
                    d.rectangle([X(px - size / 2), Z(pz - size / 2), X(px + size / 2), Z(pz + size / 2)], fill=(235, 230, 222), outline=(240, 200, 70), width=2)
                    d.rectangle([X(px - size / 2 + 1), Z(pz - size / 2 + 1), X(px + size / 2 - 1), Z(pz + size / 2 - 1)], fill=(90 + n * 7 % 120, 140, 100 + n * 11 % 100))
                    d.text((X(px), Z(pz)), str(n), font=font(13), fill=(255, 255, 255), anchor="mm")
            d.line([(X(-40), Z(80)), (X(-72), Z(64))], fill=(240, 200, 70), width=int(5 * S))
            d.text((X(-58), Z(84)), "Boulevard of Games\n(lined with lamps)", font=font(12), fill=(255, 255, 255), anchor="mm")
            d.text((X(cx), Z(cz + 30)), "GAMES ROTUNDA: 16 map miniatures (10 outer 6x6, 6 inner 4.5x4.5)\non 2-high plinths, label + preview per plinth", font=font(12), fill=(255, 255, 255), anchor="mm")
            d.rectangle([X(-52), Z(96), X(-47), Z(104)], fill=(60, 120, 50, 200))
            d.text((X(-50), Z(100)), "trees", font=font(11), fill=(255, 255, 255), anchor="mm")
        else:
            cx, cz = -92, 56
            d.ellipse([X(cx - 11), Z(cz - 8), X(cx + 11), Z(cz + 8)], fill=(70, 130, 200), outline=(220, 220, 200), width=3)
            d.text((X(cx), Z(cz)), "pond", font=font(13), fill=(255, 255, 255), anchor="mm")
            import random
            rnd = random.Random(4)
            for i in range(34):
                a = rnd.random() * 6.28; r = 13 + rnd.random() * 12
                px, pz = cx + r * math.cos(a), cz + r * math.sin(a)
                d.ellipse([X(px - 1.6), Z(pz - 1.6), X(px + 1.6), Z(pz + 1.6)], fill=(250, 170, 200) if i % 2 else (60, 130, 50))
            d.rectangle([X(-79), Z(44), X(-73), Z(50)], fill=(160, 120, 70), outline=(255, 255, 255))
            d.text((X(-76), Z(41.5)), "lookout deck", font=font(11), fill=(255, 255, 255), anchor="mm")
            for k in range(6):
                d.rectangle([X(-62 - k * 2.2), Z(70 + k * 1.2), X(-61 - k * 2.2), Z(70.8 + k * 1.2)], fill=(110, 80, 50))
            d.text((X(-60), Z(66)), "benches", font=font(11), fill=(255, 255, 255), anchor="mm")
            d.rectangle([X(-56), Z(95), X(-44), Z(106)], fill=(180, 220, 130, 220))
            d.text((X(-50), Z(100)), "picnic lawn\n+ trees", font=font(11), fill=(30, 60, 20), anchor="mm")
            d.text((X(cx), Z(cz + 32)), "PARKLAND: zero entities, zero upkeep.\nWest path keeps its start (plaza opening) and ends at the lookout.", font=font(12), fill=(255, 255, 255), anchor="mm")
        d.text((X(-40), Z(120)), "plaza edge", font=font(12), fill=(0, 0, 0), anchor="mm")
        d.rectangle([X(-60), Z(20), X(-40), Z(21)], fill=(0, 0, 0))
        d.text((X(-50), Z(23)), "20 blocks", font=font(11), fill=(0, 0, 0), anchor="mm")
        panels.append(img)
    sheet = Image.new("RGB", (W * 2 + 30, H + 260), BG)
    sheet.paste(panels[0], (0, 120)); sheet.paste(panels[1], (W + 30, 120))
    d = ImageDraw.Draw(sheet)
    d.text((14, 28), "FREED SPACE - two options (west side of the hub, 7.5 px per block)", font=font(25), fill=(255, 215, 80), anchor="lm")
    d.text((14, 64), "OPTION 1: Games Rotunda with one miniature per game map (the owner's idea).", font=font(17), fill=(240, 160, 255), anchor="lm")
    d.text((W + 44, 64), "OPTION 2: parkland, nothing to maintain.", font=font(17), fill=(160, 240, 190), anchor="lm")
    d.text((14, 92), "Rotunda sits on the old aquarium pad (already flat at y=69); the mascot pocket goes back to lawn.", font=font(14, False), fill=(190, 200, 220), anchor="lm")
    d.text((W + 44, 92), "Pond + cherry grove on the aquarium pad, lookout on the shrine path, picnic lawn where Bloxy stood.", font=font(14, False), fill=(190, 200, 220), anchor="lm")
    ly = H + 130
    rows = ["WHAT EACH REMOVAL FREES (approximate):",
            "Aquarium: disc r20 = about 1,250 blocks of flat ground at y=69, plus about 8,600 blocks of dome airspace (glass/prismarine shell about 2k blocks removed). Centre is 95 blocks from the plaza centre (55 from the ring edge).",
            "Volcano: R34 = about 3,600 blocks of ground and about 42,000 blocks of rock, 46 high; east side of the island, centre 130 blocks from the plaza centre (about 90 beyond the ring). Leaves the east path with no destination.",
            "Bloxy mascot: 11x11 pedestal plus a figure about 24 high, about 1,500 blocks; sits about 14 blocks outside the plaza ring (SW pocket). Best used as lawn / tree pocket.",
            "Option 1 uses: aquarium pad (rotunda) + a 5-wide boulevard from the west hedge opening. Option 2 uses: aquarium pad (pond + grove), shrine path (lookout), mascot pocket (lawn). Volcano site: return to natural hills in both options."]
    for i, t in enumerate(rows):
        d.text((14, ly + i * 25), t, font=font(15 if i == 0 else 14, i == 0), fill=(255, 215, 80) if i == 0 else (235, 238, 245))
    sheet.save(os.path.join(OUT, "10_freed_space_options.png"))


def switch_sheet():
    W, H = 1700, 1120
    img = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(img, "RGBA")

    def box(x, y, w, h, t, fill=(40, 48, 70), col=(255, 255, 255), sz=15, bold=False):
        d.rounded_rectangle([x, y, x + w, y + h], radius=10, fill=fill, outline=(120, 140, 190), width=2)
        d.multiline_text((x + w / 2, y + h / 2), t, font=font(sz, bold), fill=col, anchor="mm", align="center", spacing=4)

    def arrow(p0, p1, t=None):
        d.line([p0, p1], fill=(255, 215, 80), width=4)
        a = math.atan2(p1[1] - p0[1], p1[0] - p0[0])
        for s in (-0.5, 0.5):
            d.line([p1, (p1[0] - 16 * math.cos(a + s), p1[1] - 16 * math.sin(a + s))], fill=(255, 215, 80), width=4)
        if t:
            d.text(((p0[0] + p1[0]) / 2, (p0[1] + p1[1]) / 2 - 16), t, font=font(14), fill=(255, 215, 80), anchor="mm")

    d.text((14, 26), "HOW THE RIGHT WING SWITCHES: team select -> team leaderboard -> back", font=font(26), fill=(255, 215, 80), anchor="lm")
    d.text((14, 60), "Driver: one flag, `currentGame == LOBBY && !championshipMode` = SELECT, otherwise BOARD (both already exist in MinecraftMondayPlugin / HubManager.intermission).", font=font(15, False), fill=(190, 200, 220), anchor="lm")
    box(40, 110, 360, 110, "STATE 1  SELECT\n(lobby, tournament not started)\n10 slots = booths with team colour,\n'STEP TO JOIN' label, pad particles", (40, 70, 60), sz=15)
    box(640, 110, 360, 110, "TRANSITION  (about 3 s)\ntriggered at championship start\nlabels fade, columns tween to rank\nheights, signs swap text", (70, 60, 30), sz=15)
    box(1240, 110, 420, 110, "STATE 2  BOARD\n(tournament running)\n1 column per active team, sorted by coins\ntallest left (north) -> shortest right (south)", (40, 60, 90), sz=15)
    arrow((400, 165), (640, 165), "start")
    arrow((1000, 165), (1240, 165), "done")
    d.text((1450, 250), "after the finale / reset -> back to SELECT (reverse tween)", font=font(14), fill=(255, 215, 80), anchor="mm")
    # technique options table
    d.text((14, 300), "THREE WAYS TO SWITCH (recommended: B)", font=font(21), fill=(255, 215, 80), anchor="lm")
    cols = [("A  Rebuild real blocks", "Generator-style fill/setType per column on every change.\n+ simple, collides, survives chunk reload\n- up to ~1,500 block updates per refresh, no animation,\n  colour/height jumps, needs chunk-loaded writes\nUse for: the static frame only.", (80, 50, 50)),
            ("B  Displays on a fixed frame  (RECOMMENDED)", "Generator builds a neutral frame once: 10 base plates, barrier\nsleeves 3x3x15 per slot, signs. Each slot has BlockDisplay shaft\n(+ cap) + TextDisplay label. Switching = changing the display\ntransform/colour/text. Smooth tweens, 0 block updates.", (40, 80, 60)),
            ("C  Swap entity sets", "Pre-spawn two sets (booths, columns) and hide/show per viewer.\n+ instant, per-player possible\n- double the entities (about 60), two layouts to keep aligned,\n  no morph between states", (50, 60, 90))]
    for i, (h1, t, c) in enumerate(cols):
        x = 40 + i * 560
        d.rounded_rectangle([x, 340, x + 520, 540], radius=10, fill=c + (255,), outline=(150, 170, 210), width=2)
        d.text((x + 14, 360), h1, font=font(17), fill=(255, 255, 255), anchor="lm")
        d.multiline_text((x + 14, 392), t, font=font(14, False), fill=(235, 238, 245), spacing=4)
    # mini animation strip: standings change
    d.text((14, 580), "HOW HEIGHTS UPDATE WHEN STANDINGS CHANGE (B)  -  example: Orange passes Aqua", font=font(21), fill=(255, 215, 80), anchor="lm")
    def columns(x0, y0, order, hs, lab):
        for i, (dye, h) in enumerate(zip(order, hs)):
            c = DYE_RGB[dye]
            cx = x0 + i * 62
            d.rectangle([cx, y0 - h * 14, cx + 44, y0], fill=c + (255,), outline=(255, 255, 255))
            d.rectangle([cx, y0 - h * 14, cx + 44, y0 - h * 14 + 6], fill=(246, 208, 61))
        d.text((x0 + 120, y0 + 24), lab, font=font(15), fill=(235, 238, 245), anchor="mm")
        d.line([(x0 - 10, y0), (x0 + 62 * len(order), y0)], fill=(200, 200, 200), width=3)
    base = ["light_blue", "orange", "green", "cyan", "blue"]
    columns(60, 880, base, [12, 10, 8, 7, 6], "t0: Aqua 11880 > Orange 9930")
    columns(470, 880, ["orange", "light_blue", "green", "cyan", "blue"], [12, 10, 8, 7, 6], "t1: Orange 12100 > Aqua 11880 (slot 1 and 2 swap team)")
    columns(930, 880, ["orange", "light_blue", "green", "cyan", "blue"], [12, 10, 8, 7, 6], "t2: settled; labels re-sorted")
    arrow((380, 760), (470, 760)); arrow((840, 760), (930, 760))
    steps = ["1  Dirty flag: a coin award, join/leave or admin change marks standings dirty (CoinFeedback / scoring hooks).",
             "2  Every 20 ticks (and at once at game end) compute sorted [(team, coins)], N = scoring.getActiveTeams(); compare with the last snapshot.",
             "3  Slot k = rank k (anchored left, centred for N < 10). Slot's team changed -> recolour shaft (setBlock) + crossfade label (setText).",
             "4  Height changed -> Transformation scale.y = 3 + round(12*coins/leaderCoins), interpolation 40 ticks. Swapping slots: teleportDuration glide (1.20.2+).",
             "5  Rank-1 crown display follows slot 1. Players near a column see the update; displays outside view range cost nothing (viewRange ~ 64).",
             "6  The 3x3x15 barrier sleeve is static, so walking into a column is blocked at any height (a barrier is invisible to survival players)."]
    for i, t in enumerate(steps):
        d.text((40, 960 + i * 24), t, font=font(14, False), fill=(235, 238, 245))
    img.save(os.path.join(OUT, "09_team_wing_state_switch.png"))


if __name__ == "__main__":
    w = sys.argv[1:] or ["hub", "free", "switch"]
    if "hub" in w: hub_sheet()
    if "free" in w: free_sheet()
    if "switch" in w: switch_sheet()
