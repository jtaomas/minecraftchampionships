// Plaza standings scenario on the staging server (port 25570): bots, tournament states, overtakes, offline players.
'use strict';
const fs = require('fs'), path = require('path');
const c = require('./ctl');
const mineflayer = require('../bot-harness/node_modules/mineflayer');
const { Vec3 } = require('../bot-harness/node_modules/vec3');
const sleep = c.sleep;
const OUT = path.join(__dirname, 'dumps'); fs.mkdirSync(OUT, { recursive: true });
const results = []; const log = (...a) => { const s = a.join(' '); console.log(s); results.push(s); };
const bots = {};
const TEAMS = ['Red', 'Orange', 'Yellow', 'Lime', 'Green', 'Cyan', 'Aqua', 'Blue', 'Purple', 'Pink'];
function mk(name) {
  return new Promise(res => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: 25570, username: name, version: '1.21.1', auth: 'offline' });
    b.on('error', () => {}); b.on('resourcePack', () => { try { b.acceptResourcePack(); } catch (e) {} });
    b.on('kicked', r => log('KICKED', name, JSON.stringify(r)));
    b.once('spawn', () => { bots[name] = b; res(b); });
  });
}
function flat(n) {
  if (n == null) return '';
  if (n.type === 'string') return n.value;
  if (n.type === 'compound') { const v = n.value; let r = ''; if (v.text) r += v.text.value; if (v.extra) r += ((v.extra.value && v.extra.value.value) || []).map(x => flat({ type: 'compound', value: x })).join(''); return r; }
  return '';
}
function jsonSafe(v) { return JSON.parse(JSON.stringify(v, (k, x) => typeof x === 'bigint' ? Number(x) : x)); }
function dump(bot, tag) {
  const out = [];
  for (const e of Object.values(bot.entities)) {
    const n = e.name || e.displayName || '';
    if (!['block_display', 'text_display', 'armor_stand', 'item_display'].includes(n)) continue;
    const dx = e.position.x - 0.5, dz = e.position.z - 80.5;
    if (Math.hypot(dx, dz) > 80) continue;
    const md = jsonSafe(e.metadata);
    const rec = { id: e.id, name: n, x: e.position.x, y: e.position.y, z: e.position.z, yaw: e.yaw, scale: vec(md[12]), trans: vec(md[11]), md };
    if (n === 'block_display') { const b = bot.registry.blocksByStateId[md[23]]; rec.block = b ? b.name : null; }
    if (n === 'text_display') rec.text = flat(md[23]);
    if (n === 'armor_stand') { const hd = (e.equipment || [])[5]; const pr = hd && hd.components && hd.components.find(c => c.type === 'profile'); rec.head = pr ? pr.data.name : null; const ch = (e.equipment || [])[4]; const dc = ch && ch.components && ch.components.find(c => c.type === 'dyed_color'); rec.shirt = dc ? dc.data.color : null; }
    out.push(rec);
  }
  fs.writeFileSync(path.join(OUT, `${tag}_${bot.username}.json`), JSON.stringify(out));
  return out;
}
const sh = o => o.filter(e => e.name === 'block_display');
function vec(v) { return v && typeof v === 'object' ? [v.x ?? v[0], v.y ?? v[1], v.z ?? v[2]] : null; }
function teamSlots(ents) {
  // block displays whose block is a team concrete with a big (>= 3 wide) shaft in state 2; return [{x,z,h,id}]
  return sh(ents).filter(e => { const s = vec(e.md[12]); return s && s[1] >= 3 && Math.abs(s[0] - 3) < 0.01 && Math.abs(s[2] - 3) < 0.01; })
    .map(e => ({ id: e.id, x: e.x, z: e.z, h: vec(e.md[12])[1], blk: e.md[23] })).sort((a, b) => a.z - b.z);
}
function tpAll(names) { for (const n of names) c.cmd(`execute in mcc_lobby run tp ${n} 0.5 71 100.5 180 0`); }
async function walkTest(bot, label, x, z, tx, tz) {
  c.cmd(`execute in mcc_lobby run tp ${bot.username} ${x} 71 ${z}`);
  await sleep(1500);
  await bot.lookAt(new Vec3(tx, 71.5, tz));
  bot.setControlState('forward', true); bot.setControlState('sprint', true);
  await sleep(3500);
  bot.setControlState('forward', false); bot.setControlState('sprint', false);
  const p = bot.entity.position;
  log(`WALK ${label}: start (${x},${z}) target (${tx},${tz}) -> end (${p.x.toFixed(2)}, ${p.y.toFixed(2)}, ${p.z.toFixed(2)})`);
  return p;
}


const plan8 = { Bot01: 'Red', Bot09: 'Red', Bot02: 'Orange', Bot10: 'Orange', Bot03: 'Yellow', Bot11: 'Yellow', Bot04: 'Lime', Bot12: 'Lime', Bot05: 'Green', Bot06: 'Cyan', Bot07: 'Aqua', Bot08: 'Blue' };
const coins8 = { Bot01: 900, Bot09: 300, Bot02: 800, Bot10: 100, Bot03: 650, Bot11: 50, Bot04: 400, Bot12: 700, Bot05: 500, Bot06: 450, Bot07: 150, Bot08: 250 };
async function run(tag, n, plan, coins, extras) {
  const names = Object.keys(bots).filter(k => bots[k]);
  c.cmd('mcm stop'); await sleep(2500);
  bots.Bot01.chat('/mcm reset'); await sleep(800);
  c.cmd('mcm team clear'); await sleep(500);
  c.cmd('mcm team count ' + n); await sleep(500);
  for (const [b, t] of Object.entries(plan)) c.cmd(`mcm team set ${b} ${t}`);
  await sleep(1500);
  tpAll(names);
  await sleep(4000);
  const dS1 = dump(bots.Bot01, tag + '_state1');
  log(tag, 'state1 booths', sh(dS1).filter(e => e.scale && Math.abs(e.scale[1] - 4) < 0.01).length, 'columns', teamSlots(dS1).length);
  c.cmd('mcm start mcc');
  const keep = setInterval(() => tpAll(names.filter(x => x !== 'Bot03' || !extras)), 1000);
  await sleep(3000);
  for (const [b, k] of Object.entries(coins)) c.cmd(`mcm cointest ${b} add ${k} test`);
  await sleep(9000);
  const dA = dump(bots.Bot01, tag + '_running'); dump(bots.Bot02, tag + '_running');
  const cols = teamSlots(dA);
  log(tag, 'running: columns (z,h,block)', JSON.stringify(cols.map(t => [t.z, t.h, t.blk])));
  const labs = dA.filter(e => e.name === 'text_display' && /^\d+(st|nd|rd|th)\n[\d,]+ ⛃\n/.test(e.text || '') && e.x > 20).map(e => e.text.split('\n'));
  log(tag, 'team labels', JSON.stringify(labs));
  if (extras) {
    c.cmd('mcm cointest Bot07 add 3000 test');
    await sleep(5000);
    const dB = dump(bots.Bot01, tag + '_overtake'); dump(bots.Bot02, tag + '_overtake');
    log(tag, 'after overtake (z,h,block)', JSON.stringify(teamSlots(dB).map(t => [t.z, t.h, t.blk])));
    bots.Bot12.quit(); delete bots.Bot12; await sleep(5000);
    const dC = dump(bots.Bot01, tag + '_offline');
    log(tag, 'statues after Bot12 quit', dC.filter(e => e.name === 'armor_stand').map(e => e.head + ':' + e.shirt).join(','));
  }
  clearInterval(keep);
  c.cmd('mcm stop'); await sleep(3000);
  tpAll(Object.keys(bots));
  await sleep(4500);
  const dH = dump(bots.Bot01, tag + '_held');
  log(tag, 'held columns', JSON.stringify(teamSlots(dH).map(t => [t.z, t.h])));
}
(async () => {
  c.startServer();
  await c.waitFor(/Done \(/);
  c.cmd('list');
  for (let i = 0; i < 60; i++) { const from = c.lines.length; c.cmd('mcm lobby'); try { await c.waitFor(/MCC hub \(mcc_lobby\).*ready/, 4000, from); break; } catch (e) {} }
  log('hub ready');
  await sleep(3000);
  c.cmd('mcm team clear'); c.cmd('op Bot01');
  const names = []; for (let i = 1; i <= 12; i++) names.push('Bot' + String(i).padStart(2, '0'));
  for (const n of names) { await mk(n); await sleep(400); }
  await sleep(4000);
  log('bots joined', Object.keys(bots).length);
  // teams: 12 bots over 8 teams
  const plan = { Bot01: 'Red', Bot09: 'Red', Bot02: 'Orange', Bot10: 'Orange', Bot03: 'Yellow', Bot11: 'Yellow', Bot04: 'Lime', Bot12: 'Lime', Bot05: 'Green', Bot06: 'Cyan', Bot07: 'Aqua', Bot08: 'Blue' };
  for (const [n, t] of Object.entries(plan)) c.cmd(`mcm team set ${n} ${t}`);
  tpAll(names);
  await sleep(4000);


  const nl = String.fromCharCode(10);
  // statue scale attribute (server side)
  c.cmd('execute as @e[type=armor_stand,tag=mcm_hub,limit=1] run data get entity @s Attributes');
  // ---- state 1
  let d1 = dump(bots.Bot01, 's1'); dump(bots.Bot02, 's1');
  log('S1 block displays', sh(d1).length, 'text displays', d1.filter(e => e.name === 'text_display').length, 'armor stands', d1.filter(e => e.name === 'armor_stand').length);
  log('S1 booth shafts (scale y=4):', sh(d1).filter(e => e.scale && Math.abs(e.scale[1] - 4) < 0.01).length);
  await run('N8', 8, plan8, coins8, true);
  // N=3, N=10, N=1
  await run('N3', 3, { Bot01: 'Red', Bot02: 'Orange', Bot03: 'Yellow', Bot04: 'Red', Bot05: 'Orange', Bot06: 'Yellow' }, { Bot01: 500, Bot02: 220, Bot03: 40, Bot04: 100, Bot05: 60, Bot06: 30 }, false);
  const p10 = {}, c10 = {};
  for (let i = 1; i <= 10; i++) { const n = 'Bot' + String(i).padStart(2, '0'); p10[n] = TEAMS[i - 1]; c10[n] = 100 * i + (i === 4 ? 650 : 0); }
  await run('N10', 10, p10, c10, false);
  await run('N1', 1, { Bot01: 'Red', Bot02: 'Red' }, { Bot01: 300, Bot02: 120 }, false);
  fs.writeFileSync(path.join(OUT, 'results2.txt'), results.join(nl));
  for (const b of Object.values(bots)) { try { b.quit(); } catch (e) {} }
  await sleep(1500);
  await c.stopServer();
  console.log(c.lines.filter(l => /Attributes|entity data|standings|Exception|ERROR/.test(l)).slice(-30).join(nl));
  process.exit(0);
})().catch(async e => { console.log('FAIL', e); try { await c.stopServer(); } catch (x) {} process.exit(1); });
