#!/usr/bin/env python3
"""Writes FAKE demo results (3 MCCs, 40 players, 10 teams of 4, 8 games) for looking at the page.
usage: make_demo.py <out_dir>   -> <out_dir>/mcc2.json mcc3.json mcc4.json (all flagged "demo": true)
Then: build_page.py <out_dir> <out_dir>/index.html
"""
import json, random, sys, uuid
from pathlib import Path

TEAMS = ["Red", "Orange", "Yellow", "Lime", "Green", "Cyan", "Aqua", "Blue", "Purple", "Pink"]
GAMES = [("battlebox", "Battle Box", "Greenhouse"), ("tgttos", "To Get To The Other Side", "Ticket Gates"),
         ("hitw", "Hole in the Wall", "Classic"), ("parkourwarrior", "Parkour Warrior", "Survivor"),
         ("rocketspleef", "Rocket Spleef", "Nanotube"), ("skyblockle", "SkyBlockle", "Default"),
         ("acerace", "Ace Race", "Clouds 2"), ("bingo", "Bingo", "Overworld")]
MULT = [1.0, 1.5, 1.5, 2.0, 2.0, 2.5, 2.5, 3.0]
NAMES = ("Alex Bram Cato Dune Echo Finn Gale Hugo Ivo Juno Kira Leo Mara Nico Odin Pia Quin Rex Sage Tess Uma Vik Wren Xan Yara Zed "
         "Ash Bea Cleo Dax Eli Fay Gus Hana Ian Jett Kai Lux Max Nia").split()


def make(number, seed):
    rnd = random.Random(seed)
    names = NAMES[:]
    rnd.shuffle(names)
    roster = []
    for i, t in enumerate(TEAMS):
        for k in range(4):
            roster.append({"uuid": str(uuid.UUID(int=rnd.getrandbits(128), version=4)), "name": names[i * 4 + k] + str(number), "team": t})
    strength = {t: rnd.uniform(0.8, 1.25) for t in TEAMS}
    games, pay_tot = [], {p["uuid"]: [] for p in roster}
    for gi, (gid, gname, gmap) in enumerate(GAMES):
        pc = {}
        for p in roster:
            c = int(max(0, rnd.gauss(60, 25)) * strength[p["team"]] * MULT[gi])
            pc[p["uuid"]] = c
            pay_tot[p["uuid"]].append(c)
        tc = {t: sum(pc[p["uuid"]] for p in roster if p["team"] == t) for t in TEAMS}
        games.append({"index": gi + 1, "id": gid, "name": gname, "map": gmap, "round": 1, "multiplier": MULT[gi],
                      "start": None, "end": None, "teamCoins": tc, "playerCoins": pc})
    players = [dict(p, total=sum(pay_tot[p["uuid"]]), perGame=pay_tot[p["uuid"]]) for p in roster]
    players.sort(key=lambda p: -p["total"])
    teams = []
    for t in TEAMS:
        mem = [p for p in players if p["team"] == t]
        teams.append({"name": t, "total": sum(p["total"] for p in mem), "coinSum": sum(p["total"] for p in mem),
                      "players": [p["name"] for p in mem], "perGame": [g["teamCoins"][t] for g in games]})
    teams.sort(key=lambda t: -t["total"])
    import datetime
    d0 = datetime.date(2026, 12, 7) + datetime.timedelta(days=14 * (number - 2))
    return {"v": 1, "demo": True, "complete": True, "number": number, "title": "MCC%d" % number, "mcc": True,
            "startTime": d0.isoformat() + "T18:00:00Z", "endTime": d0.isoformat() + "T20:10:00Z",
            "playerCount": 40, "teamCount": 10, "coinsMatchCore": True, "mismatches": [],
            "winner": {"team": teams[0]["name"], "by": "coins", "coins": teams[0]["total"], "tie": False, "topCoinTeam": teams[0]["name"]},
            "teams": teams, "players": players, "games": games, "payments": []}


if __name__ == "__main__":
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for n in (2, 3, 4):
        (out / ("mcc%d.json" % n)).write_text(json.dumps(make(n, n * 7919), indent=1), encoding="utf-8")
    print("demo written to", out)
