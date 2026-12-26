const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const { webcrypto } = require('node:crypto');
const { TextEncoder, TextDecoder } = require('node:util');
const source = fs.readFileSync('app/src/main/assets/trail-talk.js','utf8');
const bus = new Set(), brokers = new Set();
const frame=(h,body)=>{let n=body.length,v=[];do{let k=n%128;n=Math.floor(n/128);v.push(k|(n?128:0))}while(n);return Uint8Array.from([h,...v,...body]).buffer};
class FakeWebSocket {
  static OPEN=1; static dropNextPublish=false;
  constructor(){this.readyState=0;brokers.add(this);setTimeout(()=>{this.readyState=1;this.onopen?.()},10)}
  emit(h,b){setTimeout(()=>{if(this.readyState===1)this.onmessage?.({data:frame(h,b)})},0)}
  send(raw){let a=new Uint8Array(raw),i=1,n=0,m=1,x;do{x=a[i++];n+=(x&127)*m;m*=128}while(x&128);let b=a.slice(i,i+n);let h=a[0]>>4;
    if(h===1)this.emit(0x20,[0,0]);
    else if(h===8){let k=b[2]*256+b[3];this.topic=new TextDecoder().decode(b.slice(4,4+k));this.emit(0x90,[0,1,0])}
    else if(h===3){if(FakeWebSocket.dropNextPublish){FakeWebSocket.dropNextPublish=false;return}let k=b[0]*256+b[1],topic=new TextDecoder().decode(b.slice(2,2+k));for(const other of brokers)if(other.topic===topic)other.emit(0x30,b)}
  }
  close(){this.readyState=3;brokers.delete(this);this.onclose?.()}
}

class FakeNode {
  constructor(){ this.value=''; this.children=[]; this.style={}; this.textContent='';this.classList={toggle(){},remove(){}}; }
  append(...n){this.children.push(...n)}
  replaceChildren(...n){this.children=n;}
  remove(){};
  addEventListener(){}
  setPointerCapture(){if(this.failCapture)throw Error('capture unavailable')}
  play(){this.playCount=(this.playCount||0)+1;if(this.abortOnce){this.abortOnce=false;return Promise.reject(Object.assign(Error("transition"),{name:"AbortError"}))}return Promise.resolve()}
}
class FakePeer {
  static all=[]; static restarts=0;
  constructor(){this.connectionState='new';this.transceivers=[];this.signalingState='stable';FakePeer.all.push(this)}
  addTransceiver(kind){let t={receiver:{track:{kind}},sender:{replaceTrack:async(track)=>{if(kind==='audio'&&track&&FakePeer.failAudio){FakePeer.failAudio=false;throw Error('test attach failure')}t.sent=track}},setCodecPreferences(){}};this.transceivers.push(t);return t}getTransceivers(){return this.transceivers}
  async createOffer(options){if(options?.iceRestart)FakePeer.restarts++;return {type:'offer',sdp:this.transceivers.map(t=>t.receiver.track.kind).join(',')}}
  async createAnswer(){return {type:'answer',sdp:'synthetic'}}
  async setLocalDescription(d){this.localDescription={toJSON:()=>d}}
  async setRemoteDescription(d){this.remoteDescription=d;if(d.type==='offer'&&!this.transceivers.length){for(let kind of d.sdp.split(',').filter(Boolean))this.addTransceiver(kind);this.answerTracks=true}this.connectionState='connected';this.onconnectionstatechange?.()}
  async addIceCandidate(){}
  close(){}
}
class FakeMediaStream {constructor(tracks){this.tracks=tracks}getTracks(){return this.tracks}}
function client(label, code, autoMedia=null) {
  const nodes=new Map(), get=id=>{if(!nodes.has(id))nodes.set(id,new FakeNode());return nodes.get(id)};
  get('peerCount').textContent='0';get('name').value=label;get('mode').value='nearby';get('code').value=code;get('priority').value='0';
  let stored='[]';const native={loadGroups(){return stored},saveGroups(raw){stored=raw;return true},copyCode(value){c.copied=value},start(){bus.add(c);return 'ok'},stop(){bus.delete(c)},send(raw){for(const other of bus){if(other!==c)other.TrailTalk.receive(raw)}}};
  if(autoMedia){native.getAutoMedia=()=>JSON.stringify(autoMedia);native.setAutoMedia=(mic,camera)=>{autoMedia={mic,camera}};native.cameraAllowed=()=>true}
  const c={crypto:webcrypto,TextEncoder,TextDecoder,Uint8Array,Map,Set,btoa,atob,Date,JSON,performance,
    document:{getElementById:get,createElement:()=>new FakeNode(),addEventListener(){},documentElement:{dataset:{}}},
    WebSocket:FakeWebSocket,MediaStream:FakeMediaStream,RTCPeerConnection:FakePeer,RTCRtpSender:{getCapabilities:()=>({codecs:[]})},
    TrailLan:native,setTimeout,clearTimeout,setInterval,clearInterval,
    addEventListener(){},navigator:{mediaDevices:{getUserMedia:async(opts)=>{if(c.failFirstMic&&opts.audio!==true){c.failFirstMic=false;throw Object.assign(Error('audio source'),{name:'NotReadableError'})}const tr={enabled:false,readyState:'live',stop(){this.readyState='ended'}};return {getAudioTracks:()=>[tr],getVideoTracks:()=>[tr],getTracks:()=>[tr]}}}}};
  c.window=c;vm.createContext(c);vm.runInContext(source,c);
  return {c,get,join:()=>get('join').onclick(),leave:()=>c.TrailTalk.leave()};
}
const wait=ms=>new Promise(r=>setTimeout(r,ms));
async function until(test,ms=8000){const end=Date.now()+ms;while(!test()&&Date.now()<end)await wait(100);assert(test(),'Timed out waiting for expected state')}
(async()=>{
 const a=client('Rider A','same-strong-code-123456',{mic:true,camera:false}),b=client('Rider B','same-strong-code-123456',{mic:true,camera:false}),u=client('Data rider','same-strong-code-123456');
 const setRoom=async(c,t,code,mode='nearby')=>{await c.get('tab_'+t).onclick();c.get('mode').value=mode;c.get('code').value=code;await c.join()};
 const ready=(c)=>c.get('status').textContent.includes('1/1 peer media');
 try{
 await a.join();await b.join();await setRoom(u,'data','same-strong-code-123456');
 await until(()=>ready(a)&&ready(b));assert.equal(u.get('peerCount').textContent,'0');
 await until(()=>a.get('mic').textContent==='Disable mic');a.c.TrailTalk.hardwarePress();await until(()=>a.get('ptt').textContent==='TALKING');a.c.TrailTalk.hardwareRelease();assert.equal(a.get('ptt').textContent,'HOLD TO TALK');
 assert(FakePeer.all.every(p=>p.transceivers.every(t=>t.receiver.track.kind==='audio')),'Voice created video transceiver');
 console.log('PASS: voice-only group and service isolation, hardware PTT');
 let same='video-room-1234567890';await setRoom(a,'video',same);await setRoom(b,'video',same);await until(()=>ready(a)&&ready(b));
 assert.equal(a.get('cameraState').textContent,'Camera not enabled');
 a.get('ptv').onpointerdown({preventDefault(){},pointerId:1});await until(()=>a.get('ptv').textContent==='TRANSMITTING VIDEO');a.c.TrailTalk.hardwareRelease();assert.equal(a.get('cameraState').textContent,'Camera off');
 console.log('PASS: separate video group, explicit video floor and camera release');
 await setRoom(a,'data','data-room-1234567890');await setRoom(b,'data','data-room-1234567890');
 await until(()=>a.get('peerCount').textContent==='1'&&b.get('peerCount').textContent==='1');
 a.get('status_coffee').onclick();await until(()=>b.get('messages').children.some(x=>x.textContent.includes('Coffee break')));await until(()=>a.get('receipt').textContent==='Delivered to 1/1 riders');
 console.log('PASS: MCData-only room, preset and delivery receipt');
 }finally{a.leave();b.leave();u.leave()}
 for(let mode of ['nearby','online']){
 const host=client('PIN Host',''),guest=client('PIN Guest','');try{
 host.get('mode').value=mode;guest.get('mode').value=mode;
 await host.get('pinHost').onclick();let pin=host.get('pin').value;assert(/^\d{4}$/.test(pin));guest.get('pin').value=pin;await guest.get('pinJoin').onclick();
 await until(()=>host.get('pinStatus').textContent.startsWith('Safety check:')&&guest.get('pinStatus').textContent.startsWith('Safety check:'));
 assert.equal(host.get('pinStatus').textContent,guest.get('pinStatus').textContent);await host.get('pinConfirm').onclick();await guest.get('pinConfirm').onclick();
 await until(()=>host.get('peerCount').textContent==='1'&&guest.get('peerCount').textContent==='1');assert.equal(host.get('code').value,guest.get('code').value);assert.notEqual(host.get('code').value,pin);assert.equal(host.get('mode').value,mode);
 console.log('PASS: '+mode+' 4-digit pairing transfers separate random room secret');
 if(mode==='online'){
  const groupCode=host.get('code').value;host.get('groupName').value='Adventure';host.get('groupSave').onclick();await host.get('shareGroup').onclick();assert.equal(host.c.copied,groupCode);
  let button=host.get('peers').children[0].children[0];assert.equal(button.textContent,'Private call');await button.onclick();await until(()=>guest.get('privateStatus').textContent.includes('Incoming call'));await guest.get('privateAccept').onclick();
  await until(()=>host.get('pinStatus').textContent.startsWith('Safety check:')&&guest.get('pinStatus').textContent.startsWith('Safety check:'));assert.equal(host.get('pinStatus').textContent,guest.get('pinStatus').textContent);await host.get('pinConfirm').onclick();await guest.get('pinConfirm').onclick();await until(()=>ready(host)&&ready(guest));await host.get('mic').onclick();await guest.get('mic').onclick();await until(()=>host.get('duplexState').textContent.includes('two-way voice')&&guest.get('duplexState').textContent.includes('two-way voice'));host.get('duplexMute').onclick();assert.equal(host.get('duplexState').textContent,'Microphone muted');await host.get('privateEnd').onclick();await until(()=>ready(host)&&ready(guest));assert.equal(host.get('code').value,groupCode);assert.equal(guest.get('code').value,groupCode);console.log('PASS: private duplex voice, mute and return to group');
 }
 }finally{host.leave();guest.leave()}
 }
 const d1=client('Directory 1',''),d2=client('Directory 2','');let state={revision:0,envelope:null};const request=async(url,opts)=>{let b=JSON.parse(opts.body),data,status=200;if(b.action==='login')data={token:'synthetic-token',key:'ab'.repeat(32)};else if(b.action==='get')data={...state};else if(b.action==='put'){if(b.revision!==state.revision){status=409;data={error:'conflict'}}else{state={revision:state.revision+1,envelope:b.envelope};data={revision:state.revision}}}return {ok:status===200,status,json:async()=>data}};
 try{for(const d of [d1,d2]){d.c.fetch=request;d.c.TrailLan.saveDirectorySession=()=>true;d.get('loginId').value='ST-TEST';d.get('loginPin').value='1234';await d.get('directoryLogin').onclick()}
 d1.get('groupName').value='Weekend voice';await d1.get('groupCreate').onclick();await until(()=>state.revision===1);await d2.get('directorySync').onclick();assert(d2.get('groups').children.some(x=>x.textContent.includes('Weekend voice')));
 await d1.get('tab_video').onclick();d1.get('groupName').value='Weekend video';await d1.get('groupCreate').onclick();await until(()=>state.revision>=2);await d2.get('tab_video').onclick();await d2.get('directorySync').onclick();assert(d2.get('groups').children.some(x=>x.textContent.includes('Weekend video')));assert(!d2.get('groups').children.some(x=>x.textContent.includes('Weekend voice')));
 console.log('PASS: client directory login, encrypted shared group sync and service-filtered lists');
 }finally{for(const d of [d1,d2]){d.get('directoryLogout').onclick();d.leave()}}
})().catch(e=>{console.error(e);process.exitCode=1});
