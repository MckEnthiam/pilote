// node test.mjs http://127.0.0.1:PORT/secret123/mcp   (npm i @modelcontextprotocol/sdk)
import {Client} from '@modelcontextprotocol/sdk/client/index.js';
import {StreamableHTTPClientTransport} from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import assert from 'node:assert';
const url=new URL(process.argv[2]);
const c=new Client({name:'test',version:'1'});
await c.connect(new StreamableHTTPClientTransport(url));
assert.equal(c.getServerVersion().name,'pilote');
const {tools}=await c.listTools(); assert.deepEqual(tools.map(t=>t.name),['phone_observe','phone_act','phone_apps']);
const act=async(steps,x={})=>{const r=await c.callTool({name:'phone_act',arguments:{steps,...x}});return{t:r.content[0].text,e:r.isError,n:r.content.length}};
let o=await c.callTool({name:'phone_observe',arguments:{screenshot:true}}); assert.equal(o.content[1].type,'image'); assert.match(o.content[0].text,/accueil/);
let r=await act([{action:'open_app',app:'Messages'},{action:'type',index:1,text:'Salut é 😀 "x"'},{action:'tap',text:'Envoyer'}],{until:'Envoyé'});
assert(!r.e); assert.match(r.t,/champ=Salut é 😀 "x"/); assert.match(r.t,/"Envoyé" est affiché/);
r=await act([{action:'tap',text:'Rien'},{action:'key',key:'home'}]); assert(r.e); assert.match(r.t,/étapes suivantes non exécutées/); assert.match(r.t,/Appli: chat/);
r=await act([{action:'open_app',app:'Banque'},{action:'tap',index:0}]); assert(r.e); assert.match(r.t,/protégée/); assert.doesNotMatch(r.t,/Appli: /);
o=await c.callTool({name:'phone_observe',arguments:{}}); assert(o.isError);
r=await act([{action:'key',key:'home'}]); assert(!r.e);
r=await act([{action:'wait',text:'jamais',ms:600}]); assert(r.e);
r=await act([{action:'open_url',url:'tel:112'}]); assert(r.e);
r=await act([{action:'bidon'}]); assert(r.e);
r=await act([{action:'swipe',x:1,y:2,x2:3}]); assert(r.e);
r=await act([]); assert(r.e);
const big=await act([{action:'type',text:'a'.repeat(200000)}]); assert(!big.e);
for(const [m,p,h,want] of [['POST','/faux/mcp',{},404],['POST','/mcp',{},404],['POST','/mcp',{authorization:'Bearer secret123'},200],['POST','/mcp',{authorization:'Bearer non'},404],['GET','/secret123/mcp',{},405],['GET','/.well-known/oauth-protected-resource',{},404]]){
  const x=await fetch(new URL(p,url),{method:m,headers:h,body:m=='POST'?'{"jsonrpc":"2.0","id":1,"method":"ping"}':undefined}); assert.equal(x.status,want,m+p);}
await Promise.all(Array.from({length:8},()=>c.callTool({name:'phone_apps',arguments:{}})));
console.log('OK, tout passe via '+url.origin); process.exit(0);
