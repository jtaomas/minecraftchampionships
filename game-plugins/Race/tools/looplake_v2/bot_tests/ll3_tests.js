// Loop Lake rev 2.1 private-server tests with a CLIENT-DRIVEN boat (the bot owns its boat's position and sends vehicle_move packets like a
// real client; server velocity / entity teleports of that boat are ignored, only player position packets are obeyed, as in vanilla).
//   node ll3_tests.js movers,respawn,laneguard,arrows      (stages)
'use strict';
const L = require('./ll2_lib');
const { sleep, cmd } = L;
const out = [];
const log = (...a) => { const s = a.join(' '); console.log(s); out.push(s); };
const res = [];
const check = (name, ok, ev) => { res.push([name, ok]); log((ok ? 'PASS ' : 'FAIL ') + name + (ev ? '  | ' + ev : '')); };
const only = (process.argv[2] || 'all').split(',');
const want = k => only.includes('all') || only.includes(k);
const M = L.loadMap();
const OY = 64, OZ = 0; let OX = 0;
const rot = (v, yaw) => { const a = yaw * Math.PI / 180, c = Math.cos(a), s = Math.sin(a); return [v[0] * c + v[2] * s, v[1], -v[0] * s + v[2] * c]; };
const angDiff = (a, b) => Math.abs(((a - b) % 360 + 540) % 360 - 180);
const yawOf = d => -Math.atan2(d[0], d[1]) * 180 / Math.PI;

class Driver {
  constructor(bot) {
    this.b = bot; this.pos = null; this.yaw = 0; this.target = null; this.forced = []; this.posPackets = [];
    bot._client.on('position', p => { this.posPackets.push({ t: Date.now(), x: p.x, y: p.y, z: p.z, yaw: p.yaw }); this.pos = { x: p.x, y: p.y, z: p.z }; this.yaw = p.yaw; this.forced.push(Date.now()); });
    this.timer = setInterval(() => this.tick(), 50);
  }
  adopt() { const v = this.b.vehicle; if (v) { this.pos = { x: v.position.x, y: v.position.y, z: v.position.z }; this.yaw = v.yaw * 180 / Math.PI - 180; } this.target = null; this.paused = false; }
  tick() {
    if (this.paused || !this.b.vehicle || !this.pos) return;
    if (this.target) {
      const dx = this.target.x - this.pos.x, dz = this.target.z - this.pos.z, d = Math.hypot(dx, dz);
      if (d > 0.05) { const s = Math.min(d, this.target.speed || 0.8); this.pos.x += dx / d * s; this.pos.z += dz / d * s; }
    }
    try { this.b._client.write('vehicle_move', { x: this.pos.x, y: this.pos.y, z: this.pos.z, yaw: this.yaw, pitch: 0 }); } catch (e) { }
  }
  stop() { clearInterval(this.timer); }
}
let curDrv = null;
function tpBoat(name, lx, ly, lz, yaw) {
  if (curDrv && name === 'BotA') curDrv.paused = true;     // no stale client position while the server moves the boat
  cmd(`execute as ${name} at ${name} run tp @e[type=boat,limit=1,sort=nearest] ${(OX + lx).toFixed(2)} ${(OY + ly).toFixed(2)} ${(OZ + lz).toFixed(2)} ${yaw === undefined ? '~' : yaw} ~`);
}

(async () => {
  cmd('mcm fast on');
  const A = await L.mk('BotA'); const B = await L.mk('BotB');
  const drv = new Driver(A); const drvB = new Driver(B); curDrv = drv;
  const metaCount = {}; A._client.on('entity_metadata', p => { metaCount[p.entityId] = (metaCount[p.entityId] || 0) + 1; });
  await sleep(2500);
  cmd('race map looplake'); await sleep(500);
  cmd('mcm play race');
  for (let i = 0; i < 30; i++) { await sleep(1200); cmd('mcm skipwait'); if (A.titles.some(t => /LAP 1/.test(t))) break; }
  await sleep(2500);
  OX = Math.round(A.entity.position.x / 600) * 600;
  drv.adopt(); drvB.adopt();
  log('slot origin x =', OX, ' A at', A.entity.position.x - OX, A.entity.position.y - OY, A.entity.position.z, 'vehicle', !!A.vehicle);
  const ents = () => Object.values(A.entities);
  const displaysNear = (x, z, r) => ents().filter(e => /display/.test(e.name || '') && Math.hypot(e.position.x - OX - x, e.position.z - z) < r);

  // ============================================================== movers: visible? moving? hits a client-driven boat?
  if (want('movers')) {
    const kind = n => /shutter/.test(n) ? 'SLOW' : /timber/.test(n) ? 'KILL' : 'SHOVE';
    const table = [];
    // reach the last checkpoint order first so teleports into gate volumes cannot cause MISSED CHECKPOINT respawns during the trap tests
    for (const c of M.checkpoints) { const g = c.gates[0]; tpBoat('BotA', g.gate.at[0], 1.0, g.gate.at[1], yawOf(g.gate.dir)); await sleep(550); drv.adopt(); }
    for (const m of M.movers) {
      if (process.env.ONLY && !new RegExp(process.env.ONLY).test(m.name)) continue;
      const [px, py, pz] = m.pivot; let park;
      if (m.motion === 'slider') {
        const bx = m.boxes[0]; const c = [(bx[0] + bx[3]) / 2 + m.slide[0], 0, (bx[2] + bx[5]) / 2 + m.slide[2]];
        const r = rot(c, m.yaw || 0); park = [px + r[0], pz + r[2]];
      } else {
        const bx = m.boxes[0]; const cx = /wheel/.test(m.name) ? 2.5 : (bx[0] + bx[3]) / 2; const r = rot([cx, 0, 0], m.yaw || 0); park = [px + r[0], pz + r[2]];
      }
      if (/ log$/.test(m.name)) park = [px, pz];                 // a rolling log crosses the lane centre
      const off = L.logSize(); const f0 = drv.forced.length; const vid0 = A.vehicle ? A.vehicle.id : -1;
      for (let tr = 0; tr < 3; tr++) {
        tpBoat('BotA', park[0], 1.0, park[1], 0); await sleep(1300); drv.adopt();
        if (A.vehicle && Math.hypot(A.vehicle.position.x - OX - park[0], A.vehicle.position.z - park[1]) < 3) break;
      }
      const dsp = displaysNear(park[0], park[1], 9);
      const ids = dsp.map(e => e.id); const m0 = ids.reduce((s, i) => s + (metaCount[i] || 0), 0); const t0 = Date.now();
      const startPos = { x: OX + park[0], z: park[1] };
      const want = kind(m.name);
      const re = new RegExp(`Race (hit: BotA (SHOVE|SLOW|KILL) by ${m.name.replace(/ /g, ' ')}|respawn: BotA)`);
      let got = await L.waitLog(re, 13000, off);
      const dt = (Date.now() - t0) / 1000;
      await sleep(700);
      const moved = drv.forced.length > f0;
      const lastPos = drv.posPackets[drv.posPackets.length - 1];
      const disp = moved && lastPos ? Math.hypot(lastPos.x - startPos.x, lastPos.z - startPos.z) : 0;
      const mu = ids.reduce((s, i) => s + (metaCount[i] || 0), 0) - m0;
      const row = { name: m.name, want, hit: got ? got[0].replace(/^Race /, '') : 'NONE', after_s: dt.toFixed(1), displays: dsp.length, meta_updates_per_s: (mu / Math.max(0.5, Math.min(dt, 13))).toFixed(1), client_pos_packets: drv.forced.length - f0, shove_dist: disp.toFixed(1), new_boat: (A.vehicle ? A.vehicle.id : -1) !== vid0 };
      table.push(row);
      const modeOk = got && (want === 'KILL' ? /respawn|KILL/.test(got[0]) : new RegExp(want).test(got[0]));
      const effectOk = want === 'KILL' ? moved : (row.new_boat && moved && (want === 'SLOW' || disp >= 1.0));
      check(`${m.name}: visible ${dsp.length > 0}, moving ${mu > 4}, hit ${want} -> client sees effect`, !!(modeOk && effectOk && dsp.length > 0 && mu > 4), JSON.stringify(row));
      await sleep(300);
    }
    log('MOVER TABLE', JSON.stringify(table));
  }

  // ============================================================== respawn at every checkpoint spawn (client sees yaw / y / no death cycle)
  if (want('respawn')) {
    // walk the orders in sequence once (A), at each gate force a respawn and inspect it
    let order = 0;
    for (const c of M.checkpoints) {
      for (const g of c.gates) {
        if (g.branch && /easy/.test(g.branch)) continue;      // an alternate of the same order does not re-register: its spawn is covered by the offline check
        const exYaw = g.spawn[3];
        // (re)pass the previous orders only once; alternates of the same order: A passes this alternate, then respawns there
        const lat = 0;
        tpBoat('BotA', g.gate.at[0], 1.0, g.gate.at[1], yawOf(g.gate.dir)); await sleep(500); drv.adopt(); await sleep(150);
        const off = L.logSize(); const p0 = drv.posPackets.length;
        tpBoat('BotA', 0, -40, g.gate.at[1], 0); await sleep(200); drv.adopt();
        await sleep(1800);
        const t = L.logFrom(off);
        const seat = t.match(new RegExp('Race seat: BotA boat at local \\(([-\\d.]+), ([-\\d.]+), ([-\\d.]+)\\) yaw ([-\\d.]+)'));
        const posP = drv.posPackets.slice(p0).pop();
        const v = A.vehicle;
        const vyaw = v ? ((180 - v.yaw * 180 / Math.PI) % 360 + 360) % 360 : NaN;       // mineflayer stores yaw radians (north = 0, counter-clockwise); convert to MC yaw
        const boatY = v ? v.position.y - OY : NaN;
        const cnt = (t.match(/Race respawn: BotA/g) || []).length;
        const ok = !!seat && !!v && Math.abs(boatY - 1.0) < 0.1 && cnt === 1 && posP && angDiff(posP.yaw, exYaw) < 3;
        check(`respawn at cp ${c.order} ${g.branch || 'shared'}: boat on the ice surface (y ${boatY.toFixed(2)}), client yaw ${posP ? posP.yaw.toFixed(0) : '?'} (want ${exYaw}), one respawn, no death cycle`, !!ok,
          `seat ${seat ? seat.slice(1).join(',') : 'none'} boatYawSeen ${isNaN(vyaw) ? '?' : vyaw.toFixed(0)} respawns ${cnt}`);
        await sleep(300);
      }
    }
    // lap spawn: finish a lap and look at the lap start (skipped: covered by T9)
  }

  // ============================================================== lane guard put-back: yaw along the course, no death cycle
  if (want('laneguard')) {
    const route = M.routes[0].pts;               // hard line
    const heading = (x, z) => { let bi = 0, bd = 1e9; route.forEach((p, i) => { const d = Math.hypot(p[0] - x, p[1] - z); if (d < bd) { bd = d; bi = i; } }); const a = route[Math.max(0, bi - 2)], b = route[Math.min(route.length - 1, bi + 2)]; return yawOf([b[0] - a[0], b[1] - a[1]]); };
    for (const idx of [160, 260, 340, 420, 520, 640]) {
      const p = route[idx]; const q = route[Math.min(route.length - 1, idx + 3)];
      const yaw0 = yawOf([q[0] - p[0], q[1] - p[1]]);
      tpBoat('BotA', p[0], 1.0, p[1], yaw0); await sleep(500); drv.adopt(); drv.yaw = yaw0;
      await sleep(1800);                                              // immune period over, lane position remembered
      let got = null, posP = null;
      for (const sg of [1, -1]) {
        const off = L.logSize(); const p0 = drv.posPackets.length;
        const side = [-(q[1] - p[1]), q[0] - p[0]]; const sl = Math.hypot(side[0], side[1]);
        drv.target = { x: OX + p[0] + sg * side[0] / sl * 20, z: OZ + p[1] + sg * side[1] / sl * 20, speed: 0.7 };
        got = await L.waitLog(/Race lane guard: BotA put back/, 7000, off);
        await sleep(900);
        posP = drv.posPackets.slice(p0).pop(); drv.target = null;
        if (got) break;
        tpBoat('BotA', p[0], 1.0, p[1], yaw0); await sleep(500); drv.adopt(); drv.yaw = yaw0; await sleep(1800);
      }
      const exp = heading(p[0], p[1]);
      const v = A.vehicle; const boatY = v ? v.position.y - OY : NaN;
      check(`lane guard put-back near hard idx ${idx * 2}: back on the ice, client yaw ${posP ? posP.yaw.toFixed(0) : '?'} vs course ${exp.toFixed(0)}, boat y ${boatY.toFixed(2)}`,
        !!got && posP && angDiff(posP.yaw, exp) < 25 && Math.abs(boatY - 1.0) < 0.1, '');
      await sleep(500);
    }
  }

  // ============================================================== arrows
  if (want('arrows')) {
    const arrows = M.arrows || [];
    let okN = 0; const rows = [];
    for (const a of arrows) {
      tpBoat('BotA', a.at[0] - a.dir[0] * 25, 1.0, a.at[1] - a.dir[1] * 25, yawOf(a.dir)); await sleep(450); drv.adopt();
      await sleep(1200);
      const dsp = displaysNear(a.at[0], a.at[1], 14);
      const blocks = dsp.filter(e => /block_display/.test(e.name));
      const texts = dsp.filter(e => /text_display/.test(e.name));
      const m0 = blocks.reduce((s, e) => s + (metaCount[e.id] || 0), 0);
      await sleep(1500);
      const m1 = blocks.reduce((s, e) => s + (metaCount[e.id] || 0), 0);
      const ok = blocks.length >= 6 && (m1 - m0) > 6 && (!a.label || texts.length >= 1);
      if (ok) okN++;
      rows.push([a.style, a.label || '', blocks.length, texts.length, m1 - m0]);
    }
    log('ARROW ROWS (style,label,block displays,text displays,metadata updates in 1.5 s)', JSON.stringify(rows));
    check(`all ${arrows.length} arrows spawn (6 chevron arms) and animate (+ label text where set)`, arrows.length > 0 && okN === arrows.length, okN + '/' + arrows.length);
  }

  const bad = res.filter(r => !r[1]);
  log(`RESULT ${res.length - bad.length}/${res.length} passed`);
  L.fs.writeFileSync(process.env.OUT || 'll3_out.txt', out.join(String.fromCharCode(10)) + String.fromCharCode(10));
  drv.stop(); drvB.stop();
  cmd('mcm stop'); await sleep(500);
  process.exit(0);
})().catch(e => { console.log('FATAL', e); L.fs.writeFileSync(process.env.OUT || 'll3_out.txt', out.join(String.fromCharCode(10)) + String.fromCharCode(10) + 'FATAL ' + e); process.exit(1); });
