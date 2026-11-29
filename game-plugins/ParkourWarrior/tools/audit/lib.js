'use strict';
const fs = require('fs');
const path = require('path');
const { spawn, execFileSync } = require('child_process');
const HARNESS = 'C:/Users/LeonS/AppData/Local/Temp/claude/3ce71e194a20101d/adb21d58-93cf-493d-abe5-7c5a160bc899/scratchpad/bot-harness';
const mineflayer = require(HARNESS + '/node_modules/mineflayer');
const SRV = path.resolve(__dirname, '..', 'srv');
const JAVA = 'C:\\Users\\LeonS\\Desktop\\java\\bin\\java.exe';
const PORT = 25578;
const sleep = ms => new Promise(r => setTimeout(r, ms));

let java, lines = [];
function startServer() {
  return new Promise((resolve) => {
    java = spawn(JAVA, ['-Xms1G', '-Xmx3G', '-Dfile.encoding=UTF-8', '-jar', 'paper.jar', '--nogui'], { cwd: SRV, stdio: ['pipe', 'pipe', 'pipe'], windowsHide: true });
    let buf = '';
    const feed = d => { buf += d.toString('utf8'); let i; while ((i = buf.indexOf('\n')) >= 0) { const l = buf.slice(0, i).replace(/\x1b\[[0-9;]*[A-Za-z]/g, '').replace(/\r$/, ''); buf = buf.slice(i + 1); lines.push(l); if (/Done \(\d/.test(l)) resolve(); } };
    java.stdout.on('data', feed); java.stderr.on('data', feed);
  });
}
const send = c => java.stdin.write(c + '\n');
async function stopServer() {
  if (!java || java.exitCode !== null) return;
  send('stop');
  const ok = await Promise.race([new Promise(r => java.once('exit', () => r(true))), sleep(90000).then(() => false)]);
  if (!ok) try { execFileSync('taskkill', ['/PID', String(java.pid), '/T', '/F']); } catch { }
}
async function waitLog(re, ms = 30000, from = 0) {
  const t0 = Date.now();
  while (Date.now() - t0 < ms) {
    for (let i = from; i < lines.length; i++) if (re.test(lines[i])) return lines[i];
    await sleep(200);
  }
  return null;
}
function mkbot(name) {
  return new Promise((resolve, reject) => {
    const bot = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username: name, version: '1.21.1', auth: 'offline', checkTimeoutInterval: 120000 });
    bot.chatLog = [];
    bot.on('messagestr', s => bot.chatLog.push(s));
    bot.on('kicked', r => console.log(name, 'KICKED', JSON.stringify(r).slice(0, 200)));
    bot.on('error', e => console.log(name, 'ERROR', e.message));
    bot.once('spawn', () => resolve(bot));
    setTimeout(() => reject(new Error('spawn timeout ' + name)), 60000);
  });
}
module.exports = { sleep, startServer, stopServer, send, waitLog, mkbot, get lines() { return lines; }, SRV, mineflayer, PORT };
