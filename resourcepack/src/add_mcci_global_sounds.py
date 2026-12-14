"""Add MCC's global game sounds (from the MCC Island Java pack in the research archive) to the served pack.

owner 2026-12-15: use the real MCC sounds everywhere. The served pack (plugins/MinecraftMondayCore/pack/BlockShowdown_Pack.zip)
already holds the event sounds (countdown, go, death, victory, crowd, coins, checkpoints, finish); this adds what it lacked:
round/game end music, team eliminated, early elimination, timers, objectives, score and overtime sounds.

Idempotent: rerunning replaces the same entries. PackServer re-hashes the zip on startup, so no sha1 to copy.
Run: python resourcepack/src/add_mcci_global_sounds.py
"""
import json
import os
import shutil
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
ZIP = os.path.join(ROOT, 'plugins', 'MinecraftMondayCore', 'pack', 'BlockShowdown_Pack.zip')
SRC = os.path.join(ROOT, 'game-plugins', 'research', 'mcc_archive', 'resource_pack', 'event', 'downloads',
                   'mcc_java_pack_1_18', 'assets', 'mcc', 'sounds')

# our event name (played as minecraft:<name>) -> MCC Island file (without .ogg), stream for music
SOUNDS = {
    'mcc.music.round_end': ('games.global.music.roundendmusic', True),
    'mcc.music.game_end': ('games.global.music.gameendmusic', True),
    'mcc.music.game_intro': ('games.global.music.gameintro', True),
    'mcc.music.overtime_intro': ('games.global.music.overtime_intro_music', True),
    'mcc.music.overtime_loop': ('games.global.music.overtime_loop_music', True),
    'mcc.team_eliminated': ('games.global.objective.team_eliminated', False),
    'mcc.early_elimination': ('games.global.early_elimination', False),
    'mcc.timer.round_end': ('games.global.timer.round_end', False),
    'mcc.timer.grace_period': ('games.global.timer.grace_period', False),
    'mcc.timer.warn': ('games.global.timer.warn', False),
    'mcc.timer.tick': ('games.global.timer.tick.normal', False),
    'mcc.timer.tick_high': ('games.global.timer.tick.high', False),
    'mcc.objective.completed': ('games.global.objective.objective_completed', False),
    'mcc.objective.enemy_completed': ('games.global.objective.enemy_completed', False),
    'mcc.objective.enemy_lockout': ('games.global.objective.enemy_lockout', False),
    'mcc.objective.point_unlock': ('games.global.objective.point_unlock', False),
    'mcc.objective.map_alert': ('games.global.objective.map.alert', False),
    'mcc.objective.map_update': ('games.global.objective.map.update', False),
    'mcc.difficulty_increase': ('games.global.difficulty_increase', False),
    'mcc.speed_increase': ('games.global.speed_increase', False),
    'mcc.round_establisher': ('games.global.roundestablisher', False),
    'mcc.score.acquired': ('games.global.score.acquired', False),
    'mcc.score.big_acquired': ('games.global.score.big_acquired', False),
    'mcc.score.big_coins': ('games.global.score.big_coins', False),
    'mcc.score.small_coins': ('games.global.score.small_coins', False),
    'mcc.ui.coin_receive': ('ui.coin_receive', False),
    'mcc.ui.pickup_coins': ('ui.pickup_coins', False),
}


def main():
    tmp = ZIP + '.tmp'
    with zipfile.ZipFile(ZIP) as zin:
        sj = json.loads(zin.read('assets/minecraft/sounds.json'))
        new_files = {}
        for ev, (src, stream) in SOUNDS.items():
            rel = 'mcci/' + src.replace('.', '_')
            with open(os.path.join(SRC, src + '.ogg'), 'rb') as f:
                new_files[f'assets/mcc/sounds/{rel}.ogg'] = f.read()
            entry = {'name': f'mcc:{rel}'}
            if stream:
                entry['stream'] = True
            sj[ev] = {'sounds': [entry]}
        with zipfile.ZipFile(tmp, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
            for item in zin.infolist():
                if item.filename == 'assets/minecraft/sounds.json' or item.filename in new_files:
                    continue
                zout.writestr(item, zin.read(item.filename))
            zout.writestr('assets/minecraft/sounds.json', json.dumps(sj, indent=1))
            for name, data in sorted(new_files.items()):
                zout.writestr(name, data)
    shutil.move(tmp, ZIP)
    print(f'added {len(SOUNDS)} sounds; {os.path.getsize(ZIP)} bytes')


if __name__ == '__main__':
    main()
