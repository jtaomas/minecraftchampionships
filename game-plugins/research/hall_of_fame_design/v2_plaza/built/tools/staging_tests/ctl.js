// Staging controller for the plaza-standings tests: starts the staging Paper server (port 25570), sends console commands.
'use strict';
const fs = require('fs'), path = require('path'), { spawn } = require('child_process');
const SCRATCH = path.resolve(__dirname, '..');
const STAGING = path.join(SCRATCH, 'staging');
const JAVA = 'C:\\Users\\LeonS\\Desktop\\java\\bin\\java.exe';
const LOG = path.join(STAGING, 'logs', 'latest.log');
const sleep = ms => new Promise(r => setTimeout(r, ms));
let java = null, stdin = null;
const lines = [];
function startServer() {
  fs.copyFileSync('C:\\Users\\LeonS\\Desktop\\Mcc\\plugin-build\\target\\MinecraftMondayCore.jar', path.join(STAGING, 'plugins', 'MinecraftMondayCore.jar'));
  java = spawn(JAVA, ['-Xms1G', '-Xmx4G', '-jar', 'paper.jar', '--nogui'], { cwd: STAGING, stdio: ['pipe', 'pipe', 'pipe'] });
  const add = d => { for (const l of d.toString().split(/\r?\n/)) if (l) { lines.push(l); fs.appendFileSync(path.join(__dirname, 'server.out.txt'), l + '\n'); } };
  java.stdout.on('data', add); java.stderr.on('data', add);
  stdin = java.stdin;
  return java;
}
async function waitFor(re, timeoutMs = 600000, from = 0) {
  const t0 = Date.now();
  while (Date.now() - t0 < timeoutMs) {
    for (let i = from; i < lines.length; i++) if (re.test(lines[i])) return lines[i];
    if (java && java.exitCode !== null) throw new Error('server exited');
    await sleep(500);
  }
  throw new Error('timeout waiting for ' + re);
}
const cmd = c => { stdin.write(c + '\n'); };
async function stopServer() {
  cmd('stop');
  const t0 = Date.now();
  while (java.exitCode === null && Date.now() - t0 < 90000) await sleep(500);
  if (java.exitCode === null) java.kill();
}
module.exports = { startServer, waitFor, cmd, stopServer, lines, sleep, STAGING };
