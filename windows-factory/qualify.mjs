// Exact native process test on disposable Windows runner. No real user archive or browser data.
import fs from 'node:fs';
import path from 'node:path';
import {spawn,execFileSync} from 'node:child_process';
import assert from 'node:assert/strict';
const exe=process.argv[2],dir=process.argv[3];
const origin='https://chatgptbackup.factory.invalid',home=origin+'/index.html',port=9237;
const synthetic=path.join(dir,'conversations.json');
const records=[
 {id:'fixture-alpha',title:'Synthetic Alpha Archive',messages:[{role:'user',content:{parts:['Alpha marker: offline import only.']}},{role:'assistant',content:{parts:['Synthetic reply bytes.']}}]},
 {id:'fixture-beta',title:'Synthetic Beta Archive',messages:[{role:'user',content:{parts:['Beta marker: another local conversation.']}}]}
];
fs.writeFileSync(synthetic,JSON.stringify(records),'utf8');
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
function ps(s){return execFileSync('powershell.exe',['-NoProfile','-NonInteractive','-Command',s],{encoding:'utf8',timeout:20000}).trim();}
let proc,ws,counter=0,pending=new Map(),events=[],errors=[];
async function call(method,params={}){
 const id=++counter;
 const p=new Promise((resolve,reject)=>{const timer=setTimeout(()=>{pending.delete(id);reject(Error(method+' timeout'))},12000);pending.set(id,{resolve:r=>{clearTimeout(timer);resolve(r)},reject:e=>{clearTimeout(timer);reject(e)}})});
 ws.send(JSON.stringify({id,method,params}));return p;
}
async function evaluate(expression){
 const r=await call('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});
 assert.ok(!r.exceptionDetails,'archive JavaScript exception');
 return r.result.value;
}
async function until(fn,desc,limit=45){
 for(let i=0;i<limit;i++){try{if(await fn())return}catch{}await sleep(500)}
 throw Error(desc);
}
async function start(){
 proc=spawn(exe,[],{cwd:path.dirname(exe),stdio:'ignore',env:{...process.env,WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS:'--remote-debugging-port='+port+' --remote-debugging-address=127.0.0.1'}});
 await until(()=>{if(proc.exitCode!==null)throw Error('native app exited');return ps("(Get-Process -Id "+proc.pid+" -ErrorAction SilentlyContinue).MainWindowTitle").includes('ChatGPTBackup')},'native visible window');
 let target;
 await until(async()=>{try{const ts=await(await fetch('http://127.0.0.1:'+port+'/json/list',{signal:AbortSignal.timeout(1000)})).json();target=ts.find(t=>t.url===home&&t.type==='page');return !!target}catch{return false}},'native WebView2 target');
 ws=new WebSocket(target.webSocketDebuggerUrl);
 await new Promise((resolve,reject)=>{const t=setTimeout(()=>reject(Error('WebView2 CDP socket timeout')),5000);ws.addEventListener('open',()=>{clearTimeout(t);resolve()},{once:true});ws.addEventListener('error',()=>{clearTimeout(t);reject(Error('WebView2 CDP failed'))},{once:true})});
 ws.addEventListener('message',e=>{let m=JSON.parse(e.data);let p=pending.get(m.id);if(p){pending.delete(m.id);m.error?p.reject(Error(m.error.message)):p.resolve(m.result)}else if(m.method==='Network.requestWillBeSent')events.push(m.params.request.url);else if(m.method==='Runtime.exceptionThrown')errors.push(m.params.exceptionDetails?.text||'runtime exception');else if(m.method==='Log.entryAdded'&&m.params.entry.level==='error')errors.push(m.params.entry.text.slice(0,250))});
 await call('Network.enable');await call('Runtime.enable');await call('Log.enable');
 await until(()=>evaluate("document.readyState==='complete' && !!document.querySelector('#file-input') && !document.querySelector('#welcome').hidden"),'actual archive factory startup');
 assert.equal(await evaluate('location.href'),home);
 console.log('PASS actual native process and exact factory URL');
}
async function stop(){
 if(ws){ws.close();ws=null}
 if(!proc)return;
 if(proc.exitCode===null){
  ps("$p=Get-Process -Id "+proc.pid+" -ErrorAction SilentlyContinue; if($p){$null=$p.CloseMainWindow()}");
  await until(()=>proc.exitCode!==null,'native close did not exit');
 }
 assert.equal(proc.exitCode,0,'native close exit code');proc=null;
 await sleep(1000);
}
async function click(selector){
 const box=await evaluate("(()=>{const e=document.querySelector("+JSON.stringify(selector)+");if(!e)return null;const b=e.getBoundingClientRect();return {x:b.x+b.width/2,y:b.y+b.height/2}})()");
 assert.ok(box&&box.x>0&&box.y>0,'visible click target '+selector);
 await call('Input.dispatchMouseEvent',{type:'mousePressed',x:box.x,y:box.y,button:'left',clickCount:1});
 await call('Input.dispatchMouseEvent',{type:'mouseReleased',x:box.x,y:box.y,button:'left',clickCount:1});
}
try{
 await start();
 const dom=await call('DOM.getDocument',{depth:1});const node=await call('DOM.querySelector',{nodeId:dom.root.nodeId,selector:'#file-input'});
 assert.ok(node.nodeId);
 await call('DOM.setFileInputFiles',{nodeId:node.nodeId,files:[synthetic]});
 try{await until(()=>evaluate("!document.querySelector('#library').hidden && document.querySelector('#total-chats').textContent==='2' && document.querySelectorAll('.result-card').length===2"),'actual local archive import/index')}
 catch(e){console.log('Synthetic fixture diagnostic',JSON.stringify(await evaluate("({libraryHidden:document.querySelector('#library').hidden,count:document.querySelector('#total-chats').textContent,cards:document.querySelectorAll('.result-card').length,loading:!document.querySelector('#loading').hidden,toast:document.querySelector('#toast').textContent,fileCount:document.querySelector('#file-input').files.length})")),JSON.stringify(errors),JSON.stringify(events));throw e}
 await evaluate("document.querySelector('#search').value='Alpha marker';document.querySelector('#search').dispatchEvent(new Event('input',{bubbles:true}))");
 await until(()=>evaluate("document.querySelectorAll('.result-card').length===1 && document.querySelector('.result-card').textContent.includes('Synthetic Alpha Archive')"),'search exact synthetic record');
 await click('.result-card');
 await until(()=>evaluate("!document.querySelector('#chat').hidden && document.querySelector('#chat-title').textContent==='Synthetic Alpha Archive' && document.querySelector('#message-list').textContent.includes('Synthetic reply bytes.')"),'conversation render');
 assert.ok(await evaluate("document.querySelector('#message-list').textContent.includes('Alpha marker: offline import only.')"));
 ps("Set-Clipboard -Value 'fixture-before-copy'");
 await click('#copy-chat');
 const expected='Synthetic Alpha Archive\n\n[user]\nAlpha marker: offline import only.\n\n[assistant]\nSynthetic reply bytes.\n\n';
 const clipboard=()=>Buffer.from(ps("[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes((Get-Clipboard -Raw)))"),'base64').toString('utf8');
 try{await until(()=>{const actual=clipboard();return actual===expected||actual===expected.replace(/\n/g,'\r\n')},'exact clipboard export bytes (LF or Windows CRLF convention)')}
 catch(e){console.log('Synthetic clipboard diagnostic',JSON.stringify(clipboard()),JSON.stringify(await evaluate("document.querySelector('#toast').textContent")));throw e}
 console.log('PASS exact synthetic local JSON import, search, conversation render, clipboard UTF-8 export bytes');
 // No remote activity: fetch rejected by CSP, navigation denied natively. Invalid reserved domain, no real service.
 assert.equal(await evaluate("fetch('https://offline-test.invalid/no-data').then(()=>false,()=>true)"),true);
 await call('Page.navigate',{url:'https://offline-test.invalid/no-data'}).catch(()=>{});
 await sleep(750);
 assert.equal(await evaluate('location.href'),home);
 await call('Page.navigate',{url:origin+'/../forbidden.txt'}).catch(()=>{});
 await sleep(500);
 assert.equal(await evaluate('location.href'),home);
 const webRequests=events.filter(x=>x.startsWith('http')&&!x.startsWith(origin+'/'));
 assert.ok(webRequests.every(x=>x==='https://offline-test.invalid/no-data'),'unexpected HTTP resource');
 // Theme is native profile-local; archive is intentionally session-only per source README.
 const before=await evaluate("document.body.classList.contains('dark')");
 await click('#top-theme');
 assert.equal(await evaluate("document.body.classList.contains('dark')"),!before);
 await sleep(10000);
 await stop();await start();
 assert.equal(await evaluate("document.body.classList.contains('dark')"),!before);
 assert.equal(await evaluate("document.querySelector('#sidebar-count').textContent"),'0');
 console.log('PASS external navigation blocked, no remote fetch, native theme retained and archive not persisted');
 await stop();
}finally{
 try{await stop()}catch{if(proc?.exitCode===null)proc.kill()}
 fs.rmSync(synthetic,{force:true});
 try{ps("Set-Clipboard -Value 'synthetic-fixture-cleaned'")}catch{}
}
