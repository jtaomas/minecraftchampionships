// Loop Lake rev 2 private-server test: map loads, race starts, checkpoints + alternates, respawn in branch, MISSED CHECKPOINT,
// no-reverse, every mover hits with the right mode, lamps vs wheel, boat-boat collision.  Port 25573.
'use strict';
const L = require('./ll2_lib');
const V = require('vec3');
const { sleep, cmd } = L;
const out = []; const res = [];
const log = (...a) => { const s = a.join(' '); console.log(s); out.push(s); };
const check = (name, ok, ev) => { res.push([name, ok]); log((ok ? 'PASS ' : 'FAIL ') + name + (ev ? '  | ' + ev : '')); };
const only = (process.argv[2] || 'all').split(',');
const want = k => only.includes('all') || only.includes(k);

const M = L.loadMap();
const OY = 64, OZ = 0;
let OX = 0;
const rot = (yaw, x, z) => { const a = yaw * Math.PI / 180, c = Math.cos(a), s = Math.sin(a); return [x * c + z * s, -x * s + z * c]; };

function tpBoat(name, lx, ly, lz, yaw) {
  cmd(`execute as ${name} at ${name} run tp @e[type=boat,limit=1,sort=nearest] ${(OX + lx).toFixed(2)} ${(OY + ly).toFixed(2)} ${(OZ + lz).toFixed(2)} ${yaw === undefined ? '~' : yaw} ~`);
}
const gateYaw = d => -Math.atan2(d[0], d[1]) * 180 / Math.PI;

(async () => {
  const off0 = L.logSize();
  cmd('mcm fast on');
  const A = await L.mk('BotA'); const B = await L.mk('BotB');
  await sleep(2500);
  cmd('race map ' + (process.env.MAPID || 'looplake')); await sleep(500);
  cmd('mcm play race');
  for (let i = 0; i < 30; i++) { await sleep(1200); cmd('mcm skipwait'); if (A.titles.some(t => /LAP 1/.test(t))) break; }
  await sleep(2500);
  OX = Math.round(A.entity.position.x / 600) * 600;
  const startLog = L.logFrom(0);
  check('T1 map loaded without problems', /Race imported map looplake/.test(startLog) && !/Race map looplake: /.test(startLog.replace(/Race map looplake \(/, '')), 'slot origin x=' + OX);
  check('T1 race started, bots seated in boats at the start strip', !!A.vehicle && !!B.vehicle && A.entity.position.x - OX > 115 && A.entity.position.x - OX < 162, `A ${A.entity.position.x - OX},${A.entity.position.z} B ${B.entity.position.x - OX},${B.entity.position.z}`);

  const cps = M.checkpoints;                        // [{order,name,gates:[{gate,spawn,branch}]}]
  const gate = (order, branchSuffix) => { const c = cps.find(c => c.order === order); return c.gates.find(g => !g.branch || g.branch.endsWith(branchSuffix)) || c.gates[0]; };
  const pass = async (who, g, wait = 450) => { const lat = who === 'BotB' ? 3.0 : 0; tpBoat(who, g.gate.at[0] - g.gate.dir[1] * lat, 1.0, g.gate.at[1] + g.gate.dir[0] * lat, gateYaw(g.gate.dir)); await sleep(wait); };
  const mark = () => L.logSize();
  const near = (p, sp, tol = 2.2) => Math.hypot(p.x - OX - (sp[0] + 0.5), p.z - OZ - (sp[2] + 0.5)) < tol;

  if (want('cp')) {
    // ---- T2: lap 1 over the hard lines, order by order; A takes hard, B takes easy at every fork
    let off = mark(); let okA = true, okB = true; const seen = [];
    for (const c of cps) {
      await pass('BotA', gate(c.order, 'hard'));
      await pass('BotB', gate(c.order, 'easy'));
    }
    await sleep(600);
    const t = L.logFrom(off);
    for (const c of cps) {
      const ra = new RegExp(`Race checkpoint: BotA order ${c.order} lap 1 gate .*?${c.gates.some(g => g.branch) ? 'branch F\\d hard' : ''} tick`);
      const rb = new RegExp(`Race checkpoint: BotB order ${c.order} lap 1 gate .*?${c.gates.some(g => g.branch) ? 'branch F\\d easy' : ''} tick`);
      okA = okA && ra.test(t); okB = okB && rb.test(t);
      if (!ra.test(t)) seen.push('A' + c.order); if (!rb.test(t)) seen.push('B' + c.order);
    }
    check('T2 all ' + cps.length + ' orders registered in order, A on the hard gates', okA, seen.join(','));
    check('T2 all ' + cps.length + ' orders registered in order, B on the easy gates', okB, seen.join(','));
    // lap line
    off = mark();
    const ll = M.course ? null : null;
    const lapLine = JSON.parse(fs_get('lap-line'));
    tpBoat('BotA', lapLine.at[0] + 3, 1.0, lapLine.at[1], 90); await sleep(150);
    tpBoat('BotA', lapLine.at[0], 1.0, lapLine.at[1], 90); await sleep(700);
    check('T2 lap line after the last checkpoint counts lap 2 (A)', !!L.logFrom(off).match(/Race lap: BotA starts lap 2/), A.titles.slice(-2).join('|'));
  }

  if (want('finish')) {
    // ---- T9 a complete race: 2 laps of ordered checkpoints for both bots (A hard / B easy in lap 1, swapped in lap 2), then the lap line finishes
    const lapLine = JSON.parse(fs_get('lap-line'));
    const lap = async (a, b) => {
      for (const c of cps) { await pass('BotA', gate(c.order, a), 600); await pass('BotB', gate(c.order, b), 600); }
      tpBoat('BotA', lapLine.at[0] + 3, 1.0, lapLine.at[1], 90); tpBoat('BotB', lapLine.at[0] + 3, 1.0, lapLine.at[1] + 3, 90); await sleep(1200);
      tpBoat('BotA', lapLine.at[0], 1.0, lapLine.at[1], 90); tpBoat('BotB', lapLine.at[0], 1.0, lapLine.at[1] + 3, 90); await sleep(1800);
    };
    const off = mark();
    await lap('hard', 'easy');
    await L.waitLog(/Race lap: BotB starts lap 2/, 5000, off);
    check('T9 both bots start lap 2', /Race lap: BotA starts lap 2/.test(L.logFrom(off)) && /Race lap: BotB starts lap 2/.test(L.logFrom(off)));
    await lap('easy', 'hard');
    await sleep(2500);
    const t = L.logFrom(off);
    const fin = A.chatLog.concat(B.chatLog).filter(c => /finish|place|Round 1|results/i.test(c)).slice(-6);
    check('T9 lap line after lap 2 finishes the race for both (chat shows places)', A.chatLog.some(c => /1st|2nd|finished/i.test(c)) && B.chatLog.some(c => /1st|2nd|finished/i.test(c)), fin.join(' | '));
    log('line taken stats / end of round:', t.split(String.fromCharCode(10)).filter(l => /fork lines taken|Race round|ended|results/i.test(l)).join(' | ').slice(0, 400));
  }

  if (want('respawn')) {
    // restart both racers' orders: A is on lap 2 (cp 0). B is at order 16 of lap 1 -> cross the lap line for B too
    const lapLine = JSON.parse(fs_get('lap-line'));
    tpBoat('BotB', lapLine.at[0] + 3, 1.0, lapLine.at[1] + 3, 90); await sleep(150);
    tpBoat('BotB', lapLine.at[0], 1.0, lapLine.at[1] + 3, 90); await sleep(700);
    // orders 1..4 shared, then order 5 = F2 start: A easy, B hard
    for (const c of cps.filter(c => c.order <= 4)) { await pass('BotA', gate(c.order, 'easy'), 350); await pass('BotB', gate(c.order, 'hard'), 350); }
    const c5 = cps.find(c => c.order === 5);
    const gh = c5.gates.find(g => g.branch.endsWith('hard')), ge = c5.gates.find(g => g.branch.endsWith('easy'));
    await pass('BotA', ge); await pass('BotB', gh);
    let off = mark();
    tpBoat('BotA', 0, -30, 330, 0); tpBoat('BotB', 0, -30, 330, 0); await sleep(1800);
    const pa = A.entity.position, pb = B.entity.position;
    check('T3 respawn inside the easy branch (A passed the F2 easy gate)', near(pa, ge.spawn), `pos ${(pa.x - OX).toFixed(1)},${pa.y.toFixed(1)},${pa.z.toFixed(1)} want ${ge.spawn}`);
    check('T3 respawn inside the hard branch (B passed the F2 hard gate)', near(pb, gh.spawn), `pos ${(pb.x - OX).toFixed(1)},${pb.y.toFixed(1)},${pb.z.toFixed(1)} want ${gh.spawn}`);
    check('T3 respawned racers sit in a fresh boat', !!A.vehicle && !!B.vehicle);
    const t = L.logFrom(off);
    check('T3 server logged the branch respawns', /Race respawn: BotA -> checkpoint 5 F2 start \(F2 easy\)/.test(t) && /Race respawn: BotB -> checkpoint 5 F2 start \(F2 hard\)/.test(t));
    // ---- T4 skipping: A at order 5 jumps to the gate of order 8
    off = mark();
    await pass('BotA', gate(8, 'easy'), 900);
    const t4 = L.logFrom(off);
    check('T4 skipping a checkpoint = MISSED CHECKPOINT and back to the last checkpoint', /Race respawn: BotA -> checkpoint 5 .*MISSED CHECKPOINT 6/.test(t4) && near(A.entity.position, ge.spawn), t4.split('\n').filter(l => /respawn/.test(l)).slice(-1)[0]);
    // ---- T4b a gate crossed the wrong way round is not counted
    off = mark();
    const g6 = gate(6, 'hard');
    tpBoat('BotB', g6.gate.at[0] + g6.gate.dir[0] * 3, 1.0, g6.gate.at[1] + g6.gate.dir[1] * 3, 0); await sleep(900);
    tpBoat('BotB', g6.gate.at[0] - g6.gate.dir[0] * 3, 1.0, g6.gate.at[1] - g6.gate.dir[1] * 3, 0); await sleep(900);      // straight through the slab, against its direction
    check('T4b crossing the next gate against its direction does not count', !/Race checkpoint: BotB order 6/.test(L.logFrom(off)));
    off = mark();
    tpBoat('BotB', g6.gate.at[0] - g6.gate.dir[0] * 3, 1.0, g6.gate.at[1] - g6.gate.dir[1] * 3, 0); await sleep(900);
    tpBoat('BotB', g6.gate.at[0] + g6.gate.dir[0] * 3, 1.0, g6.gate.at[1] + g6.gate.dir[1] * 3, 0); await sleep(900);      // and the right way round counts
    check('T4b control: crossing it the right way round counts', /Race checkpoint: BotB order 6/.test(L.logFrom(off)));
  }

  if (want('markers')) {
    // ---- T10 glowing markers: at order 4 the player sees BOTH alternates of order 5 (hard + easy gate); after passing one they see order 6's instead
    for (const c of cps.filter(c => c.order <= 4)) { await pass('BotA', gate(c.order, 'hard'), 350); }
    const g5h = gate(5, 'hard'), g5e = gate(5, 'easy');
    tpBoat('BotA', (g5h.gate.at[0] + g5e.gate.at[0]) / 2, 1.0, (g5h.gate.at[1] + g5e.gate.at[1]) / 2 + 12, 0); await sleep(2500);
    const disp = () => Object.values(A.entities).filter(e => /block_display/.test(e.name || '') && ((e.metadata && (e.metadata[0] & 0x40)) !== 0)).length;
    const peak = async ms => { let m = 0; const t0 = Date.now(); while (Date.now() - t0 < ms) { m = Math.max(m, disp()); await sleep(200); } return m; };
    const before = await peak(6000);
    await pass('BotA', g5h, 300);
    tpBoat('BotA', (g5h.gate.at[0] + g5e.gate.at[0]) / 2, 1.0, (g5h.gate.at[1] + g5e.gate.at[1]) / 2 + 12, 0); await sleep(500);
    const after = await peak(6000);
    log('glowing marker displays visible (peak over 6 s): before passing order 5 =', before, ', after =', after);
    check('T10 both alternates of the next order glow (2 gates x 3 displays); after passing one the passed order is dark and the next order shows (not 12)', before >= 6 && after > 0 && after <= 6, `before ${before} after ${after}`);
  }

  if (want('norev')) {
    // ---- T5 no-reverse gate at the F1 rejoin: put B at order 3 (any), then drive backwards through the gate
    let off = mark();
    const nr = M['no-reverse'][0];
    tpBoat('BotB', nr.at[0] + nr.dir[0] * 4, 1.0, nr.at[1] + nr.dir[1] * 4, 0); await sleep(900);
    tpBoat('BotB', nr.at[0], 1.0, nr.at[1], 0); await sleep(800);
    check('T5 driving backwards through a rejoin gate = WRONG WAY respawn', /Race respawn: BotB .*WRONG WAY/.test(L.logFrom(off)));
    off = mark();
    tpBoat('BotB', nr.at[0] - nr.dir[0] * 4, 1.0, nr.at[1] - nr.dir[1] * 4, 0); await sleep(900);
    tpBoat('BotB', nr.at[0], 1.0, nr.at[1], 0); await sleep(800);
    check('T5 the forward direction is fine', !/WRONG WAY/.test(L.logFrom(off)));
  }

  if (want('traps')) {
    // ---- T6 every mover: park B inside its hazard at the right pose, wait for the hit
    const modes = { slider: null };
    const rows = [];
    for (const m of M.movers) {
      let local;
      const nm = m.name;
      if (m.motion === 'slider') {
        const k = /log$/.test(nm) ? 0.5 : 1.0;
        const b = m.boxes[0]; const cx = (b[0] + b[3]) / 2 + m.slide[0] * k, cz = (b[2] + b[5]) / 2 + m.slide[2] * k;
        local = [cx, cz];
        // timbers hit at the lat offset of their box; crushers / shutters at the slab centre (slab is a bank-side hazard): nudge towards the lane
      } else { local = /boom/.test(nm) ? [3.0, 0] : [0, 3.2]; }
      const [dx, dz] = rot(m.yaw || 0, local[0], local[1]);
      const wx = m.pivot[0] + dx, wz = m.pivot[2] + dz;
      const want = m.hit.toUpperCase();
      let got = null, tickAt = null; const off = mark(); const t0 = Date.now();
      for (let tries = 0; tries < 14 && !got; tries++) {
        tpBoat('BotB', wx, 1.0, wz, 0);
        const r = await L.waitLog(new RegExp('Race hit: BotB (\\w+) by ' + nm.replace(/[.*+?^${}()|[\]\\]/g, '\\$&') + ' tick (\\d+)'), 1000, off);
        if (r) { got = r[1]; tickAt = r[2]; }
      }
      rows.push([nm, want, got, tickAt]);
      check(`T6 ${nm}: hit mode ${want}`, got === want, `got ${got} after ${((Date.now() - t0) / 1000).toFixed(1)} s (tick ${tickAt})`);
      await sleep(250);
    }
  }

  if (want('wheel')) {
    // ---- T7 lamps vs wheel: one wheel (F2 590): lamp state timeline from the server log, hits of a boat parked on the aim line
    const wm = M.movers.find(m => /F2 590 paddle wheel/.test(m.name));
    const lamp = M.lamps.find(l => l.name === 'F2 590 paddle wheel lamp L');
    const off = mark();
    const aim = rot(wm.yaw, 0, 4.8);
    for (let i = 0; i < 6; i++) {
      const before = (L.logFrom(off).match(/Race hit: BotB SHOVE by F2 590 paddle wheel/g) || []).length;
      for (let w = 0; w < 40; w++) {
        tpBoat('BotB', wm.pivot[0] + aim[0], 1.0, wm.pivot[2] + aim[1], 0);
        await sleep(300);
        if ((L.logFrom(off).match(/Race hit: BotB SHOVE by F2 590 paddle wheel/g) || []).length > before) break;
      }
      await sleep(300);
    }
    const t = L.logFrom(off0);
    const hitTicks = [...t.matchAll(/Race hit: BotB SHOVE by F2 590 paddle wheel tick (\d+)/g)].map(m => +m[1]);
    const lampEv = [...t.matchAll(/Race lamp: F2 590 paddle wheel lamp L (\w+) tick (\d+)/g)].map(m => [m[1], +m[2]]);
    log('wheel hit ticks', hitTicks.join(','), '| lamp events', lampEv.map(e => e.join('@')).join(' '));
    // model: bar angle = 360 * ((t + phase) mod 160) / 160 ; hit when the bar is across the lane (angle within 11 deg of 90 / 270)
    const ang = tk => 360 * (((tk + wm.phase) % 160) + 160) % 160 / 160;
    const angle = tk => (360 * (((tk + wm.phase) % 160 + 160) % 160) / 160);
    const near90 = tk => { const a = angle(tk) % 180; return Math.abs(a - 90) <= 16; };
    check('T7 wheel hits fall in the predicted closed windows (bar across the lane +-16 deg)', hitTicks.length >= 3 && hitTicks.every(k => near90(k) || near90(k - 1) || near90(k - 2)), hitTicks.map(k => angle(k).toFixed(0)).join(','));
    // lamp state at tick (from the event list)
    const lampAt = tk => { let s = lampEv.length ? lampEv[0][0] : '?'; for (const [c, k] of lampEv) if (k <= tk) s = c; return s; };
    check('T7 lamp showed red (closed ahead) when each boat was hit, 21 ticks later', hitTicks.length >= 3 && hitTicks.every(k => lampAt(k - 21) === 'red'), hitTicks.map(k => lampAt(k - 21)).join(','));
    // durations
    const dur = {}; for (let i = 0; i + 1 < lampEv.length; i++) { const key = lampEv[i][0]; dur[key] = dur[key] || []; dur[key].push(lampEv[i + 1][1] - lampEv[i][1]); }
    log('lamp state durations (ticks)', JSON.stringify(dur));
    const avg = a => a ? a.reduce((x, y) => x + y, 0) / a.length : 0;
    check('T7 lamp cycle green 26 / amber 10 / red 44 ticks (period 80)', Math.abs(avg(dur.green) - 26) <= 2 && Math.abs(avg(dur.amber) - 10) <= 1.5 && Math.abs(avg((dur.red || []).slice(1)) - 44) <= 2, `green ${avg(dur.green)} amber ${avg(dur.amber)} red ${avg((dur.red || []).slice(1))}`);
    // lamp blocks as the bot sees them
    tpBoat('BotA', wm.pivot[0] - lamp.dir[0] * 27, 1.0, wm.pivot[2] - lamp.dir[1] * 27, 0); await sleep(1800);      // on the lane, near the lamp posts (a boat off the ice is put back by the lane guard)
    const seen = []; const t1 = Date.now(); let last = null;
    while (Date.now() - t1 < 9000) {
      const cell = (r) => { const b = A.blockAt(new V(OX + r[0], OY + r[1], OZ + r[2])); return b ? b.name : '?'; };
      const st = cell(lamp.red) === 'red_concrete' ? 'red' : cell(lamp.amber) === 'yellow_concrete' ? 'amber' : cell(lamp.green) === 'lime_concrete' ? 'green' : 'none';
      if (st !== last) { seen.push([st, Date.now() - t1]); last = st; }
      await sleep(40);
    }
    log('lamp blocks seen by the client', seen.map(e => e.join('@')).join(' '));
    const names = new Set(seen.map(e => e[0]));
    check('T7 client sees the lamp blocks switch red / amber / green', names.has('red') && names.has('amber') && names.has('green'));
    // glow of the tips: count glowing item displays near the wheel while the telegraph runs
    let glowSeen = 0; const t2 = Date.now();
    while (Date.now() - t2 < 6000) {
      for (const e of Object.values(A.entities)) { if (/display/.test(e.name || '') && e.metadata && ((e.metadata[0] || 0) & 0x40) && Math.hypot(e.position.x - (OX + wm.pivot[0]), e.position.z - (OZ + wm.pivot[2])) < 3) glowSeen++; }
      await sleep(100);
    }
    log('glowing display samples near the wheel (6 s):', glowSeen);
  }

  if (want('collide')) {
    // ---- T8 boats do not collide. Part 1: two boats created overlapping (what the push logic reacts to). Part 2 (the one that matters):
    // boat B is fired at a parked boat A along the ice; with hard collision B stops at A, without it B goes straight through.
    const spot = [96.5, 395.5];
    const pos = who => { const bt = who.vehicle; return bt ? bt.position : who.entity.position; };
    tpBoat('BotA', spot[0], 1.0, spot[1], 90); await sleep(800);
    tpBoat('BotB', spot[0] + 0.25, 1.0, spot[1] + 0.1, 90); await sleep(3000);
    const d1 = Math.hypot(pos(A).x - pos(B).x, pos(A).z - pos(B).z);
    log('overlap test distance after 3 s = ' + d1.toFixed(2));
    // part 2: A parked at x=60.5, B drives west from x=80.5 by sending vehicle_move packets like a client would (0.9 b/tick)
    tpBoat('BotA', process.env.NOA ? 20.5 : 60.5, 1.0, process.env.NOA ? 380.5 : 395.5, 90); await sleep(1200);
    tpBoat('BotB', 80.5, 1.0, 395.5, 90); await sleep(1200);
    const bid = B.vehicle.id;
    const seenX = () => { const e = A.entities[bid]; return e ? e.position.x - OX : null; };
    let x = 80.5; const y = OY + 1.0; const z = 395.5;
    for (let i = 0; i < 45; i++) {
      x -= 0.9;
      B._client.write('vehicle_move', { x: OX + x, y, z: OZ + z, yaw: 90, pitch: 0, onGround: true });
      await sleep(50);
    }
    await sleep(800);
    const xa = pos(A).x - OX, xb = seenX();
    log(`moving-boat test: A parked at x=${xa.toFixed(2)}; B drove from x=80.5 towards x=${x.toFixed(1)}; server position of B's boat (seen by A) x=${xb === null ? 'unknown' : xb.toFixed(2)}`);
    check('T8 a moving boat passes through a parked one (no collision): B ends WEST of A', xb !== null && xb < xa - 1.0, `B ${xb} vs A ${xa.toFixed(2)}`);
  }

  const errs = L.logFrom(off0).split('\n').filter(l => /ERROR|Exception|WARN.*Race/.test(l) && !/No key layers/.test(l)).slice(0, 14);
  log('server errors / warnings during the test:', errs.length ? '\n' + errs.join('\n') : 'none');
  const fails = res.filter(r => !r[1]).length;
  log(`RESULT ${res.length - fails}/${res.length} passed`);
  L.fs.writeFileSync(L.path.join(__dirname, 'll2_tests.out'), out.join('\n'));
  cmd('mcm stop'); await sleep(2000);
  A.quit(); B.quit(); await sleep(500); process.exit(0);
})();

function fs_get(key) { return L.fs.readFileSync(L.MAPDIR + '/map.yml', 'utf8').split('\n').find(l => l.startsWith('  ' + key + ': ')).split(': ').slice(1).join(': '); }
