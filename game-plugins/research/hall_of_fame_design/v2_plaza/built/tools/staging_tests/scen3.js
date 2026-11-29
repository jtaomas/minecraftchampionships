'use strict';
const fs = require('fs'), path = require('path');
const c = require('./ctl');
const mineflayer = require('../bot-harness/node_modules/mineflayer');
const { Vec3 } = require('../bot-harness/node_modules/vec3');
const sleep = c.sleep;
const bots = {};
const out = [];
const log = (...a) => { const s = a.join(' '); console.log(s); out.push(s); };
function mk(name) {
  return new Promise(res => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port: 25570, username: name, version: '1.21.1', auth: 'offline' });
    b.on('error', () => {}); b.on('resourcePack', () => { try { b.acceptResourcePack(); } catch (e) {} });
    b.once('spawn', () => { bots[name] = b; res(b); });
  });
}
async function walkTo(bot, x, z, tx, tz) {
  c.cmd(`execute in mcc_lobby run tp ${bot.username} ${x} 71 ${z}`);
  await sleep(1200);
  await bot.lookAt(new Vec3(tx, 71.5, tz));
  bot.setControlState('forward', true);
  await sleep(2500);
  bot.setControlState('forward', false);
}
(async () => {
  c.startServer();
  await c.waitFor(/Done \(/);
  for (let i = 0; i < 60; i++) { const from = c.lines.length; c.cmd('mcm lobby'); try { await c.waitFor(/MCC hub \(mcc_lobby\).*ready/, 4000, from); break; } catch (e) {} }
  await sleep(3000);
  c.cmd('mcm team clear'); c.cmd('op Bot01');
  await mk('Bot01'); await sleep(500); await mk('Bot02'); await sleep(3000);
  c.cmd('mcm team set Bot01 Red');
  // control: state 1, Bot02 steps onto pad 0 (Red): joins
  const m0 = c.lines.length;
  await walkTo(bots.Bot02, 19.5, 62.5, 19.5, 58.5);
  await sleep(1000);
  log('control (state 1): joined line', c.lines.slice(m0).some(l => /Bot02 joined/.test(l)));
  c.cmd('mcm team set Bot02 none');
  c.cmd('mcm start mcc');
  const keep = setInterval(() => { c.cmd('execute in mcc_lobby run tp Bot01 0.5 71 100.5'); }, 1000);
  await sleep(3000);
  c.cmd('mcm cointest Bot01 add 100 test');
  await sleep(6000);
  c.cmd('execute as @e[type=armor_stand,tag=mcm_hub,limit=1,sort=nearest] run data get entity @s Attributes');
  await sleep(1500);
  clearInterval(keep);
  c.cmd('mcm stop'); await sleep(5000);
  c.cmd('execute in mcc_lobby run tp Bot02 19.5 71 62.5');
  const m1 = c.lines.length;
  await walkTo(bots.Bot02, 19.5, 62.5, 19.5, 58.5);
  await sleep(1000);
  log('held (final standings on show): Bot02 joined line', c.lines.slice(m1).some(l => /Bot02 joined/.test(l)));
  bots.Bot01.chat('/mcm reset'); await sleep(5000);
  const m2 = c.lines.length;
  await walkTo(bots.Bot02, 19.5, 62.5, 19.5, 58.5);
  await sleep(1000);
  log('after reset: Bot02 joined line', c.lines.slice(m2).some(l => /Bot02 joined/.test(l)));
  fs.writeFileSync(path.join(__dirname, 'results3.txt'), out.join(String.fromCharCode(10)));
  for (const b of Object.values(bots)) b.quit();
  await sleep(1000);
  await c.stopServer();
  console.log(c.lines.filter(l => /entity data|Exception|standings/.test(l)).slice(-10).join(String.fromCharCode(10)));
  process.exit(0);
})().catch(async e => { console.log('FAIL', e); try { await c.stopServer(); } catch (x) {} process.exit(1); });
