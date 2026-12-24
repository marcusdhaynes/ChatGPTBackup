// Same held EXE, entirely generated archive/attachments. Disposable Windows runner only.
import fs from 'node:fs';
import path from 'node:path';
import {spawn,execFileSync} from 'node:child_process';
import {deflateSync,deflateRawSync} from 'node:zlib';
import assert from 'node:assert/strict';
const exe=process.argv[2],dir=process.argv[3],origin='https://chatgptbackup.factory.invalid',home=origin+'/index.html',port=9237;
const root=path.join(dir,'synthetic-zip-qualification');fs.mkdirSync(root,{recursive:true});
const zip=path.join(root,'fixture-export.zip'),savePath=path.join(root,'saved-fixture.bin');
const textBytes=Buffer.from('Synthetic local text attachment. No real archive.\n','utf8');
const binaryBytes=Buffer.from([0,1,2,3,0x41,0x42,0x43,0x7f,0x80,0xff]);
function crc32(b){let c=0xffffffff;for(const x of b){c^=x;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0)}return (c^0xffffffff)>>>0}
function chunk(type,data){const t=Buffer.from(type),n=Buffer.alloc(4),crc=Buffer.alloc(4);n.writeUInt32BE(data.length);crc.writeUInt32BE(crc32(Buffer.concat([t,data])));return Buffer.concat([n,t,data,crc])}
const ihdr=Buffer.alloc(13);ihdr.writeUInt32BE(2);ihdr.writeUInt32BE(1,4);ihdr[8]=8;ihdr[9]=6;
const imageBytes=Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',ihdr),chunk('IDAT',deflateSync(Buffer.from([0,255,0,0,255,0,255,0,255]))),chunk('IEND',Buffer.alloc(0))]);
const record={conversation_id:'synthetic-zip-branch',title:'Synthetic ZIP branch and attachments',current_node:'active',mapping:{
 root:{id:'root',parent:null,children:['active','alternative'],message:{author:{role:'user'},content:{parts:['Synthetic ZIP root.',{content_type:'image_asset_pointer',asset_pointer:'file-service://fixture-image.png',file_name:'fixture-image.png'},{content_type:'file',asset_pointer:'file-service://fixture-text.txt',file_name:'fixture-text.txt'},{content_type:'file',asset_pointer:'file-service://fixture-bytes.bin',file_name:'fixture-bytes.bin'}]}}},
 active:{id:'active',parent:'root',children:[],message:{author:{role:'assistant'},content:{parts:['Synthetic active reply.']}}},
 alternative:{id:'alternative',parent:'root',children:[],message:{author:{role:'assistant'},content:{parts:['Synthetic alternative reply.']}}}
}};
function makeZip(entries){
 const local=[],central=[];let offset=0;
 for(const [name,payload] of entries){const n=Buffer.from(name),z=deflateRawSync(payload),crc=crc32(payload),l=Buffer.alloc(30),c=Buffer.alloc(46);
  l.writeUInt32LE(0x04034b50);l.writeUInt16LE(20,4);l.writeUInt16LE(8,8);l.writeUInt32LE(crc,14);l.writeUInt32LE(z.length,18);l.writeUInt32LE(payload.length,22);l.writeUInt16LE(n.length,26);
  c.writeUInt32LE(0x02014b50);c.writeUInt16LE(20,4);c.writeUInt16LE(20,6);c.writeUInt16LE(8,10);c.writeUInt32LE(crc,16);c.writeUInt32LE(z.length,20);c.writeUInt32LE(payload.length,24);c.writeUInt16LE(n.length,28);c.writeUInt32LE(offset,42);
  local.push(l,n,z);central.push(c,n);offset+=l.length+n.length+z.length;
 }
 const centralBytes=Buffer.concat(central),end=Buffer.alloc(22);end.writeUInt32LE(0x06054b50);end.writeUInt16LE(entries.length,8);end.writeUInt16LE(entries.length,10);end.writeUInt32LE(centralBytes.length,12);end.writeUInt32LE(offset,16);
 return Buffer.concat([...local,centralBytes,end]);
}
fs.writeFileSync(zip,makeZip([['conversations.json',Buffer.from(JSON.stringify([record]))],['fixture-image.png',imageBytes],['fixture-text.txt',textBytes],['fixture-bytes.bin',binaryBytes]]));
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
function ps(s){return execFileSync('powershell.exe',['-NoProfile','-NonInteractive','-Command',s],{encoding:'utf8',timeout:25000}).trim()}
async function until(fn,desc,limit=45){for(let i=0;i<limit;i++){try{const v=await fn();if(v)return v}catch{}await sleep(500)}throw Error(desc)}
let proc,main,children=[];
async function targets(){return (await(await fetch('http://127.0.0.1:'+port+'/json/list',{signal:AbortSignal.timeout(1000)})).json())}
async function connect(target){
 const sock=new WebSocket(target.webSocketDebuggerUrl);let n=0;const wait=new Map();
 await new Promise((resolve,reject)=>{const t=setTimeout(()=>reject(Error('CDP open timeout')),5000);sock.addEventListener('open',()=>{clearTimeout(t);resolve()},{once:true});sock.addEventListener('error',()=>{clearTimeout(t);reject(Error('CDP connection failed'))},{once:true})});
 sock.addEventListener('message',e=>{let m=JSON.parse(e.data);let p=wait.get(m.id);if(p){wait.delete(m.id);m.error?p.reject(Error(m.error.message)):p.resolve(m.result)}});
 const call=(method,params={})=>{const id=++n;return new Promise((resolve,reject)=>{const timer=setTimeout(()=>{wait.delete(id);reject(Error(method+' timeout'))},10000);wait.set(id,{resolve:r=>{clearTimeout(timer);resolve(r)},reject:e=>{clearTimeout(timer);reject(e)}});sock.send(JSON.stringify({id,method,params}))})};
 const ev=async expression=>{const r=await call('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});assert.ok(!r.exceptionDetails,'Synthetic fixture JavaScript exception');return r.result.value};
 return {target,call,ev,close:()=>sock.close()};
}
async function click(c,selector){const b=await c.ev("(()=>{const e=document.querySelector("+JSON.stringify(selector)+");if(!e)return null;e.scrollIntoView({block:'center'});const b=e.getBoundingClientRect();return {x:b.x+b.width/2,y:b.y+b.height/2}})()");assert.ok(b&&b.x>0&&b.y>0,'missing visible target '+selector);await c.call('Input.dispatchMouseEvent',{type:'mousePressed',x:b.x,y:b.y,button:'left',clickCount:1});await c.call('Input.dispatchMouseEvent',{type:'mouseReleased',x:b.x,y:b.y,button:'left',clickCount:1})}
function clipboard(){return Buffer.from(ps("[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes((Get-Clipboard -Raw)))"),'base64').toString('utf8')}
async function copyExpected(expected){ps("Set-Clipboard -Value 'synthetic-before-copy'");await click(main,'#copy-chat');await until(()=>{const a=clipboard();return a===expected||a===expected.replace(/\n/g,'\r\n')},'exact ZIP clipboard bytes')}
async function popup(selector){
 const existing=new Set((await targets()).map(t=>t.id));
 await click(main,selector);
 const t=await until(async()=>{const ts=await targets();return ts.find(t=>!existing.has(t.id)&&t.url.startsWith('blob:'+origin+'/'))},'local blob preview window not opened');
 let c=await connect(t);children.push(c);return c;
}
function closePreview(){
 const script=`Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes; $root=[Windows.Automation.AutomationElement]::RootElement; $pc=[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::ProcessIdProperty,${proc.pid}); $wins=$root.FindAll([Windows.Automation.TreeScope]::Children,$pc); $nc=[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::NameProperty,'Local archive attachment'); foreach($w in $wins){foreach($child in $w.FindAll([Windows.Automation.TreeScope]::Descendants,$nc)){if($child.Current.ProcessId -eq ${proc.pid}){try{($child.GetCurrentPattern([Windows.Automation.WindowPattern]::Pattern)).Close()}catch{}}}}`;
 ps(script);
}
function inspectWindows(){
 const script=`Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes; $root=[Windows.Automation.AutomationElement]::RootElement; $pc=[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::ProcessIdProperty,${proc.pid}); $wins=$root.FindAll([Windows.Automation.TreeScope]::Children,$pc); foreach($w in $wins){Write-Output ('WINDOW '+$w.Current.Name+' class='+$w.Current.ClassName+' id='+$w.Current.AutomationId); if($w.Current.ControlType.ProgrammaticName -eq 'ControlType.Window'){foreach($n in $w.FindAll([Windows.Automation.TreeScope]::Descendants,[Windows.Automation.Condition]::TrueCondition)){if($n.Current.ControlType.ProgrammaticName -in @('ControlType.Edit','ControlType.Button','ControlType.ComboBox','ControlType.Window')){Write-Output ($n.Current.ControlType.ProgrammaticName+' name='+$n.Current.Name+' id='+$n.Current.AutomationId+' class='+$n.Current.ClassName)}}}}`;
 try{console.log('Native UI diagnostic (synthetic fixture only)',ps(script).slice(0,5000))}catch(e){console.log('Native UI diagnostics failed',e.message.slice(0,200))}
}
function saveDialog(){
 const literal=savePath.replace(/'/g,"''");
 const script=`Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes,System.Windows.Forms; $root=[Windows.Automation.AutomationElement]::RootElement; $pc=[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::ProcessIdProperty,${proc.pid}); $wins=$root.FindAll([Windows.Automation.TreeScope]::Children,$pc); $nc=[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::NameProperty,'Save As'); $d=$null; foreach($w in $wins){$d=$w.FindFirst([Windows.Automation.TreeScope]::Descendants,$nc); if($d){break}}; if(-not $d -or $d.Current.ProcessId -ne ${proc.pid} -or $d.Current.ClassName -ne '#32770'){exit 2}; $id=[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::AutomationIdProperty,'1001'); $e=$d.FindFirst([Windows.Automation.TreeScope]::Descendants,$id); $filled=$false; if($e){try{($e.GetCurrentPattern([Windows.Automation.ValuePattern]::Pattern)).SetValue('${literal}'); $filled=$true}catch{}}; if(-not $filled){$d.SetFocus(); Add-Type 'using System;using System.Runtime.InteropServices;public static class WinCheck { [DllImport("user32.dll")]public static extern IntPtr GetForegroundWindow(); }'; if([WinCheck]::GetForegroundWindow().ToInt64() -ne $d.Current.NativeWindowHandle){exit 3}; Set-Clipboard -Value '${literal}'; [Windows.Forms.SendKeys]::SendWait('%n'); [Windows.Forms.SendKeys]::SendWait('^a'); [Windows.Forms.SendKeys]::SendWait('^v'); Start-Sleep -Milliseconds 300}; $b=$d.FindFirst([Windows.Automation.TreeScope]::Descendants,[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::NameProperty,'Save')); if(-not $b){$b=$d.FindFirst([Windows.Automation.TreeScope]::Descendants,[Windows.Automation.PropertyCondition]::new([Windows.Automation.AutomationElement]::AutomationIdProperty,'1'))}; if($b){try{($b.GetCurrentPattern([Windows.Automation.InvokePattern]::Pattern)).Invoke()}catch{[Windows.Forms.SendKeys]::SendWait('{ENTER}')}}else{[Windows.Forms.SendKeys]::SendWait('{ENTER}')}; 'SAVE_AS_INVOKED'`;
 try{return ps(script).includes('SAVE_AS_INVOKED')}catch{return false}
}
try{
 proc=spawn(exe,[],{cwd:path.dirname(exe),stdio:'ignore',env:{...process.env,WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS:'--remote-debugging-port='+port+' --remote-debugging-address=127.0.0.1'}});
 await until(()=>ps("(Get-Process -Id "+proc.pid+" -ErrorAction SilentlyContinue).MainWindowTitle").includes('ChatGPTBackup'),'exact executable window');
 const t=await until(async()=>{const ts=await targets();return ts.find(t=>t.url===home&&t.type==='page')},'actual factory WebView');
 main=await connect(t);await until(()=>main.ev("document.readyState==='complete' && !!document.querySelector('#file-input')"),'factory ready');
 const dom=await main.call('DOM.getDocument',{depth:1}),node=await main.call('DOM.querySelector',{nodeId:dom.root.nodeId,selector:'#file-input'});assert.ok(node.nodeId);
 await main.call('DOM.setFileInputFiles',{nodeId:node.nodeId,files:[zip]});
 await until(()=>main.ev("!document.querySelector('#library').hidden && document.querySelectorAll('.result-card').length===1"),'actual ZIP import');
 await main.ev("document.querySelector('#search').value='Synthetic ZIP root';document.querySelector('#search').dispatchEvent(new Event('input',{bubbles:true}))");
 await until(()=>main.ev("document.querySelector('.result-card')?.textContent.includes('Synthetic ZIP branch and attachments')"),'ZIP search');
 await click(main,'.result-card');
 await until(()=>main.ev("document.querySelector('#message-list').textContent.includes('Synthetic active reply.') && !document.querySelector('#message-list').textContent.includes('Synthetic alternative reply.')"),'active branch');
 const prefix='Synthetic ZIP branch and attachments\n\n[user]\nSynthetic ZIP root.\n[IMAGE fixture-image.png — available]\n[FILE fixture-text.txt — available]\n[FILE fixture-bytes.bin — available]\n\n[assistant]\nSynthetic active reply.\n\n';
 await copyExpected(prefix);
 await click(main,'#all-branches');
 await until(()=>main.ev("document.querySelector('#message-list').textContent.includes('Synthetic alternative reply.')"),'alternate branch');
 await copyExpected(prefix+'[assistant]\nSynthetic alternative reply.\n\n');
 await click(main,'#all-branches');
 await until(()=>main.ev("!document.querySelector('#message-list').textContent.includes('Synthetic alternative reply.')"),'active branch restored');
 console.log('PASS exact native ZIP import, search, active/alternate branch switching and exact clipboard text');
 const imgCheck="(()=>{const i=document.querySelector('.attachment-image');if(!i||i.naturalWidth!==2||i.naturalHeight!==1)return false;const c=document.createElement('canvas');c.width=2;c.height=1;const x=c.getContext('2d');x.drawImage(i,0,0);return Array.from(x.getImageData(0,0,2,1).data).join(',')==='255,0,0,255,0,255,0,255'})()";
 await until(()=>main.ev(imgCheck),'local ZIP image inline exact pixels');
 console.log('PASS generated ZIP image decoded inline, exact color pixels');
 let textChild=await popup('button[aria-label="Open file: fixture-text.txt"]');
 await until(async()=>{const a=await textChild.ev('document.body?.innerText');return a===textBytes.toString('utf8')||a?.trimEnd()===textBytes.toString('utf8').trimEnd()},'local text popup exact text');
 textChild.close();closePreview();await sleep(1000);
 console.log('PASS real native local blob text preview bytes');
 let imageChild=await popup('.attachment-image');
 await until(()=>imageChild.ev("(()=>{const i=document.querySelector('img');return !!i&&i.naturalWidth===2&&i.naturalHeight===1})()"),'local image popup rendered');
 imageChild.close();closePreview();await sleep(1000);
 console.log('PASS real native local blob image preview');
 // Binary MIME is a harmless local blob, triggers real native Save As. Use only this test dir.
 await click(main,'button[aria-label="Open file: fixture-bytes.bin"]');
 try{await until(()=>saveDialog(),'native local blob Save As dialog')}catch(e){inspectWindows();throw e}
 await until(()=>fs.existsSync(savePath)&&fs.statSync(savePath).size===binaryBytes.length,'local save written');
 assert.deepEqual(fs.readFileSync(savePath),binaryBytes);
 console.log('PASS native Save As exact binary attachment bytes');
}catch(e){
 try{console.log('Synthetic fixture diagnostic',JSON.stringify(await main?.ev("({chat:document.querySelector('#chat-title')?.textContent, visible:document.querySelector('#message-list')?.innerText,toast:document.querySelector('#toast')?.textContent})")),JSON.stringify((await targets()).map(t=>({type:t.type,url:t.url.startsWith('blob:')?'local-blob':t.url}))))}catch{}
 throw e;
}finally{
 for(const c of children)try{c.close()}catch{}
 try{main?.close()}catch{}
 if(proc?.exitCode===null){try{closePreview();ps("$p=Get-Process -Id "+proc.pid+" -ErrorAction SilentlyContinue; if($p){$null=$p.CloseMainWindow()}");await until(()=>proc.exitCode!==null,'close native app',20)}catch{proc.kill()}}
 try{ps("Set-Clipboard -Value 'synthetic-fixture-cleaned'")}catch{}
 fs.rmSync(root,{recursive:true,force:true});
}
