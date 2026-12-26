'use strict';
(() => {
const $=id=>document.getElementById(id), enc=new TextEncoder(), dec=new TextDecoder();
const bytes=(...xs)=>Uint8Array.from(xs.flatMap(x=>Array.from(x)));
const utf=s=>{let b=enc.encode(s);return bytes([b.length>>8,b.length&255],b)};
const hex=b=>[...new Uint8Array(b)].map(v=>v.toString(16).padStart(2,'0')).join('');
const b64=b=>btoa(String.fromCharCode(...b));
const un64=s=>Uint8Array.from(atob(s),x=>x.charCodeAt(0));
let id=hex(crypto.getRandomValues(new Uint8Array(12)));
let service='voice',videoPending=false,videoStartToken=0;
const validService=v=>['voice','video','data'].includes(v)?v:'voice';
let key,topic,ws,connected=false,mode,name,joinStart,heartbeat,ping,cleanup,localMic,localCam,held=false,requestTime=0,currentFloor=null,claimTimer,txTimer,claim=null;
let peers=new Map(),seen=new Map(),claims=new Map(),pendingCandidates=new Map(),messageChain=Promise.resolve();
const controls=['leave','mic','priority','camera','hazard','send','speaker','reconnect'];
const status=s=>{$('status').textContent=s;$('linkStatus').textContent=connected?(service==='data'?(peers.size?'Data link ready':'Waiting for rider'):readyCount()?'Voice/video ready':peers.size?'Establishing voice/video…':'Waiting for another rider'):'Not connected';};
const mediaReady=p=>p.pc.connectionState==='connected'||['connected','completed'].includes(p.pc.iceConnectionState);
const readyCount=()=>[...peers.values()].filter(mediaReady).length;
const duplexActive=()=>service!=='data'&&!!privateReturn&&connected&&!pairing&&roomContext?.name?.startsWith('Private call with ');
let duplexMuted=false;
function updateDuplex(){let active=duplexActive();$('duplexPanel').classList.toggle('hidden',!privateReturn);$('groupPtt').classList.toggle('hidden',!!privateReturn||service!=='voice');$('videoPtt').classList.toggle('hidden',!!privateReturn||service!=='video');$('voicePanel').classList.toggle('hidden',service==='data');$('videoPanel').classList.toggle('hidden',service!=='video');$('dataPanel').classList.toggle('hidden',service!=='data');$('duplexMute').disabled=!active||!liveMic();$('duplexMute').textContent=duplexMuted?'Unmute mic':'Mute mic';$('duplexState').textContent=!active?'Connecting private call…':!readyCount()?'Waiting for media link…':service==='video'?'Video call · use camera control':!liveMic()?'Microphone unavailable':duplexMuted?'Microphone muted':'Live · two-way voice';if(active&&localMic&&service==='voice')localMic.enabled=!!readyCount()&&!duplexMuted&&(!document.hidden||$('backgroundVoice').checked);}
const msg=(s,cls='')=>{const x=document.createElement('div');x.className='msg '+cls;x.textContent=s;$('messages').append(x);while($('messages').children.length>80)$('messages').firstChild.remove();$('messages').scrollTop=$('messages').scrollHeight;};
const packet=(head,body)=>{let n=body.length,v=[];do{let k=n%128;n=Math.floor(n/128);v.push(k|(n?128:0))}while(n);return bytes([head],v,body)};
const sendWs=(h,b=[])=>{if(ws?.readyState===WebSocket.OPEN)ws.send(packet(h,b))};
const connectPacket=()=>bytes(utf('MQTT'),[4,2,0,30],utf('tt-'+id));
function controlsOn(on){for(const c of controls)$(c).disabled=!on;$('join').disabled=on;$('mode').disabled=on;$('code').disabled=on;$('name').disabled=on;$('new').disabled=on;$('pinHost').disabled=on;$('pinJoin').disabled=on;$('pin').disabled=on;$('ptt').disabled=!on||!liveMic();$('tapTalk').disabled=!on||!liveMic();actualMediaStatus()}
function liveMic(){return !!localMic&&localMic.readyState!=='ended'}
function renderFloor(){const owner=currentFloor;$('floor').textContent=owner?(owner.id===id?'Your floor · talking':(peers.get(owner.id)?.name||'Rider')+' is talking'):(held?'Requesting floor…':'Floor available');$('ptt').classList.toggle('tx',owner?.id===id&&held);$('ptt').textContent=owner?.id===id&&held?'TALKING':held?'QUEUED':'HOLD TO TALK';$('tapTalk').textContent=held?'Stop talking':'Start talking (tap)';if(localMic)localMic.enabled=service==='voice'&&owner?.id===id&&held&&connected&&!privateReturn;if(localCam&&!privateReturn)localCam.enabled=service==='video'&&owner?.id===id&&held&&connected;$('ptv').textContent=owner?.id===id&&held?'TRANSMITTING VIDEO':held?'REQUESTING':'HOLD FOR VIDEO';$('ptv').classList.toggle('tx',owner?.id===id&&held);updateDuplex();}
function peerList(){ if(connected){let live=readyCount();status(service==='data'?(peers.size+' riders online · Data'):peers.size?live+'/'+peers.size+' peer media connections ready':(mode==='nearby'?'Nearby signaling opened; awaiting peers':'MQTT channel subscribed; awaiting peers'))} $('peerCount').textContent=String(peers.size);$('mediaCount').textContent=service==='data'?'—':String(readyCount());$('connectionBadge').textContent=connected?((service==='data'?peers.size:readyCount())?'● Connected':'● Waiting for rider'):'○ Offline';$('peers').replaceChildren(...[...peers.entries()].map(([pid,p])=>{let d=document.createElement('div');d.className='contact';let info=document.createElement('div');info.className='contactName';info.textContent=p.name+' · '+(service==='data'?'Online':mediaReady(p)?'Ready':'Connecting');if(mode==='online'&&!privateReturn&&service!=='data'){let call=document.createElement('button');call.textContent='Private call';call.className='callButton';call.onclick=()=>invitePrivate(pid,p);d.append(call)}d.append(info);return d}));actualMediaStatus()}
function active(){connected=true;$('setup').open=false;controlsOn(true);updateTitle();renderFloor();autoMedia();$('joinMs').textContent=Math.round(performance.now()-joinStart)+' ms';status(mode==='nearby'?'Nearby signaling opened; awaiting peers':'MQTT channel subscribed; awaiting peers');signal('hello',{name});heartbeat=setInterval(()=>{signal('hello',{name,owner:currentFloor?.id===id?currentFloor:null});for(let [pid,p] of peers){p.pingNonce=hex(crypto.getRandomValues(new Uint8Array(8)));p.pingAt=performance.now();signal('link-ping',{nonce:p.pingNonce},pid)}for(let [pid,p] of peers)if(!mediaReady(p)&&id<pid&&!p.pc.remoteDescription&&p.pc.localDescription){signal('sdp',{description:p.pc.localDescription.toJSON()},pid);for(let c of p.localCandidates||[])signal('ice',{candidate:c},pid)}},4000);cleanup=setInterval(()=>{mediaStats();let now=Date.now();for(let [pid,p] of peers)if(now-p.last>22000)drop(pid);for(let [mid,ts] of seen)if(now-ts>60000)seen.delete(mid);for(let [pid,c] of claims)if(now-c.ts>4000)claims.delete(pid);if(currentFloor&&now-currentFloor.ts>33000){currentFloor=null;renderFloor()}},2000)}
function publish(raw){if(raw.length>11000&&mode==='nearby'){msg('Nearby message too large');return}if(mode==='nearby'){if(window.TrailLan)TrailLan.send(raw);return}sendWs(0x30,bytes(utf(topic),enc.encode(raw)))}
async function signal(type,data={},to=null){if(!connected||!key)return;const sendingKey=key,sendingRoom=id;let body={v:3,id:hex(crypto.getRandomValues(new Uint8Array(10))),from:id,to,ts:Date.now(),type,data};try{let iv=crypto.getRandomValues(new Uint8Array(12)),out=await crypto.subtle.encrypt({name:'AES-GCM',iv},sendingKey,enc.encode(JSON.stringify(body)));if(connected&&key===sendingKey&&id===sendingRoom)publish(JSON.stringify({v:3,iv:b64(iv),enc:b64(new Uint8Array(out))}))}catch(e){msg('Signaling failure: '+e.message)}}
async function incoming(raw){try{if(raw.length>100000)return;let e=JSON.parse(raw);if(e.v!==3||!connected||!key)return;let b=JSON.parse(dec.decode(await crypto.subtle.decrypt({name:'AES-GCM',iv:un64(e.iv)},key,un64(e.enc))));if(b.v!==3||!b.from||b.from===id||b.to&&b.to!==id||seen.has(b.id)||Math.abs(Date.now()-b.ts)>90000)return;seen.set(b.id,Date.now());await handle(b)}catch(_){/* Ignore unauthenticated or malformed packets. */}}
window.TrailTalk={background:()=>{release();if(localCam){localCam.stop();localCam=null;attachTrack('video',null)}},hardwarePress:()=>press(),hardwareRelease:()=>release(),hardwareLabel:(label)=>{$('hardwareStatus').textContent=label},receive:(raw)=>{if(pairing?.transport==='nearby'){try{let m=JSON.parse(raw);if(m.pairTopic===pairing.topic&&m.packet){let p=pairing;p.queue=p.queue.then(()=>pinIncoming(p,JSON.stringify(m.packet))).catch(()=>{});return}}catch(_){}}messageChain=messageChain.then(()=>incoming(raw)).catch(()=>{});},leave,suspend:suspendRoom,resume:resumeRoom};
function mqttFrame(buf){let a=new Uint8Array(buf),i=0;while(i<a.length){let h=a[i++],m=1,n=0,x;do{if(i>=a.length)return;x=a[i++];n+=(x&127)*m;m*=128}while(x&128);let b=a.slice(i,i+n);i+=n;if(b.length!==n)return;switch(h>>4){case 2:if(b.length!==2||b[1]!==0){status('Broker refused connection');leave();return}sendWs(0x82,bytes([0,1],utf(topic),[0]));break;case 9:if(b.length>=3&&b[2]!==128&&!connected)active();else if(!connected){leave();status('Subscription failed')}break;case 3:let k=(b[0]<<8)|b[1];if(dec.decode(b.slice(2,2+k))===topic)window.TrailTalk.receive(dec.decode(b.slice(2+k)));break;}}}
async function join(){if(connected||pairing)return;let code=$('code').value.trim();if(code.length<16){status('Use a private code with at least 16 characters. Generate is safer.');return}id=hex(crypto.getRandomValues(new Uint8Array(12)));mode=$('mode').value;name=$('name').value.trim().slice(0,24)||'Rider';roomContext={name:roomLabel,code,mode,service};joinStart=performance.now();$('join').disabled=true;try{let digest=await crypto.subtle.digest('SHA-256',enc.encode('stormtrail-service-key:'+service+':'+code));key=await crypto.subtle.importKey('raw',digest,'AES-GCM',false,['encrypt','decrypt']);topic='tt-trail-alpha/'+hex(await crypto.subtle.digest('SHA-256',enc.encode('stormtrail-service-topic:'+service+':'+code)));if(mode==='nearby'){if(!window.TrailLan){status('Nearby requires the Android build');$('join').disabled=false;return}let result=TrailLan.start();if(result!=='ok'){status(result);$('join').disabled=false;return}active();return}
status('Opening encrypted signaling session…');ws=new WebSocket('wss://broker.emqx.io:8084/mqtt','mqtt');ws.binaryType='arraybuffer';let thisWs=ws;ws.onopen=()=>{sendWs(0x10,connectPacket());ping=setInterval(()=>sendWs(0xc0),15000)};ws.onmessage=e=>mqttFrame(e.data);ws.onerror=()=>{if(ws===thisWs){leave();status('Relay unavailable. Try nearby mode on a shared network.')}};ws.onclose=()=>{if(ws===thisWs){leave();status('Internet disconnected. Rejoin, or select nearby.')}};setTimeout(()=>{if(ws===thisWs&&!connected){leave();status('Connection timed out. Try nearby mode.')}},9500);
}catch(e){leave();status('Join failed: '+e.message)}}
function drop(pid){let p=peers.get(pid);if(!p)return;clearTimeout(p.reconnectTimer);p.pc?.close();p.audio?.remove();p.video?.remove();p.videoCard?.remove();peers.delete(pid);claims.delete(pid);if(currentFloor?.id===pid){currentFloor=null;renderFloor()}peerList()}
function peer(pid,pname){if(peers.has(pid)){let p=peers.get(pid);p.last=Date.now();if(pname)p.name=pname;return p}
if(peers.size>=5)return null;let pc=new RTCPeerConnection({iceServers:mode==='online'?[{urls:'stun:stun.l.google.com:19302'}]:[],bundlePolicy:'max-bundle'});let p={pc,name:pname||'Rider',last:Date.now(),pending:[]};peers.set(pid,p);
// Only the designated offerer adds transceivers. The answerer binds to the
// transceivers created by the received SDP; pre-creating answerer transceivers
// can leave its outgoing tracks on unnegotiated senders (one-way media).
if(id<pid){
 if(service==='voice')p.audioTx=pc.addTransceiver('audio',{direction:'sendrecv'});
 if(service==='video')p.videoTx=pc.addTransceiver('video',{direction:'sendrecv'});
}
pc.onicecandidate=e=>{if(e.candidate){let c=e.candidate.toJSON();p.localCandidates??=[];if(p.localCandidates.length<32)p.localCandidates.push(c);signal('ice',{candidate:c},pid)}};
pc.onconnectionstatechange=()=>{
 peerList();clearTimeout(p.reconnectTimer);
 if(pc.connectionState==='connected'){p.restarts=0;return}
 if(['disconnected','failed'].includes(pc.connectionState)&&!p.restarts)
   p.reconnectTimer=setTimeout(()=>{if(peers.get(pid)===p&&['disconnected','failed'].includes(pc.connectionState))requestRestart(pid,p)},2500);
};
pc.ontrack=e=>{
 const track=e.track, stream=new MediaStream([track]), isAudio=track.kind==='audio';
 let el=isAudio?p.audio:p.video;
 if(!el){
  el=document.createElement(isAudio?'audio':'video');el.autoplay=true;el.playsInline=true;
  el.volume=1;el.muted=!isAudio;
  if(isAudio){p.audio=el;el.style.display='none';$('video').append(el)}
  else{p.video=el;p.videoCard=document.createElement('div');p.videoLabel=document.createElement('div');p.videoLabel.className='signal';p.videoLabel.textContent=p.name+' · remote camera';p.videoCard.append(p.videoLabel,el);$('video').append(p.videoCard);}
 }
 el.srcObject=stream;
 const playNow=()=>retryPlayback(el,track,isAudio,p);
 el.onloadedmetadata=playNow;el.oncanplay=playNow;track.onunmute=playNow;
 if(!isAudio){track.onmute=()=>{p.videoLabel.textContent=p.name+' · camera waiting'};el.onplaying=()=>{p.videoLabel.textContent=p.name+' · remote video'};}
 playNow();
};
peerList();return p}
function retryPlayback(el,track,isAudio,p){
 if(!el||track?.readyState==='ended'||el.srcObject?.getTracks?.()[0]!==track)return;
 el.play().catch(e=>{
  if(e.name==='AbortError'){
   setTimeout(()=>{if(el.srcObject?.getTracks?.()[0]===track&&track.readyState!=='ended'&&!track.muted)el.play().catch(e2=>{if(e2.name!=='AbortError')msg('Playback: '+e2.name)})},250);
  }else if(e.name==='NotAllowedError')msg('Tap Enable playback on this phone.');
  else msg('Playback: '+e.name);
 });
}
async function mediaStats(){
 let rows=[],rtts=[],signalRtts=[];
 for(const p of peers.values()){
  if(Number.isFinite(p.signalRTT))signalRtts.push(p.signalRTT);
  if(!p.pc.getStats)continue;
  try{let counts={audio:[0,0],video:[0,0]};let reports=await p.pc.getStats();reports.forEach(r=>{
  if(r.type==='candidate-pair'&&r.state==='succeeded'&&r.nominated&&Number.isFinite(r.currentRoundTripTime))rtts.push(r.currentRoundTripTime*1000);let k=r.kind||r.mediaType;if(!counts[k]||r.isRemote)return;
  if(r.type==='outbound-rtp')counts[k][0]+=r.packetsSent||0;
  if(r.type==='inbound-rtp')counts[k][1]+=r.packetsReceived||0;
 });
 rows.push(p.name+' · audio '+counts.audio.join('/')+' · video '+counts.video.join('/'));
 }catch(_){}
 }
 if(service==='data')rtts=signalRtts;$('latency').textContent=rtts.length?Math.round(Math.max(...rtts))+' ms RTT':'— RTT';$('quality').textContent=rtts.length?(Math.max(...rtts)<150?'● Good':Math.max(...rtts)<300?'◐ Fair':'○ Slow'):'○ Unknown';$('mediaStats').textContent=rows.join('\n')||'No peer media yet';
}
async function requestRestart(pid,p){
 if(!connected||!peers.has(pid))return;
 p.restarts=(p.restarts||0)+1;
 if(id<pid)await makeOffer(pid,p,true);else await signal('restart-media',{},pid);
}
async function bindNegotiatedTracks(p,answerer=false){
 if(answerer){
  const tx=p.pc.getTransceivers();
  p.audioTx=tx.find(t=>t.receiver?.track?.kind==='audio'&&!t.stopped);
  p.videoTx=tx.find(t=>t.receiver?.track?.kind==='video'&&!t.stopped);
  for(const t of [p.audioTx,p.videoTx])if(t)t.direction='sendrecv';
 }
 await Promise.all([['audio',p.audioTx,liveMic()?localMic:null],['video',p.videoTx,localCam||null]].map(async ([kind,t,track])=>{
  if(!t)return;try{await t.sender.replaceTrack(track)}catch(e){msg(kind+' attach to '+p.name+' failed: '+e.name)}
 }));
}
async function makeOffer(pid,p,restart=false){if(id>pid||p.makingOffer||(!restart&&p.offered)||(restart&&p.pc.signalingState&&p.pc.signalingState!=='stable'))return;p.makingOffer=true;p.offered=true;if(restart)p.localCandidates=[];try{await bindNegotiatedTracks(p);await p.pc.setLocalDescription(await p.pc.createOffer(restart?{iceRestart:true}:undefined));await signal('sdp',{description:p.pc.localDescription.toJSON()},pid)}catch(e){p.offered=false;msg('Offer failed: '+e.message)}finally{p.makingOffer=false}}
async function handle(b){if(b.type==='bye'){drop(b.from);if(duplexActive()&&!peers.size)await endPrivate();return}let p=peer(b.from,b.data?.name);if(!p)return;p.last=Date.now();switch(b.type){case 'hello':if(!p.responded){p.responded=true;signal('hello',{name},b.from)}if(b.data.owner&&!currentFloor){currentFloor=b.data.owner;renderFloor()}if(service!=='data')await makeOffer(b.from,p);break;
case 'private-invite':case 'private-accept':case 'private-decline':case 'private-cancel':await handlePrivate(b,p);break;
case 'link-ping':if(typeof b.data?.nonce==='string'&&b.data.nonce.length===16)signal('link-pong',{nonce:b.data.nonce},b.from);break;case 'link-pong':if(p.pingNonce&&p.pingNonce===b.data?.nonce){p.signalRTT=performance.now()-p.pingAt;p.pingNonce=null}break;case 'receipt':handleReceipt(b);break;
case 'restart-media':if(id<b.from)await makeOffer(b.from,p,true);break;
case 'sdp':{let d=b.data.description;if(!d)return;if(d.type==='offer'&&p.pc.remoteDescription?.sdp===d.sdp&&p.pc.localDescription){await signal('sdp',{description:p.pc.localDescription.toJSON()},b.from);for(let c of p.localCandidates||[])await signal('ice',{candidate:c},b.from);break}if(d.type==='answer'&&p.pc.remoteDescription?.type==='answer'&&p.pc.remoteDescription.sdp===d.sdp)break;await p.pc.setRemoteDescription(d);for(let c of p.pending.splice(0))await p.pc.addIceCandidate(c).catch(()=>{});if(d.type==='offer'){await bindNegotiatedTracks(p,true);await p.pc.setLocalDescription(await p.pc.createAnswer());await signal('sdp',{description:p.pc.localDescription.toJSON()},b.from)}break}
case 'ice':if(p.pc.remoteDescription)await p.pc.addIceCandidate(b.data.candidate).catch(()=>{});else p.pending.push(b.data.candidate);break;
case 'claim':claims.set(b.from,{id:b.from,ts:b.data.ts,priority:b.data.priority});if(currentFloor?.id===id)signal('floor',currentFloor);break;
case 'floor':{let f={id:b.from,ts:b.data.ts,priority:b.data.priority};if(!currentFloor||compare(f,currentFloor)<0||currentFloor.id===f.id){currentFloor=f;renderFloor()}break}
case 'release':claims.delete(b.from);if(currentFloor?.id===b.from){currentFloor=null;renderFloor();if(held)tryGrant()}break;
case 'message':if(service!=='data')break;msg(p.name+': '+String(b.data.text).slice(0,240));if(b.data.messageId)signal('receipt',{messageId:b.data.messageId},b.from);break;
case 'preset':if(service!=='data')break;msg(p.name+': '+String(b.data.text).slice(0,80),'priority');if(b.data.messageId)signal('receipt',{messageId:b.data.messageId},b.from);break;}
peerList()}
function compare(a,b){return b.priority-a.priority||a.ts-b.ts||a.id.localeCompare(b.id)}
function tryGrant(){if(!held||!connected||(service==='voice'?!liveMic():service==='video'?!localCam:true)||!claim)return;if(currentFloor&&currentFloor.id!==id&&currentFloor.priority>=claim.priority){renderFloor();return}let eligible=[...claims.values()].filter(x=>Date.now()-x.ts<4000);eligible.push(claim);let win=eligible.sort(compare)[0];if(win.id!==id)return;currentFloor=claim;signal('floor',claim);$('floorMs').textContent=Math.round(performance.now()-requestTime)+' ms (local)';renderFloor();clearTimeout(txTimer);txTimer=setTimeout(()=>{release();msg('30-second limit reached')},30000)}
function press(){if(service==='video'){pressVideo();return}if(service!=='voice'||privateReturn)return;if(!liveMic()||!connected||held)return;if(![...peers.values()].some(p=>p.pc.connectionState==='connected'||['connected','completed'].includes(p.pc.iceConnectionState))){micState('No connected rider');return}held=true;requestTime=performance.now();claim={id,ts:Date.now(),priority:Number($('priority').value)};claims.set(id,claim);signal('claim',claim);renderFloor();clearTimeout(claimTimer);claimTimer=setTimeout(tryGrant,350)}
function release(){videoStartToken++;videoPending=false;if(service==='video'&&!privateReturn&&localCam){localCam.stop();localCam=null;$('preview').replaceChildren();camState('Camera off');attachTrack('video',null)}if(!held&&!currentFloor)return;held=false;clearTimeout(claimTimer);clearTimeout(txTimer);claims.delete(id);if(currentFloor?.id===id){currentFloor=null;signal('release')}else signal('release');claim=null;renderFloor()}
let micBusy=false,camBusy=false;
async function attachTrack(kind,track){
 const tasks=[...peers.values()].map(async p=>{
   try{let t=kind==='audio'?p.audioTx:p.videoTx;if(!t)return false;await t.sender.replaceTrack(track);return true}
   catch(e){msg(kind+' attach to '+p.name+' failed: '+e.name);return false}
 });
 const results=await Promise.all(tasks);return results.filter(Boolean).length;
}
function micState(text){$('micState').textContent=text}
function camState(text){$('cameraState').textContent=text}
async function toggleMic(){if(service!=='voice')return;if(micBusy)return;micBusy=true;try{
 if(liveMic()){auto.mic=false;rememberMedia();window.TrailLan?.voiceForeground?.(false);release();localMic.stop();localMic=null;$('mic').textContent='Enable mic';micState('Microphone off');controlsOn(connected);await attachTrack('audio',null)}
 else{
  micState('Opening microphone…');
  let stream;try{stream=await navigator.mediaDevices.getUserMedia({audio:{echoCancellation:true,noiseSuppression:true,channelCount:1},video:false})}catch(e){if(!['NotReadableError','OverconstrainedError','AbortError'].includes(e.name))throw e;micState('Retrying default microphone…');await new Promise(r=>setTimeout(r,250));if(!connected)return;stream=await navigator.mediaDevices.getUserMedia({audio:true,video:false})}
  if(!connected){stream.getTracks().forEach(t=>t.stop());return}
  let track=stream.getAudioTracks()[0];if(!track)throw Error('No audio track');
  localMic=track;track.enabled=false;auto.mic=true;rememberMedia();if(service==='voice'&&$('backgroundVoice').checked)window.TrailLan?.voiceForeground?.(true);
  track.onended=()=>{if(localMic===track){release();localMic=null;$('mic').textContent='Enable mic';micState('Microphone ended; enable again');controlsOn(connected)}};
  $('mic').textContent='Disable mic';micState('Microphone ready; hold Talk');controlsOn(connected);
  let n=await attachTrack('audio',track);if(localMic===track){actualMediaStatus();if(n<peers.size)msg('Mic attached to '+n+'/'+peers.size+' negotiated tracks; connecting peers will attach automatically')}
 }
 }catch(e){if(!liveMic()){localMic=null;$('mic').textContent='Enable mic'}micState(e.name==='NotReadableError'?'Mic busy/unavailable · end other calls and retry':'Mic unavailable: '+e.name+' · check permission');msg('Microphone: '+e.message);controlsOn(connected)}finally{micBusy=false}}
async function toggleCam(){if(service!=='video'||!privateReturn)return;if(camBusy)return;camBusy=true;try{
 if(localCam){auto.camera=false;rememberMedia();localCam.stop();localCam=null;$('preview').replaceChildren();$('camera').textContent='Enable camera';camState('Camera off');await attachTrack('video',null)}
 else{
  if(window.TrailLan?.cameraAllowed&&!TrailLan.cameraAllowed()){camState('Camera unavailable while moving');return}camState('Opening camera…');let stream=await navigator.mediaDevices.getUserMedia({audio:false,video:{width:{ideal:480},height:{ideal:270},frameRate:{ideal:12}}});
  if(!connected){stream.getTracks().forEach(t=>t.stop());return}let track=stream.getVideoTracks()[0];if(!track)throw Error('No camera track');localCam=track;auto.camera=true;rememberMedia();
  const el=document.createElement('video');el.autoplay=true;el.playsInline=true;el.muted=true;el.srcObject=stream;const label=document.createElement('div');label.className='signal';label.textContent='Your camera';$('preview').replaceChildren(label,el);el.play().catch(()=>{});
  $('camera').textContent='Stop camera';camState('Camera active · local preview');
  track.onended=()=>{if(localCam===track){localCam=null;$('preview').replaceChildren();$('camera').textContent='Enable camera';camState('Camera ended; enable again')}};
  let n=await attachTrack('video',track);if(localCam===track){actualMediaStatus();if(n<peers.size)msg('Camera attached to '+n+'/'+peers.size+' negotiated tracks; connecting peers will attach automatically')}
 }
 }catch(e){camState('Camera unavailable: '+e.name);msg('Camera: '+e.message)}finally{camBusy=false}}
async function pressVideo(){
 if(!connected||privateReturn||held||videoPending||!readyCount())return;
 if(window.TrailLan?.cameraAllowed&&!TrailLan.cameraAllowed()){camState('Video only while parked');return}
 const token=++videoStartToken,session=id;videoPending=true;camState('Starting camera…');
 try{
  const stream=await navigator.mediaDevices.getUserMedia({audio:false,video:{width:{ideal:480},height:{ideal:270},frameRate:{ideal:12}}});
  if(token!==videoStartToken||!connected||id!==session||service!=='video'){stream.getTracks().forEach(t=>t.stop());return}
  const track=stream.getVideoTracks()[0];if(!track)throw Error('No camera track');
  localCam=track;track.enabled=false;const el=document.createElement('video');el.autoplay=true;el.playsInline=true;el.muted=true;el.srcObject=stream;$('preview').replaceChildren(el);el.play().catch(()=>{});
  await attachTrack('video',track);if(token!==videoStartToken||!connected||!localCam)return;
  held=true;requestTime=performance.now();claim={id,ts:Date.now(),priority:Number($('priority').value)};claims.set(id,claim);await signal('claim',claim);renderFloor();claimTimer=setTimeout(tryGrant,350);camState('Camera active · hold to send');
 }catch(e){camState('Camera unavailable: '+e.name);release()}finally{if(token===videoStartToken)videoPending=false}
}
function leave(preservePrivate=false){window.TrailLan?.voiceForeground?.(false);if(pairing)pinClose();clearInvitation();if(!preservePrivate)privateReturn=null;duplexMuted=false;release();connected=false;clearInterval(heartbeat);clearInterval(cleanup);clearInterval(ping);let w=ws;ws=null;try{w?.close()}catch(_){};if(window.TrailLan)TrailLan.stop();for(let pid of [...peers.keys()])drop(pid);localMic?.stop();localCam?.stop();localMic=localCam=null;key=null;roomContext=null;claims.clear();seen.clear();sentReceipts.clear();$('receipt').textContent='';currentFloor=null;$('mic').textContent='Enable mic';$('camera').textContent='Enable camera';micState('Microphone not enabled');camState('Camera not enabled');$('preview').replaceChildren();$('code').value='';controlsOn(false);renderFloor();status('Disconnected');$('latency').textContent='— RTT';$('quality').textContent='○ Unknown';$('connectionBadge').textContent='○ Offline';$('setup').open=true;updateTitle();updateDuplex()}
// Device-only talkgroups and targeted, user-accepted calls.
let groupList=[],vaultReady=true,roomContext=null,roomLabel='Talkgroup',privateReturn=null,pendingCall=null,suspendedRoom=null;
let auto={mic:true,camera:false};
try{if(window.TrailLan?.getAutoMedia){auto=JSON.parse(TrailLan.getAutoMedia());}}catch(_){}
const note=s=>$('groupNote').textContent=s;
function rememberMedia(){try{window.TrailLan?.setAutoMedia?.(!!auto.mic,!!auto.camera)}catch(_){}$('autoMic').checked=!!auto.mic;$('autoCamera').checked=!!auto.camera}
$('autoMic').checked=!!auto.mic;$('autoCamera').checked=!!auto.camera;
$('autoMic').onchange=()=>{auto.mic=$('autoMic').checked;rememberMedia();if(connected&&auto.mic&&!liveMic())toggleMic();else if(connected&&!auto.mic&&liveMic())toggleMic()};
$('autoCamera').onchange=()=>{auto.camera=$('autoCamera').checked;rememberMedia();if(connected&&auto.camera&&!localCam)toggleCam();else if(connected&&!auto.camera&&localCam)toggleCam()};
async function autoMedia(){if(!window.TrailLan?.getAutoMedia)return;if(service==='voice'&&auto.mic&&!liveMic())await toggleMic();if(service==='video'&&privateReturn&&connected&&auto.camera&&!localCam)await toggleCam()}
try{if(window.TrailLan?.loadGroups){let raw=JSON.parse(TrailLan.loadGroups());if(!Array.isArray(raw)){vaultReady=false;note('Saved groups unavailable; not overwritten.')}else groupList=raw}}catch(_){vaultReady=false;note('Saved groups unavailable.')}
function renderGroups(){let sel=$('groups'),old=sel.value;let def=document.createElement('option');def.value='';def.textContent='Saved talkgroups';let opts=groupList.map((g,i)=>({g,i})).filter(x=>validService(x.g.service)===service).map(({g,i})=>{let o=document.createElement('option');o.value=groupKey(g);o.textContent=g.name+' · '+(g.mode==='nearby'?'Nearby':'Internet');return o});sel.replaceChildren(def,...opts);sel.value=old}
function writeGroups(next){if(!vaultReady)return false;try{if(window.TrailLan?.saveGroups&&!TrailLan.saveGroups(JSON.stringify(next))){note('Could not save encrypted groups');return false}let prior=groupList;groupList=next;renderGroups();if(!syncWriting)queueGroupChanges(prior,next);return true}catch(_){note('Group save failed');return false}}
function saveNamed(n,code,transport){n=n.trim().slice(0,32);if(!n||code.length<16){note('Enter a group name and join or generate a private room code.');return false}
 let next=groupList.filter(g=>g.name!==n||validService(g.service)!==service);if(next.length>=20){note('Remove an unused group first.');return false}
 if(writeGroups([...next,{name:n,code,mode:transport,service}])){note('Saved '+n);return true}return false}
function selectedGroup(){let idx=$('groups').value;return idx!==''?groupList.find(g=>groupKey(g)===idx):null}
async function switchRoom(g){if(privateReturn){note('Return from the private call first');return}await leaveGracefully();service=validService(g.service);roomLabel=g.name;$('groupName').value=g.name;$('mode').value=g.mode;$('code').value=g.code;join()}
$('editConnect').onclick=()=>{$('setup').open=!$('setup').open;if($('setup').open)$('setup').scrollIntoView?.({block:'start',behavior:'smooth'})};$('shareGroup').onclick=()=>{if(privateReturn){note('Private call keys cannot be shared');return}const g=roomContext||selectedGroup();if(g)copyText(g.code);else note('Join or create a talkgroup first')};$('groupSwitch').onclick=()=>{let g=selectedGroup();if(g)switchRoom(g)};
$('groupCreate').onclick=async()=>{let n=$('groupName').value.trim();if(!n){note('Enter a group name');return}let g={name:n,code:hex(crypto.getRandomValues(new Uint8Array(16))),mode:$('mode').value,service};if(saveNamed(g.name,g.code,g.mode))await switchRoom(g)};
$('groupSave').onclick=()=>{if(privateReturn){note('Private call keys are temporary');return}let g=roomContext||{code:$('code').value.trim(),mode:$('mode').value};if(saveNamed($('groupName').value,g.code,g.mode)){roomLabel=$('groupName').value.trim();if(roomContext)roomContext.name=roomLabel;updateTitle()}};
$('groupDelete').onclick=()=>{let g=selectedGroup();if(g&&writeGroups(groupList.filter(x=>x!==g)))note('Removed '+g.name+' from this device')};
function updateTitle(){for(let t of ['voice','video','data'])$('tab_'+t).classList.toggle('selected',service===t);$('channelTitle').textContent=privateReturn?'Private call':roomContext?.name||'Talkgroups';renderPrivate();updateDuplex()}
function renderPrivate(){let p=pendingCall,active=!!privateReturn;let incoming=p?.kind==='incoming';$('privateBar').classList.toggle('hidden',!p&&!active);$('privateBar').classList.toggle('ringing',!!p);$('privateStatus').textContent=incoming?('Incoming call · '+p.name):p?('Calling '+p.name+'…'):active?(duplexActive()?'Private voice call':'Secure private call setup'):'';$('privateAccept').style.display=incoming?'block':'none';$('privateDecline').style.display=incoming?'block':'none';$('privateEnd').style.display=active||p?.kind==='outgoing'?'block':'none';$('privateEnd').textContent=active?'End call':'Cancel';}
function clearInvitation(){if(pendingCall){clearTimeout(pendingCall.timer);clearInterval(pendingCall.retry)}pendingCall=null;renderPrivate()}
function armInvitation(p){clearInvitation();pendingCall=p;p.timer=setTimeout(()=>{if(pendingCall===p){clearInvitation();msg('Call not answered. Try again.')}},120000);renderPrivate();if(p.kind==='incoming'){try{navigator.vibrate?.([180,120,180])}catch(_){}}}
async function invitePrivate(pid,p){if(!connected||mode!=='online'||pendingCall||privateReturn||!roomContext)return;let call={kind:'outgoing',pid,name:p.name,pin:pinRandom(),inviteId:hex(crypto.getRandomValues(new Uint8Array(12)))};armInvitation(call);const ring=()=>{if(pendingCall===call)signal('private-invite',{pin:call.pin,inviteId:call.inviteId},pid)};ring();call.retry=setInterval(ring,2000)}
async function enterPrivate(call,role){if(!roomContext||privateReturn)return;privateReturn={...roomContext};duplexMuted=false;clearInvitation();await leaveGracefully(true);roomLabel='Private call with '+call.name;$('pin').value=call.pin;$('setup').open=true;updateTitle();await pinStart(role,call.pin,call.inviteId)}
$('privateAccept').onclick=async()=>{let call=pendingCall;if(call?.kind!=='incoming'||call.accepting)return;call.accepting=true;$('privateAccept').disabled=true;try{for(let i=0;i<3;i++){if(pendingCall!==call)return;await signal('private-accept',{inviteId:call.inviteId},call.pid);await new Promise(r=>setTimeout(r,150))}await enterPrivate(call,'guest')}finally{$('privateAccept').disabled=false}};
$('privateDecline').onclick=async()=>{let p=pendingCall;if(p?.kind==='incoming')await signal('private-decline',{inviteId:p.inviteId},p.pid);clearInvitation()};
async function endPrivate(){if(privateReturn){let g=privateReturn;privateReturn=null;await leaveGracefully();service=validService(g.service);roomLabel=g.name;$('mode').value=g.mode;$('code').value=g.code;updateTitle();join()}else{let p=pendingCall;if(p)await signal('private-cancel',{inviteId:p.inviteId},p.pid);clearInvitation()}}
$('privateEnd').onclick=endPrivate;$('duplexMute').onclick=()=>{duplexMuted=!duplexMuted;updateDuplex()};
async function handlePrivate(b,p){let d=b.data||{};
 if(b.type==='private-invite'&&mode==='online'&&!privateReturn&&!pendingCall&&/^\d{4}$/.test(d.pin||'')&&/^[a-f0-9]{24}$/.test(d.inviteId||''))armInvitation({kind:'incoming',pid:b.from,name:p.name,pin:d.pin,inviteId:d.inviteId});
 else if(b.type==='private-accept'&&pendingCall?.kind==='outgoing'&&pendingCall.pid===b.from&&pendingCall.inviteId===d.inviteId)await enterPrivate(pendingCall,'host');
 else if(['private-decline','private-cancel'].includes(b.type)&&pendingCall?.pid===b.from&&pendingCall.inviteId===d.inviteId){clearInvitation();msg(b.type==='private-cancel'?'Call cancelled':'Call declined')}
}
let sentReceipts=new Map();
function publishMessage(type,text){if(service!=='data'||!connected)return;if(window.TrailLan?.cameraAllowed&&!TrailLan.cameraAllowed()){msg('Send status when safely parked');return}let messageId=hex(crypto.getRandomValues(new Uint8Array(12)));sentReceipts.set(messageId,{expected:new Set(peers.keys()),received:new Set()});while(sentReceipts.size>30)sentReceipts.delete(sentReceipts.keys().next().value);$('receipt').textContent=peers.size?'Sent · awaiting receipt':'No peers online';signal(type,{text,messageId});msg('You: '+text,type==='preset'?'priority':'')}
function handleReceipt(b){let r=sentReceipts.get(b.data?.messageId);if(r&&r.expected.has(b.from)){r.received.add(b.from);$('receipt').textContent='Delivered to '+r.received.size+'/'+r.expected.size+' riders'}}
function actualMediaStatus(){$('ptv').disabled=service!=='video'||!connected||!readyCount()||!!privateReturn;let ready=[...peers.values()].filter(p=>p.pc.connectionState==='connected'||['connected','completed'].includes(p.pc.iceConnectionState));let count=ready.length;
 if(liveMic())micState('Mic ready · '+count+' connected rider'+(count===1?'':'s'));
 if(localCam)camState('Camera active · '+count+' connected rider'+(count===1?'':'s'));
 $('ptt').disabled=!connected||!liveMic()||!count;$('tapTalk').disabled=$('ptt').disabled;$('reconnect').disabled=!connected;updateDuplex();
 if(!count&&held)release();
}
async function leaveGracefully(preservePrivate=false){if(connected)await signal('bye');leave(preservePrivate)}
function suspendRoom(){if(connected&&roomContext&&!privateReturn)suspendedRoom={...roomContext};else suspendedRoom=null;leave();}
function resumeRoom(){if(connected&&service==='voice'&&liveMic()&&$('backgroundVoice').checked)window.TrailLan?.voiceForeground?.(true);if(!connected&&!pairing&&suspendedRoom){let g=suspendedRoom;suspendedRoom=null;service=validService(g.service);roomLabel=g.name;$('code').value=g.code;$('mode').value=g.mode;join()}}
// Shared directory, encrypted separately from the live group session.
const directoryUrl='https://stormtrail-group-directory.vercel.app/api/directory';
let directorySession=null,syncWriting=false,syncBusy=false,groupOps=[],syncTimer=null;
const groupKey=g=>validService(g.service)+'|'+g.name+'|'+g.mode;
const syncStatus=t=>$('syncStatus').textContent=t;
try{let x=JSON.parse(TrailLan.loadDirectorySession());if(x?.token&&/^[a-f0-9]{64}$/.test(x.key))directorySession=x}catch(_){}
function queueGroupChanges(before,after){
 if(!directorySession)return;
 const old=new Map(before.map(g=>[groupKey(g),g])),next=new Map(after.map(g=>[groupKey(g),g]));
 for(const [k,g] of old)if(!next.has(k))groupOps.push({key:k,remove:true});
 for(const [k,g] of next)if(!old.has(k)||old.get(k).code!==g.code)groupOps.push({key:k,value:g});
 if(groupOps.length)syncDirectory();
}
async function api(action,params={}){
 const headers={'Content-Type':'application/json'};if(directorySession)headers.Authorization='Bearer '+directorySession.token;
 const response=await fetch(directoryUrl,{method:'POST',headers,body:JSON.stringify({action,...params}),cache:'no-store'});
 const data=await response.json();if(!response.ok){let e=Error(data.error||'Directory unavailable');e.status=response.status;throw e}return data;
}
async function dirKey(){return crypto.subtle.importKey('raw',Uint8Array.from(directorySession.key.match(/../g),s=>parseInt(s,16)),'AES-GCM',false,['encrypt','decrypt'])}
async function openDirectory(envelope){if(!envelope)return[];let raw=await crypto.subtle.decrypt({name:'AES-GCM',iv:un64(envelope.iv)},await dirKey(),un64(envelope.cipher));let list=JSON.parse(dec.decode(raw));if(!Array.isArray(list)||list.length>20||list.some(g=>typeof g.name!=='string'||g.name.length<1||g.name.length>32||typeof g.code!=='string'||g.code.length<16||g.code.length>64||!['online','nearby'].includes(g.mode)||!['voice','video','data'].includes(validService(g.service))))throw Error('Invalid directory');return list}
async function sealDirectory(list){const iv=crypto.getRandomValues(new Uint8Array(12));let data=await crypto.subtle.encrypt({name:'AES-GCM',iv},await dirKey(),enc.encode(JSON.stringify(list)));return {iv:b64(iv),cipher:b64(new Uint8Array(data))}}
async function syncDirectory(mergeLocal=false){
 if(!directorySession||syncBusy)return;syncBusy=true;syncStatus('Syncing…');
 try{
  for(let i=0;i<4;i++){
   let remote=await api('get'),list=await openDirectory(remote.envelope),map=new Map(list.map(g=>[groupKey(g),g])),ops=groupOps.slice();
   if(mergeLocal)for(const g of groupList){if(!map.has(groupKey(g)))map.set(groupKey(g),{...g,service:validService(g.service)})}
   for(const op of ops){if(op.remove)map.delete(op.key);else map.set(op.key,op.value)}
   const next=[...map.values()];if(next.length>20)throw Error('Group limit 20. Remove an unused group first.');
   if(ops.length||mergeLocal&&JSON.stringify(next)!==JSON.stringify(list)){
    try{await api('put',{revision:remote.revision,envelope:await sealDirectory(next)})}catch(e){if(e.status===409)continue;throw e}
   }
   groupOps.splice(0,ops.length);let local=new Map(next.map(g=>[groupKey(g),g]));for(const op of groupOps){if(op.remove)local.delete(op.key);else local.set(op.key,op.value)}syncWriting=true;try{if(!writeGroups([...local.values()]))throw Error('Unable to save groups locally')}finally{syncWriting=false}
   syncStatus('Synced '+new Date().toLocaleTimeString([],{hour:'2-digit',minute:'2-digit'}));if(groupOps.length)setTimeout(()=>syncDirectory(),100);return
  }
  throw Error('Directory changed. Tap Sync now.');
 }catch(e){syncStatus(e.message);if(e.status===401){directorySession=null;window.TrailLan?.saveDirectorySession?.('');$('loginPanel').classList.remove?.('hidden');clearInterval(syncTimer)}}finally{syncBusy=false}
}
$('directoryLogin').onclick=async()=>{let id=$('loginId').value.trim().toUpperCase(),pin=$('loginPin').value;if(!id||!/^\d{4}$/.test(pin)){syncStatus('Enter ID and four-digit PIN');return}try{syncStatus('Signing in…');let r=await api('login',{id,pin});directorySession={token:r.token,key:r.key};$('loginPin').value='';if(!window.TrailLan?.saveDirectorySession?.(JSON.stringify(directorySession))){syncStatus('Session not saved securely. Sign in again next time.')}await syncDirectory(true);clearInterval(syncTimer);syncTimer=setInterval(()=>{if(!document.hidden)syncDirectory()},60000)}catch(e){syncStatus(e.message)}};
$('directorySync').onclick=()=>syncDirectory();
$('directoryLogout').onclick=()=>{directorySession=null;groupOps=[];clearInterval(syncTimer);window.TrailLan?.saveDirectorySession?.('');syncStatus('Signed out · groups stay on this phone')};
if(directorySession){syncDirectory();syncTimer=setInterval(()=>{if(!document.hidden)syncDirectory()},60000)}
$('backgroundVoice').checked=true;$('backgroundVoice').onchange=()=>{if(service==='voice'&&connected&&liveMic())window.TrailLan?.voiceForeground?.($('backgroundVoice').checked)};renderGroups();updateTitle();for(let t of ['voice','video','data'])$('tab_'+t).onclick=async()=>{if(t===service)return;await leaveGracefully();service=t;roomLabel='Talkgroup';$('groups').value='';renderGroups();updateTitle()};$('ptv').onpointerdown=e=>{e.preventDefault();pressVideo();try{$('ptv').setPointerCapture(e.pointerId)}catch(_){}};['pointerup','pointercancel','lostpointercapture'].forEach(n=>$('ptv').addEventListener(n,release));for(let [k,v] of Object.entries({coffee:'Coffee break',fuel:'Fuel stop',puncture:'Puncture',mechanical:'Mechanical trouble',rest:'Rest stop',arrived:'Arrived',regroup:'Regroup',back:'Back on road'}))$('status_'+k).onclick=()=>publishMessage('preset',v);$('theme').onchange=()=>{document.documentElement.dataset.theme=$('theme').value;window.TrailLan?.setTalkTheme?.($('theme').value)};try{$('theme').value=TrailLan.getTalkTheme();document.documentElement.dataset.theme=$('theme').value}catch(_){};$('hardwareAssign').onclick=()=>{if(window.TrailLan?.armHardwareKey){TrailLan.armHardwareKey();$('hardwareStatus').textContent='Press a hardware button now…'}};$('hardwareClear').onclick=()=>{window.TrailLan?.clearHardwareKey?.();$('hardwareStatus').textContent='No hardware button assigned'};try{$('hardwareStatus').textContent=TrailLan.getHardwareKeyLabel()}catch(_){}

async function copyText(value){if(!value){status('Generate or enter a code first');return}try{if(window.TrailLan?.copyCode){TrailLan.copyCode(value);return}await navigator.clipboard.writeText(value);status('Copied')}catch(e){status('Copy unavailable: '+e.name)}}
$('copy').onclick=()=>copyText($('code').value);$('pinCopy').onclick=()=>copyText($('pin').value);
// A 4-digit PIN is a public rendezvous label, never an encryption key.
// Both riders must compare the independently derived safety check in person.
// Only then does an ephemeral ECDH exchange carry a random private room secret.
let pairing=null;
const pstatus=s=>$('pinStatus').textContent=s;
function pinLock(on){
 $('pin').disabled=on||connected;$('pinHost').disabled=on||connected;$('pinJoin').disabled=on||connected;
 $('pinCancel').disabled=!on;$('join').disabled=on||connected;$('new').disabled=on||connected;$('pinConfirm').disabled=true;
}
function pinClose(message='Pairing cancelled'){
 const p=pairing;pairing=null;if(p){if(p.transport==='nearby')window.TrailLan?.stop();clearInterval(p.retry);clearTimeout(p.timeout);try{p.ws?.close()}catch(_){}}
 pinLock(false);pstatus(message);
}
function pinRandom(){let x;do{x=crypto.getRandomValues(new Uint16Array(1))[0]}while(x>=60000);return String(x%10000).padStart(4,'0')}
function pinSend(p,body){if(pairing!==p)return;if(p.transport==='nearby'){window.TrailLan?.send(JSON.stringify({pairTopic:p.topic,packet:{v:1,from:p.id,...body}}));return}if(p.ws?.readyState!==WebSocket.OPEN)return;p.ws.send(packet(0x30,bytes(utf(p.topic),enc.encode(JSON.stringify({v:1,from:p.id,...body})))))}
async function pairKeys(p,remote,remotePub){
 if(p.remote)return p.remote===remote&&p.remotePub===remotePub;
 if(!/^[a-f0-9]{24}$/.test(remote)||typeof remotePub!=='string'||remotePub.length>100)return false;
 let pub=un64(remotePub);if(pub.length!==65||pub[0]!==4)return false;
 const imported=await crypto.subtle.importKey('raw',pub,{name:'ECDH',namedCurve:'P-256'},false,[]);
 const bits=new Uint8Array(await crypto.subtle.deriveBits({name:'ECDH',public:imported},p.keys.privateKey,256));
 const transcript=enc.encode(['StormTrail-pair-v1',p.pin,p.role==='host'?p.id:remote,p.role==='guest'?p.id:remote,p.role==='host'?p.pub:remotePub,p.role==='guest'?p.pub:remotePub].join('|'));
 const transcriptHash=new Uint8Array(await crypto.subtle.digest('SHA-256',transcript));
 const material=await crypto.subtle.importKey('raw',bits,'HKDF',false,['deriveKey','deriveBits']);
 const key=await crypto.subtle.deriveKey({name:'HKDF',hash:'SHA-256',salt:transcriptHash,info:enc.encode('room-transfer')},material,{name:'AES-GCM',length:256},false,['encrypt','decrypt']);
 const check=hex(await crypto.subtle.deriveBits({name:'HKDF',hash:'SHA-256',salt:transcriptHash,info:enc.encode('human-safety-check')},material,32)).toUpperCase();
 if(pairing!==p)return false;p.remote=remote;p.remotePub=remotePub;p.key=key;p.check=check;
 $('setup').open=true;pstatus('Safety check: '+check.slice(0,4)+' '+check.slice(4)+'\nCompare BOTH phone screens in person. Confirm only if identical.');
 $('pinConfirm').disabled=false;$('pinConfirm').scrollIntoView?.({block:'center',behavior:'smooth'});return true;
}
async function pinSeal(p,type,body){const iv=crypto.getRandomValues(new Uint8Array(12));let ciphertext=await crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:enc.encode(type+'|'+p.id+'|'+p.remote)},p.key,enc.encode(JSON.stringify(body)));return{iv:b64(iv),cipher:b64(new Uint8Array(ciphertext))}}
async function pinOpen(p,m){if(m.from!==p.remote||m.to!==p.id||!p.key||!m.iv||!m.cipher)return null;let raw=await crypto.subtle.decrypt({name:'AES-GCM',iv:un64(m.iv),additionalData:enc.encode(m.type+'|'+m.from+'|'+m.to)},p.key,un64(m.cipher));return JSON.parse(dec.decode(raw))}
async function pinSecure(p,type,data){let body=await pinSeal(p,type,data);pinSend(p,{type,to:p.remote,...body})}
async function maybeSendRoom(p){
 if(p.role==='host'&&p.confirmed&&p.guestReady){p.room??=hex(crypto.getRandomValues(new Uint8Array(16)));await pinSecure(p,'room',{room:p.room});pstatus('Safety confirmed. Sending private room key…')}
}
function pinFinish(p,room){if(pairing!==p)return;let transport=p.transport,svc=p.service;pinClose('Paired securely. Joining private channel…');$('mode').value=transport;service=svc;$('code').value=room;join()}
async function pinIncoming(p,raw){
 if(pairing!==p||raw.length>4096)return;
 try{
 const m=JSON.parse(raw);if(m.v!==1||m.from===p.id||m.to&&m.to!==p.id)return;
 if(m.type==='request'&&p.role==='host'){
  if(await pairKeys(p,m.from,m.pub))pinSend(p,{type:'offer',to:m.from,pub:p.pub});return;
 }
 if(m.type==='offer'&&p.role==='guest'){await pairKeys(p,m.from,m.pub);return}
 if(m.type==='ready'&&p.role==='host'){const d=await pinOpen(p,m);if(d?.ready===true){p.guestReady=true;await maybeSendRoom(p)}return}
 if(m.type==='room'&&p.role==='guest'&&p.confirmed){const d=await pinOpen(p,m);if(/^[a-f0-9]{32}$/.test(d?.room||'')){await pinSecure(p,'ack',{ok:true});setTimeout(()=>pinFinish(p,d.room),300)}return}
 if(m.type==='ack'&&p.role==='host'&&p.room){const d=await pinOpen(p,m);if(d?.ok===true)pinFinish(p,p.room)}
 }catch(_){/* Ignore malformed or unauthenticated rendezvous packets. */}
}
function pinRead(p,buf){
 let a=new Uint8Array(buf),i=0;while(i<a.length){let h=a[i++],m=1,n=0,x;do{if(i>=a.length||m>128**3)return;x=a[i++];n+=(x&127)*m;m*=128}while(x&128);let b=a.slice(i,i+n);i+=n;if(b.length!==n)return;
 if(h>>4===2&&b[1]===0)p.ws.send(packet(0x82,bytes([0,1],utf(p.topic),[0])));
 else if(h>>4===9&&b[2]!==128){p.subscribed=true;pstatus(p.role==='host'?'PIN ready. Enter it on second phone.':'Looking for PIN host…');if(p.role==='guest')pinSend(p,{type:'request',pub:p.pub});}
 else if(h>>4===3){let k=(b[0]<<8)|b[1];if(dec.decode(b.slice(2,2+k))===p.topic){p.queue=p.queue.then(()=>pinIncoming(p,dec.decode(b.slice(2+k)))).catch(()=>{})}}
 }
}
async function pinStart(role,forcedPin,inviteId){
 if(connected||pairing)return;let code=forcedPin||(role==='host'?pinRandom():$('pin').value.trim());
 if(!/^\d{4}$/.test(code)){pstatus('Enter exactly four digits');return}
 $('pin').value=code;let p={role,pin:code,id:hex(crypto.getRandomValues(new Uint8Array(12))),transport:$('mode').value,service,topic:'stormtrail/pair/v2/'+service+'/'+(inviteId||code),queue:Promise.resolve()};pairing=p;pinLock(true);
 pstatus('Preparing secure PIN pairing…');
 try{
  p.keys=await crypto.subtle.generateKey({name:'ECDH',namedCurve:'P-256'},false,['deriveBits']);
  p.pub=b64(new Uint8Array(await crypto.subtle.exportKey('raw',p.keys.publicKey)));
  if(pairing!==p)return;if(p.transport==='nearby'){let v=TrailLan.start();if(v!=='ok'){pinClose(v);return}p.subscribed=true;pstatus(p.role==='host'?'Nearby PIN ready':'Looking for nearby host…');p.retry=setInterval(()=>{if(pairing!==p)return;if(p.role==='guest'&&!p.remote)pinSend(p,{type:'request',pub:p.pub});else if(p.role==='guest'&&p.confirmed)pinSecure(p,'ready',{ready:true}).catch(()=>{});else if(p.role==='host'&&p.remote&&!p.confirmed)pinSend(p,{type:'offer',to:p.remote,pub:p.pub});else if(p.role==='host')maybeSendRoom(p).catch(()=>{})},1500);p.timeout=setTimeout(()=>pinClose('Nearby PIN expired'),90000);return}p.ws=new WebSocket('wss://broker.emqx.io:8084/mqtt','mqtt');p.ws.binaryType='arraybuffer';
  p.ws.onopen=()=>p.ws.send(packet(0x10,bytes(utf('MQTT'),[4,2,0,30],utf('tt-pin-'+p.id))));
  p.ws.onmessage=e=>pinRead(p,e.data);p.ws.onerror=()=>{if(pairing===p)pinClose('Pairing relay unavailable; try private code')};p.ws.onclose=()=>{if(pairing===p)pinClose('Pairing disconnected')};
  p.retry=setInterval(()=>{if(pairing!==p||!p.subscribed)return;p.ws.send(packet(0xc0,[]));if(p.role==='guest'&&!p.remote)pinSend(p,{type:'request',pub:p.pub});else if(p.role==='guest'&&p.confirmed)pinSecure(p,'ready',{ready:true}).catch(()=>{});else if(p.role==='host'&&p.remote&&!p.confirmed)pinSend(p,{type:'offer',to:p.remote,pub:p.pub});else if(p.role==='host')maybeSendRoom(p).catch(()=>{})},2000);
  p.timeout=setTimeout(()=>{if(pairing===p)pinClose('PIN expired; create a fresh PIN')},90000);
 }catch(e){if(pairing===p)pinClose('Pairing failed: '+e.name)}
}
$('pinHost').onclick=()=>pinStart('host');$('pinJoin').onclick=()=>pinStart('guest');$('pinCancel').onclick=()=>pinClose();
$('pinConfirm').onclick=async()=>{const p=pairing;if(!p?.key||p.confirmed)return;p.confirmed=true;$('pinConfirm').disabled=true;pstatus('Confirmed. Waiting for the other rider to confirm…');try{if(p.role==='guest')await pinSecure(p,'ready',{ready:true});else await maybeSendRoom(p)}catch(e){pinClose('Pairing confirmation failed: '+e.name)}};

$('new').onclick=()=>{const code=hex(crypto.getRandomValues(new Uint8Array(16)));$('code').type='text';$('code').value=code;status('Share this code privately with your riders.')};$('join').onclick=join;$('leave').onclick=()=>{suspendedRoom=null;leaveGracefully()};$('mic').onclick=toggleMic;$('camera').onclick=toggleCam;$('ptt').onpointerdown=e=>{e.preventDefault();press();try{$('ptt').setPointerCapture(e.pointerId)}catch(_){}};['pointerup','pointercancel','lostpointercapture'].forEach(n=>$('ptt').addEventListener(n,release));$('ptt').addEventListener('contextmenu',e=>e.preventDefault());if(!window.PointerEvent){$('ptt').addEventListener('touchstart',e=>{e.preventDefault();press()},{passive:false});['touchend','touchcancel'].forEach(n=>$('ptt').addEventListener(n,release))} $('tapTalk').onclick=()=>{if(held)release();else press()};$('speaker').onclick=()=>{for(const p of peers.values()){if(p.audio)retryPlayback(p.audio,p.audio.srcObject?.getTracks?.()[0],true,p);if(p.video)retryPlayback(p.video,p.video.srcObject?.getTracks?.()[0],false,p)}};$('reconnect').onclick=async()=>{if(!peers.size&&roomContext){let g={...roomContext},keep=!!privateReturn;await leaveGracefully(keep);service=validService(g.service);roomLabel=g.name;$('code').value=g.code;$('mode').value=g.mode;join();return}for(const [pid,p] of peers)requestRestart(pid,p)};$('ptt').onkeydown=e=>{if(e.key===' '&&!e.repeat){e.preventDefault();press()}};$('ptt').onkeyup=e=>{if(e.key===' '){e.preventDefault();release()}};
$('hazard').onclick=()=>publishMessage('preset','Hazard ahead');$('send').onclick=()=>{let text=$('message').value.trim();if(text){publishMessage('message',text);$('message').value=''}};document.addEventListener('visibilitychange',()=>{if(document.hidden){release();if(localMic&&!duplexActive())localMic.enabled=false}else updateDuplex()});window.addEventListener('pagehide',()=>leave());controlsOn(false);

/* ---- StormTrail 0.5.1: SOS with coordinates, rider position beacons, voice history ---- */
let posTimer=null,lastShared=null,vhRecorder=null,vhChunks=[],vhStart=0,vhMime=null,lastFix=null;
function fix(){try{if(!window.TrailLan||!TrailLan.locationFix)return null;let f=JSON.parse(TrailLan.locationFix()||'null');return f&&Number.isFinite(f.lat)&&Number.isFinite(f.lon)?f:null}catch(_){return null}}
function fmtLL(lat,lon){return lat.toFixed(5)+', '+lon.toFixed(5)}
function distBearing(a,b){const R=6371e3,d=Math.PI/180,p1=a.lat*d,p2=b.lat*d,dp=(b.lat-a.lat)*d,dl=(b.lon-a.lon)*d;let h=Math.sin(dp/2)*Math.sin(dp/2)+Math.cos(p1)*Math.cos(p2)*Math.sin(dl/2)*Math.sin(dl/2);let dist=2*R*Math.asin(Math.min(1,Math.sqrt(h)));let brg=(Math.atan2(Math.sin(dl)*Math.cos(p2),Math.cos(p1)*Math.sin(p2)-Math.sin(p1)*Math.cos(dl))*180/Math.PI+360)%360;return{dist,brg}}
function posLine(p){if(!p||!p.pos||!lastFix)return '';try{let r=distBearing(lastFix,p.pos);return (r.dist<1000?Math.round(r.dist)+' m':(r.dist/1000).toFixed(1)+' km')+' '+(r.dist>=50?['N','NE','E','SE','S','SW','W','NW'][Math.round(r.brg/45)%8]:'at your position')}catch(_){return ''}}
function startPos(){stopPos();let f=lastFix=fix();if(connected&&f&&Date.now()-f.ts<90000)signal('pos',{lat:f.lat,lon:f.lon,acc:f.acc,spd:f.spd,hdg:f.hdg,ts:f.ts});posTimer=setInterval(()=>{if(!connected||document.hidden)return;let fx=lastFix=fix();if(!fx||Date.now()-fx.ts>90000)return;signal('pos',{lat:fx.lat,lon:fx.lon,acc:fx.acc,spd:fx.spd,hdg:fx.hdg,ts:fx.ts})},10000)}
function stopPos(){if(posTimer){clearInterval(posTimer);posTimer=null}}
async function sendSos(){if(!connected){status('Join a channel before sending SOS');return}let f=lastFix=fix();await signal('sos',{text:$('sosText').value,lat:f?f.lat:null,lon:f?f.lon:null,acc:f?f.acc:null,ts:Date.now()});msg('SOS sent'+(f?' with your location':' but no GPS fix - tell the group where you are'),'priority');try{navigator.vibrate([300,150,300])}catch(_){}}
function handleSos(b,p){let d=b.data||{};let where=(Number.isFinite(d.lat)&&Number.isFinite(d.lon))?fmtLL(d.lat,d.lon):null;if(where)lastShared={lat:d.lat,lon:d.lon};msg('\ud83d\udea8 '+p.name+': '+String(d.text||'SOS').slice(0,80)+(where?' \u00b7 at '+where:' \u00b7 no location'),'priority');try{navigator.vibrate([400,200,400])}catch(_){}try{$('sosLast').textContent=p.name+(where?' \u00b7 SOS at '+where:' \u00b7 SOS, no location');if(lastShared)$('sosMap').classList.remove('hidden')}catch(_){}}
function vhStartRec(){try{if(!window.TrailLan||!TrailLan.saveVoiceClip||!localMic||vhRecorder)return;let mimes=['audio/webm;codecs=opus','audio/webm'];vhMime=(window.MediaRecorder&&mimes.find(m=>MediaRecorder.isTypeSupported(m)))||'';vhChunks=[];vhRecorder=new MediaRecorder(new MediaStream([localMic]),vhMime?{mimeType:vhMime}:undefined);vhRecorder.ondataavailable=e=>{if(e.data&&e.data.size)vhChunks.push(e.data)};vhRecorder.onstop=vhSave;vhRecorder.start(1000);vhStart=Date.now()}catch(_){vhRecorder=null}}
async function vhSave(){try{let r=vhRecorder;vhRecorder=null;if(!r||!vhChunks.length||Date.now()-vhStart<600)return;let blob=new Blob(vhChunks,{type:r.mimeType||'audio/webm'});if(blob.size<2000||blob.size>3e6)return;let b64=await new Promise(res=>{let fr=new FileReader();fr.onload=()=>res(String(fr.result).split(',')[1]);fr.onerror=()=>res(null);fr.readAsDataURL(blob)});if(!b64)return;TrailLan.saveVoiceClip('ptt-'+vhStart+'-'+hex(crypto.getRandomValues(new Uint8Array(3)))+'.webm',b64);vhRender()}catch(_){}}
function vhStop(){try{if(vhRecorder&&vhRecorder.state!=='inactive')vhRecorder.stop();else vhRecorder=null}catch(_){vhRecorder=null}}
function vhRender(){try{if(!window.TrailLan||!TrailLan.voiceClips)return;let list=JSON.parse(TrailLan.voiceClips()||'[]');let box=$('vhList');box.replaceChildren(...list.map(c=>{let d=document.createElement('div');d.className='contact';d.style.flexWrap='wrap';let s=document.createElement('div');s.className='contactName';s.textContent=new Date(c.ts).toLocaleString([],{hour:'2-digit',minute:'2-digit',day:'2-digit',month:'short'})+' \u00b7 '+Math.round(c.bytes/1024)+' KB';let play=document.createElement('button');play.textContent='Play';play.className='callButton';play.onclick=()=>vhPlay(c);let del=document.createElement('button');del.textContent='\u2715';del.className='callButton';del.onclick=()=>{try{TrailLan.deleteVoiceClip(c.id)}catch(_){}vhRender()};d.append(s,play,del);return d}));if(!list.length){let p0=document.createElement('p');p0.className='muted';p0.textContent='Nothing recorded yet. Your outgoing group transmissions appear here.';box.append(p0)}}catch(_){}}
async function vhPlay(c){try{let b64=TrailLan.voiceClipData(c.id);if(!b64)return;let raw=Uint8Array.from(atob(b64),x=>x.charCodeAt(0));let a=$('vhAudio');a.src=URL.createObjectURL(new Blob([raw],{type:'audio/webm'}));a.play().catch(()=>{})}catch(_){}}
const _press=press,_release=release,_handle=handle,_active=active,_leave=leave,_peerList=peerList;
press=function(){if(service==='voice'&&!privateReturn&&liveMic())setTimeout(()=>{if(held&&localMic)vhStartRec()},400);_press()};
release=function(){try{vhStop()}catch(_){}_release()};
handle=async function(b){if(b.type==='pos'){let p=peers.get(b.from);if(p&&Number.isFinite(b.data&&b.data.lat)&&Number.isFinite(b.data&&b.data.lon)){p.pos={lat:b.data.lat,lon:b.data.lon,ts:b.data.ts||Date.now()};peerList()}return}if(b.type==='sos'){let p=peers.get(b.from);if(p)handleSos(b,p);return}_handle(b)};
active=function(){_active();if($('shareLoc')&&$('shareLoc').checked)startPos()};
leave=function(p=false){stopPos();try{vhStop()}catch(_){}_leave(p)};
peerList=function(){_peerList();try{let nodes=$('peers').children;let keys=[...peers.keys()];if(nodes.length!==keys.length)return;let i=0;for(const pid of keys){let n=nodes[i++],p=peers.get(pid);if(!n||!p||!p.pos)continue;lastFix=lastFix||fix();n.style.flexWrap='wrap';let wrap=document.createElement('div');wrap.style.cssText='flex-basis:100%;display:flex;align-items:center;gap:8px';let t=document.createElement('span');t.className='signal';t.textContent='\ud83d\udccd '+posLine(p)+(Date.now()-p.pos.ts>120000?' \u00b7 old fix':'');let btn=document.createElement('button');btn.textContent='Map';btn.className='callButton';btn.onclick=()=>{try{TrailLan.openMap(p.pos.lat,p.pos.lon)}catch(_){}};wrap.append(t,btn);n.append(wrap)}}catch(_){}};
$('sosBtn').onclick=sendSos;
$('sosMap').onclick=()=>{if(lastShared){try{TrailLan.openMap(lastShared.lat,lastShared.lon)}catch(_){}}};
$('shareLoc').onchange=()=>{if(connected){if($('shareLoc').checked)startPos();else stopPos()}};
$('vhRefresh').onclick=vhRender;
try{vhRender()}catch(_){}
})();
