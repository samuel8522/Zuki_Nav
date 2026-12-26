import { createHmac, randomBytes, timingSafeEqual } from 'node:crypto';
import { get, put } from '@vercel/blob';

const origin='https://talk.throttletrail.invalid';
const env=()=>({id:process.env.ST_LOGIN_ID,hash:process.env.ST_PIN_HASH,secret:process.env.ST_SESSION_SECRET});
const hmac=(secret,value)=>createHmac('sha256',secret).update(value).digest('hex');
const equal=(a,b)=>{const x=Buffer.from(String(a||'')),y=Buffer.from(String(b||''));return x.length===y.length&&timingSafeEqual(x,y)};
const json=(res,status,obj)=>res.status(status).json(obj);
const privateFile=(name)=>'stormtrail/v1/'+name+'.json';
async function read(name) {
 const r=await get(privateFile(name),{access:'private',useCache:false});
 if(!r)return null;
 if(r.statusCode!==200)throw new Error('storage read');
 const data=JSON.parse(await new Response(r.stream).text());
 return {data,etag:r.blob.etag};
}
async function write(name,data,old) {
 try {
  await put(privateFile(name),JSON.stringify(data),{access:'private',addRandomSuffix:false,contentType:'application/json',...(old?{allowOverwrite:true,ifMatch:old.etag}:{allowOverwrite:false})});
  return true;
 }catch(e){if(e?.name==='BlobPreconditionFailedError'||/already exists|precondition/i.test(e?.message||''))return false;throw e}
}
function token(secret,id){const payload=Buffer.from(JSON.stringify({id,exp:Date.now()+30*86400000,nonce:randomBytes(16).toString('hex')})).toString('base64url');return payload+'.'+hmac(secret,'session:'+payload)}
function authorize(secret,id,header){const t=String(header||'').replace(/^Bearer /,'');const [p,s,...extra]=t.split('.');if(extra.length||!p||!s||!equal(s,hmac(secret,'session:'+p)))return false;try{const v=JSON.parse(Buffer.from(p,'base64url').toString('utf8'));return v.id===id&&v.exp>Date.now()}catch{return false}}
function validCipher(v){return v&&typeof v.iv==='string'&&/^[A-Za-z0-9+/]{16}$/.test(v.iv)&&typeof v.cipher==='string'&&v.cipher.length>=24&&v.cipher.length<=36000&&/^[A-Za-z0-9+/]+={0,2}$/.test(v.cipher)}
// Serialize unsuccessful login attempts using private storage CAS. Fail closed
// when storage is unavailable. Random assigned workspace ID is not guessable.
async function attempt(pin,config){
 for(let i=0;i<5;i++){
  const now=Date.now(),old=await read('login-attempts'),previous=old?.data;
  const state=previous&&now-previous.start<900000?previous:{start:now,count:0};
  if(state.count>=5)return 'locked';
  const ok=equal(hmac(config.secret,'pin:'+config.id+':'+pin),config.hash);
  const next=ok?{start:now,count:0}:{start:state.start,count:state.count+1};
  if(await write('login-attempts',next,old))return ok?'ok':'wrong';
 }
 return 'busy';
}
export default async function handler(req,res){
 res.setHeader('Cache-Control','no-store');res.setHeader('Vary','Origin');
 if(req.headers.origin===origin)res.setHeader('Access-Control-Allow-Origin',origin);
 res.setHeader('Access-Control-Allow-Methods','POST, OPTIONS');
 res.setHeader('Access-Control-Allow-Headers','Content-Type, Authorization');
 if(req.method==='OPTIONS')return res.status(204).end();
 if(req.method!=='POST')return json(res,405,{error:'POST required'});
 const c=env();if(!c.id||!c.hash||!c.secret)return json(res,503,{error:'Directory not configured'});
 try{
  const b=typeof req.body==='string'?JSON.parse(req.body):req.body;
  if(!b||JSON.stringify(b).length>40000)return json(res,400,{error:'Invalid request'});
  if(b.action==='login'){
   if(!equal(String(b.id||'').trim().toUpperCase(),c.id)||!/^\d{4}$/.test(String(b.pin||'')))return json(res,401,{error:'Incorrect ID or PIN'});
   const result=await attempt(String(b.pin),c);
   if(result==='locked')return json(res,429,{error:'Too many attempts. Wait 15 minutes.'});
   if(result==='busy')return json(res,503,{error:'Retry shortly'});
   if(result!=='ok')return json(res,401,{error:'Incorrect ID or PIN'});
   return json(res,200,{token:token(c.secret,c.id),key:hmac(c.secret,'directory-encryption:'+c.id)});
  }
  if(!authorize(c.secret,c.id,req.headers.authorization))return json(res,401,{error:'Sign in again'});
  if(b.action==='get'){
   const old=await read('directory');
   return json(res,200,{revision:old?.data.revision??0,envelope:old?.data.envelope??null});
  }
  if(b.action==='put'){
   if(!Number.isInteger(b.revision)||b.revision<0||!validCipher(b.envelope))return json(res,400,{error:'Invalid directory envelope'});
   const old=await read('directory'),rev=old?.data.revision??0;
   if(rev!==b.revision)return json(res,409,{error:'Directory changed; retry',revision:rev});
   if(!await write('directory',{revision:rev+1,envelope:{iv:b.envelope.iv,cipher:b.envelope.cipher}},old))return json(res,409,{error:'Directory changed; retry'});
   return json(res,200,{revision:rev+1});
  }
  return json(res,400,{error:'Unknown action'});
 }catch(e){return json(res,503,{error:'Directory temporarily unavailable'})}
}
