const L=require('./lib');const fs=require('fs');
const maps=process.argv.slice(2);
const out=[];const log=(...a)=>{const s=a.join(' ');console.log(s);out.push(s);fs.writeFileSync('walk.out',out.join('\n'))};
const ids=[];for(let s=1;s<=5;s++){for(let i=1;i<=3;i++)ids.push('M'+s+'-'+i,'B'+s+'-'+i)}
for(const d of ['EASY','MEDIUM','HARD'])for(const i of[1,2])ids.push('E-'+d+'-'+i);
(async()=>{
await L.startServer();await L.sleep(3000);
const bot=await L.mkbot('Bot1');await L.sleep(1500);L.send('op Bot1');L.send('mcm fast');
for(const mp of maps){
 let m0=L.lines.length;L.send('pw map '+mp);L.send('mcm play parkourwarrior');
 let ok=false;for(let i=0;i<80&&!ok;i++){await L.sleep(2000);L.send('mcm skipwait');L.send('pw info');ok=L.lines.slice(m0).some(l=>new RegExp('phase=RUNNING.*map='+mp).test(l));}
 await L.sleep(2000);
 log('==',mp,'running',ok,'start',bot.entity.position.toString(),'warnings:',L.lines.slice(m0).filter(l=>/WARN|ERROR|SEVERE/.test(l)&&!/keep up|moved too/.test(l)).slice(0,6).join(' || ').slice(0,400));
 if(mp!=='mcc6_full'){
  for(const id of ids){
   const c0=bot.chatLog.length;
   bot.chat('/pw tp '+id);await L.sleep(1100);
   const p=bot.entity.position;const fell=bot.chatLog.slice(c0).some(c=>/fell/i.test(c));
   log(id,'tp ->',p.x.toFixed(1),p.y.toFixed(1),p.z.toFixed(1),'onGround',bot.entity.onGround,fell?'FELL':'' ,bot.chatLog.slice(c0).filter(c=>/Unknown|fell/.test(c)).join('|'));
  }
 }
 L.send('mcm skip');L.send('mcm next');L.send('pw time -1000');await L.sleep(3000);
 const m1=L.lines.length;L.send('mcm stop');await L.sleep(3000);
}
bot.quit();await L.sleep(500);await L.stopServer();process.exit(0)})().catch(async e=>{console.log('FATAL',e);try{await L.stopServer()}catch{}process.exit(1)});
