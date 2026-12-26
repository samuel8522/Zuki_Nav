import assert from 'node:assert/strict';
import {createHmac} from 'node:crypto';
import handler from './handler.js';
process.env.ST_LOGIN_ID='ST-TESTWORKSPACE';process.env.ST_SESSION_SECRET='synthetic-not-production';
process.env.ST_PIN_HASH=createHmac('sha256',process.env.ST_SESSION_SECRET).update('pin:ST-TESTWORKSPACE:4242').digest('hex');
async function call(body,token){let out={},r={setHeader(){},status(code){out.status=code;return this},json(data){out.data=data;return this},end(){return this}};await handler({method:'POST',headers:{origin:'https://talk.throttletrail.invalid',authorization:token?'Bearer '+token:''},body},r);return out}
assert.equal((await call({action:'get'})).status,401);
assert.equal((await call({action:'login',id:'WRONG',pin:'4242'})).status,401);
let a=await call({action:'login',id:'ST-TESTWORKSPACE',pin:'4242'}),b=await call({action:'login',id:'ST-TESTWORKSPACE',pin:'4242'});
assert.equal(a.status,200);assert.equal(b.status,200);assert.equal(a.data.key,b.data.key);assert.notEqual(a.data.token,b.data.token);
let payload={iv:'AAAAAAAAAAAAAAAA',cipher:'AAAAAAAAAAAAAAAAAAAAAAAA'};
let first=await call({action:'get'},a.data.token);assert.equal(first.data.revision,0);
assert.equal((await call({action:'put',revision:0,envelope:payload},a.data.token)).status,200);
let second=await call({action:'get'},b.data.token);assert.equal(second.data.revision,1);assert.deepEqual(second.data.envelope,payload);
assert.equal((await call({action:'put',revision:0,envelope:payload},b.data.token)).status,409);
assert.equal((await call({action:'get'},'bad')).status,401);
for(let i=0;i<5;i++)assert.equal((await call({action:'login',id:'ST-TESTWORKSPACE',pin:'1234'})).status,401);
assert.equal((await call({action:'login',id:'ST-TESTWORKSPACE',pin:'4242'})).status,429);
console.log('PASS: independent sessions, shared revision, stale-write rejection, unauthorized access, PIN lockout.');
