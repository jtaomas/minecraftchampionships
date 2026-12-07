// Private-server checks for a generated TSF tunnel map (mineflayer, offline mode). Not part of the plugin.
//   NODE_PATH=<repo>/tools/bot-harness/node_modules MAPID=tsf_tunnel2 node tsf_tests.js
// Server dir = env TSFBASE (a Paper dir with McmRace + MinecraftMondayCore, the map in plugins/McmRace/imported/<MAPID>, a console forwarder
// that runs the lines appended to cmd.txt, see run-tsftest.ps1; config debug-hits: true so the engine logs checkpoints / respawns).
// Port env PORT (default 25694). Ghost flight: bot A is teleported (console `execute in minecraft:mcc_race run tp`) through every checkpoint
// gate in order, so this tests loading, start, checkpoint order, missed-gate, out-of-bounds kill and finish, not aerodynamics (see
// tsf_fly_check.py for the flight geometry). Two bots join because that is how the earlier TSF harness ran (slot origin x = slot * 600, y 64).
'use strict';
const fs = require('fs'), path = require('path'), mineflayer = require('mineflayer');
const BASE = process.env.TSFBASE || 'C:/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad/tsftest';
const PORT = +(process.env.PORT || 25694), MAPID = process.env.MAPID || 'tsf_tunnel2';
const MAPDIR = process.env.MAPDIR || path.join(BASE, 'plugins/McmRace/imported', MAPID);
const CMD = path.join(BASE, 'cmd.txt'), LOG = path.join(BASE, 'logs', 'latest.log');
const sleep = ms => new Promise(r => setTimeout(r, ms));
const cmd = c => fs.appendFileSync(CMD, c + '\n');
const logSize = () => fs.statSync(LOG).size, logFrom = o => fs.readFileSync(LOG).slice(o).toString('utf8');
const res = []; const say = (...a) => console.log(...a);
const check = (n, ok, ev) => { res.push([n, ok]); say((ok ? 'PASS ' : 'FAIL ') + n + (ev ? '  | ' + ev : '')); };
const yml = fs.readFileSync(path.join(MAPDIR, 'map.yml'), 'utf8').split('\n');
const cps = yml.filter(l => l.startsWith('  - {"order"')).map(l => JSON.parse(l.slice(4)));
const J = k => JSON.parse(yml.find(l => l.startsWith(k)).split(':').slice(1).join(':'));
const lap = J('  lap-line:'), strip = J('  strip:'), voidY = +yml.find(l => l.startsWith('void-y:')).split(':')[1];
const mk = name => new Promise(r => {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username: name, version: '1.21.1', auth: 'offline' });
  b.on('error', e => say(name, 'ERR', e.message)); b.on('kicked', k => say(name, 'KICKED', JSON.stringify(k).slice(0, 120)));
  b.on('resourcePack', () => { try { b.acceptResourcePack(); } catch (e) { } });
  b.once('spawn', () => r(b));
});
(async () => {
  const off0 = logSize();
  cmd('mcm fast on');
  const a = await mk('TsfA'); const b = await mk('TsfB'); await sleep(2500);
  cmd('race map ' + MAPID); await sleep(500); cmd('mcm play race');
  let phase = '', slot = -1;
  for (let i = 0; i < 90; i++) {
    await sleep(2000); cmd('mcm skipwait'); const o2 = logSize(); cmd('race chickens'); await sleep(800);
    const m = logFrom(o2).match(/slot (\d+)\), phase (\w+)/);
    if (m) { slot = +m[1]; phase = m[2]; }
    if (i % 5 == 0) say('t', (i * 2.8).toFixed(0), 'phase', phase);
    if (phase === 'RUNNING') break;
  }
  await sleep(4500);
  const OX = slot * 600, OY = 64, OZ = 0;
  const L0 = logFrom(0);
  check('map loaded (imported without problems)', new RegExp('Race imported map ' + MAPID + ' ').test(L0) && !new RegExp('Race: imported map in .*' + MAPID).test(L0), '');
  check('race reached RUNNING on slot ' + slot, phase === 'RUNNING' && slot >= 0, 'origin ' + [OX, OY, OZ]);
  const p = a.entity.position;
  const cx = (strip[0] + strip[3]) / 2 + 0.5, cz = (strip[2] + strip[5]) / 2 + 0.5;
  say('A at (local)', (p.x - OX).toFixed(1), (p.y - OY).toFixed(1), (p.z - OZ).toFixed(1), 'strip centre', cx, cz, 'items', a.inventory.items().map(i => i.name + 'x' + i.count).join(','));
  check('racer put on the start strip with elytra + rockets', Math.abs(p.x - OX - cx) < 15 && Math.abs(p.z - OZ - cz) < 15 && a.inventory.items().some(i => /firework/.test(i.name)), '');
  const tp = async (x, y, z, w) => { cmd(`execute in minecraft:mcc_race run tp TsfA ${(OX + x).toFixed(2)} ${(OY + y).toFixed(2)} ${(OZ + z).toFixed(2)}`); await sleep(w); };
  cmd('effect give TsfA minecraft:slow_falling 999 0 true');    // the client-driven bot falls between teleports; slow falling keeps the engine's hard-fall check from firing on test artefacts
  let off = logSize();
  // ghost line = the ridge path point of each gate (known free air) when the build json is next to the tools, else the gate box centre
  const BJ = process.env.BUILDJSON ? JSON.parse(fs.readFileSync(process.env.BUILDJSON, 'utf8')) : null;
  const ghost = (c, i) => { const g = c.gates[0].gate; if (!BJ) return [g.at[0], (g.y[0] + g.y[1]) / 2]; const w = BJ.gates_world[i]; return [w[0] - BJ.origin[0] + 0.5, w[1] - BJ.origin[1] + 0.5]; };
  for (let i = 0; i < cps.length; i++) {
    const g = cps[i].gates[0].gate, [gx, gy] = ghost(cps[i], i);
    await tp(gx, gy, g.at[1] - 2, 500); await tp(gx, gy, g.at[1] + 0.5, 900);
  }
  const t = logFrom(off);
  const order = [...t.matchAll(/Race checkpoint: TsfA order (\d+) /g)].map(m => +m[1]);
  check('all ' + cps.length + ' checkpoints registered', cps.every(c => order.includes(c.order)), 'got ' + order.length + ': ' + order.join(','));
  check('checkpoints registered in order', order.length >= cps.length && order.every((v, i) => i === 0 || v > order[i - 1]), '');
  check('no respawn / crash during the ghost flight', !/Race respawn: TsfA/.test(t), (t.match(/Race respawn: TsfA.*/) || [''])[0].slice(0, 120));
  // skipped checkpoint: B goes straight to gate 3 -> MISSED, back at the start / gate 0
  off = logSize();
  const g3 = cps[2].gates[0].gate; cmd(`execute in minecraft:mcc_race run tp TsfB ${OX + g3.at[0]} ${OY + (g3.y[0] + g3.y[1]) / 2} ${OZ + g3.at[1] - 2}`); await sleep(500);
  cmd(`execute in minecraft:mcc_race run tp TsfB ${OX + g3.at[0]} ${OY + (g3.y[0] + g3.y[1]) / 2} ${OZ + g3.at[1] + 0.5}`); await sleep(1200);
  check('skipping gates sends the racer back (missed gate)', /Race respawn: TsfB/.test(logFrom(off)), (logFrom(off).match(/Race respawn: TsfB.*/) || [''])[0].slice(0, 140));
  // void kill: A drops below void-y after the last gate, expect the last gate's pad
  off = logSize();
  const ls = cps[cps.length - 1].gates[0].spawn;
  await tp(ls[0] + 0.5, voidY - 80, ls[2] + 0.5, 2500);
  const q = a.entity.position;
  check('falling below void-y respawns at the last checkpoint pad', /Race respawn: TsfA -> checkpoint/.test(logFrom(off)) && Math.abs(q.y - OY - ls[1]) < 6,
    'A at local ' + [(q.x - OX).toFixed(1), (q.y - OY).toFixed(1), (q.z - OZ).toFixed(1)] + ' pad ' + [ls[0], ls[1], ls[2]]);
  // finish
  off = logSize();
  const ly = (lap.y[0] + lap.y[1]) / 2;
  // re-pass the last gate so the lap line counts, then the lap line
  const gl = cps[cps.length - 1].gates[0].gate;
  await tp(gl.at[0], (gl.y[0] + gl.y[1]) / 2, gl.at[1] - 2, 500); await tp(gl.at[0], (gl.y[0] + gl.y[1]) / 2, gl.at[1] + 0.5, 900);
  await tp(lap.at[0], ly, lap.at[1] - 2, 500); await tp(lap.at[0], ly, lap.at[1] + 0.5, 1800);
  const f = logFrom(off);
  check('lap line after the last checkpoint finishes the race', /crossed the line|Race lap/i.test(f), (f.match(/.*(crossed the line|Race lap).*/i) || [''])[0].slice(0, 160));
  say('--- relevant log lines');
  say(logFrom(off0).split('\n').filter(l => /Race (checkpoint|respawn|lap|finish)|MISSED|Exception|SEVERE/.test(l)).slice(-12).join('\n'));
  say(res.filter(r => !r[1]).length ? 'RESULT: FAIL' : 'RESULT: PASS');
  cmd('mcm stop'); await sleep(1500); a.quit(); b.quit(); await sleep(500); process.exit(0);
})();
