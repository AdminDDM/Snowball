const mc=require('minecraft-protocol'),fs=require('fs');
const port=Number(process.argv[2]),log=process.argv[3];
const clients=[];
for(const name of ['SnowActor','SnowTarget']){
 let c=mc.createClient({host:'127.0.0.1',port,username:name,version:'1.20.1',auth:'offline',disableChatSigning:true});
 clients.push(c);
 let counts={};let visible={};
 c.on('packet',(p,m)=>{counts[m.name]=(counts[m.name]||0)+1; if(['spawn_entity','entity_metadata','entity_teleport','entity_destroy','world_particles','entity_velocity'].includes(m.name))visible[m.name]=(visible[m.name]||0)+1});
 c.on('login',p=>{c.write('settings',{locale:'en_us',viewDistance:3,chatFlags:0,chatColors:true,skinParts:127,mainHand:1,enableTextFiltering:false,enableServerListing:true});});
 c.on('position',p=>{c.write('teleport_confirm',{teleportId:p.teleportId});c.write('position_look',{x:p.x,y:p.y,z:p.z,yaw:p.yaw,pitch:p.pitch,onGround:true})});
 c.on('error',e=>console.error(name,'ERROR',e.message));
 c.on('end',()=>{console.log(name,'PACKETS',JSON.stringify(visible));});
}
process.on('SIGTERM',()=>{for(const c of clients)c.end('QA complete');setTimeout(()=>process.exit(0),1000)});
setInterval(()=>{},1000);
