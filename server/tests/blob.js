const records=new Map();
export async function get(name){const r=records.get(name);return r?{statusCode:200,blob:{etag:r.etag},stream:new Response(r.body).body}:null}
export async function put(name,body,o){const old=records.get(name);if(old&&(!o.allowOverwrite||o.ifMatch!==old.etag)){const e=new Error('precondition failed');e.name='BlobPreconditionFailedError';throw e}records.set(name,{body,etag:String(Math.random())})}
