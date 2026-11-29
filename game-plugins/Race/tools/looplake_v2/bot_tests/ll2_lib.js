// Shared helpers for the Loop Lake rev 2 private-server tests (port 25573, looplake_test).
'use strict';
const fs = require('fs'), path = require('path'), mineflayer = require('mineflayer');
const SP = path.resolve(__dirname, '..');
const BASE = process.env.LLBASE || 'C:/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad/looplake_test';
const CMD = path.join(BASE, 'cmd.txt');
const LOG = path.join(BASE, 'logs', 'latest.log');
const MAPDIR = 'C:/Users/LeonS/Desktop/Mcc/game-plugins/Race/maps/looplake_v2';
const sleep = ms => new Promise(r => setTimeout(r, ms));
const cmd = c => fs.appendFileSync(CMD, c + '\n');

function loadMap() {
  const out = {}; let key = null;
  for (const line of fs.readFileSync(path.join(MAPDIR, 'map.yml'), 'utf8').split('\n')) {
    if (!line.trim() || line.startsWith('#')) continue;
    if (!line.startsWith(' ') && line.endsWith(':')) { key = line.slice(0, -1); out[key] = []; continue; }
    if (line.startsWith('  - ') && key) { out[key].push(JSON.parse(line.slice(4))); continue; }
  }
  return out;
}

function logSize() { return fs.statSync(LOG).size; }
function logFrom(off) { const b = fs.readFileSync(LOG); return b.slice(off).toString('utf8'); }
async function waitLog(re, timeoutMs, off) {
  const t0 = Date.now();
  while (Date.now() - t0 < timeoutMs) {
    const m = logFrom(off).match(re);
    if (m) return m;
    await sleep(150);
  }
  return null;
}

function mk(name) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port: 25573, username: name, version: '1.21.1', auth: 'offline' });
  b.chatLog = []; b.titles = [];
  b.on('messagestr', (s, pos) => { b.chatLog.push((pos === 'game_info' ? '[bar] ' : '') + s); });
  b.on('title', t => { b.titles.push(JSON.stringify(t)); });
  b.on('error', e => console.log(name, 'ERROR', e.message));
  b.on('kicked', r => console.log(name, 'KICKED', JSON.stringify(r)));
  b.on('resourcePack', () => { try { b.acceptResourcePack(); } catch (e) { } });
  return new Promise(r => b.once('spawn', () => r(b)));
}

module.exports = { fs, path, sleep, cmd, loadMap, logSize, logFrom, waitLog, mk, BASE, LOG, MAPDIR };
