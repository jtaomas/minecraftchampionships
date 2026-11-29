const mineflayer = require('mineflayer');
const n = parseInt(process.argv[2] || '40'), port = parseInt(process.argv[3] || '25571');
let allowReconnect = true;
const sleep = ms => new Promise(r => setTimeout(r, ms));
function spawnBot(i) {
  const b = mineflayer.createBot({ host: '127.0.0.1', port, username: 'B' + String(i).padStart(2, '0'), version: '1.21.1', auth: 'offline', viewDistance: 'tiny', checkTimeoutInterval: 600000 });
  b.on('error', e => {});
  b.on('end', () => { if (allowReconnect) setTimeout(() => spawnBot(i), 2000 + Math.random() * 2000); });
}
process.stdin.on('data', d => { if (String(d).includes('freeze')) allowReconnect = false; });
(async () => { for (let i = 1; i <= n; i++) { spawnBot(i); await sleep(300); } setInterval(() => {}, 1000); })();
