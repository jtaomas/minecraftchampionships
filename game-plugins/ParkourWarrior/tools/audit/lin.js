const L=require('./lib');const fs=require('fs');
const out=[];const log=(...a)=>{const s=a.join(' ');console.log(s);out.push(s);fs.writeFileSync('lin.out',out.join('\n'))};
(async()=>{
await L.startServer();await L.sleep(4000);
let m0=L.lines.length;L.send('pw map mcc6_full');
log('built:',await L.waitLog(/Map 'mcc6_full' is built|course placed/,240000,m0));
await L.sleep(3000);
const bot=await L.mkbot('Bot1');await L.sleep(1500);
L.send('op Bot1');L.send('mcm fast');m0=L.lines.length;L.send('mcm play parkourwarrior');
let go=false;for(let i=0;i<40&&!go;i++){await L.sleep(1500);L.send('mcm skipwait');L.send('pw info');go=L.lines.slice(m0).some(l=>/phase=RUNNING/.test(l));}
await L.sleep(2000);
log('go',go,'pos',bot.entity.position.toString(),'gm',bot.game.gameMode);
log('inventory',bot.inventory.items().map(i=>i.name).join(','));
const cps=fs.readFileSync(process.argv[2]||'C:/Users/LeonS/Desktop/Mcc/plugins/McmParkourWarrior/maps/mcc6_full/course.txt','utf8').split('\n').filter(l=>l.startsWith('cp '));
for(const l of cps){const t=l.split(/\s+/);const n=t[1];const [x0,y0,z0,x1,y1,z1]=t.slice(3,9).map(Number);const [rx,ry,rz]=t.slice(10,13).map(Number);
 const cx=(x0+x1)/2+.5,cz=(z0+z1)/2+.5,cy=y0+.5;
 L.send(`execute in mcc_parkourwarrior run tp Bot1 ${cx} ${cy} ${cz}`);await L.sleep(1200);
 const got=bot.chatLog.some(c=>new RegExp('Stage .* completed|Checkpoint '+n).test(c)||false);
 // fall test: tp below
 L.send(`execute in mcc_parkourwarrior run tp Bot1 ${cx} -40 ${cz}`);await L.sleep(1500);
 const p=bot.entity.position;
 const dist=Math.hypot(p.x-rx,p.z-rz);
 log('cp',n,'respawn exp',rx,ry,rz,'got',p.x.toFixed(1),p.y.toFixed(1),p.z.toFixed(1),dist<2&&Math.abs(p.y-ry)<2?'OK':'MISMATCH', 'chat:',bot.chatLog.slice(-3).join('|').slice(0,160));
}
L.send('execute in mcc_parkourwarrior run tp Bot1 -53 49 -32');await L.sleep(1500);log('finish chat',bot.chatLog.slice(-4).join('|'));L.send('pw time 5');await L.sleep(500);
log('chatlog sample',bot.chatLog.filter(c=>/completed|fell|finish/i.test(c)).slice(-8).join(' || '));
log('server warnings',L.lines.filter(l=>/WARN|ERROR|SEVERE|Exception/.test(l)&&/Parkour|pw/i.test(l)).slice(0,15).join('\n'));
bot.quit();await L.sleep(500);await L.stopServer();process.exit(0)})().catch(async e=>{console.log('FATAL',e);try{await L.stopServer()}catch{}process.exit(1)});
