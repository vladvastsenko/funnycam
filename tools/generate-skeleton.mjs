// Original FunnyCam mesh generator. No third-party model inputs.
import {writeFileSync,mkdirSync} from "node:fs";
import {dirname} from "node:path";
function generateSkeleton(){
 const floats=[],indices=[],nodes=[],meshes=[],accessors=[],bufferViews=[];
 // A shared low-poly sphere with baked directional shading, for original geometry.
 const n=12,m=8, pos=[],color=[],ix=[];
 for(let j=0;j<=m;j++)for(let i=0;i<=n;i++){
  const t=Math.PI*j/m,p=2*Math.PI*i/n,x=Math.sin(t)*Math.cos(p),y=Math.cos(t),z=Math.sin(t)*Math.sin(p);
  pos.push(x,y,z); const s=.54+.46*Math.max(0,.35*x+.62*y+.70*z);color.push(s,s,s,1);
 }
 for(let j=0;j<m;j++)for(let i=0;i<n;i++){const a=j*(n+1)+i,b=a+n+1;ix.push(a,a+1,b,b,a+1,b+1)}
 const b=new Uint8Array(pos.length*4+color.length*4+ix.length*2), dv=new DataView(b.buffer);let off=0;
 for(const v of pos){dv.setFloat32(off,v,true);off+=4}
 bufferViews.push({buffer:0,byteOffset:0,byteLength:off,target:34962});accessors.push({bufferView:0,componentType:5126,count:pos.length/3,type:"VEC3",min:[-1,-1,-1],max:[1,1,1]});
 const start=off;for(const v of color){dv.setFloat32(off,v,true);off+=4}
 bufferViews.push({buffer:0,byteOffset:start,byteLength:off-start,target:34962});accessors.push({bufferView:1,componentType:5126,count:color.length/4,type:"VEC4"});
 const is=off;for(const v of ix){dv.setUint16(off,v,true);off+=2}
 bufferViews.push({buffer:0,byteOffset:is,byteLength:off-is,target:34963});accessors.push({bufferView:2,componentType:5123,count:ix.length,type:"SCALAR"});
 for(let i=0;i<2;i++)meshes.push({primitives:[{attributes:{POSITION:0,COLOR_0:1},indices:2,material:i}]});
 const roots=[];
 function group(name){const id=nodes.length;nodes.push({name,children:[]});roots.push(id);return id}
 function shape(g,x,y,z,sx,sy,sz,a=0,dark=false){const id=nodes.length;nodes.push({mesh:dark?1:0,translation:[x,y,z],scale:[sx,sy,sz],rotation:[0,0,Math.sin(a/2),Math.cos(a/2)]});nodes[g].children.push(id)}
 const boneNames=["upperArmL","forearmL","upperArmR","forearmR","thighL","shinL","thighR","shinR","handL","handR","footL","footR"];
 for(const name of boneNames){
  const g=group(name);shape(g,0,.5,0,.075,.46,.075);shape(g,0,.09,0,.12,.12,.11);shape(g,0,.91,0,.12,.12,.11);
 }
 const torso=group("torso");shape(torso,0,.49,0,.095,.50,.10);
 for(let i=0;i<5;i++){
  const y=.32+i*.115, w=.30+i*.035;
  for(const s of [-1,1]){
   shape(torso,s*w*.50,y+.025,.02,w*.55,.038,.065,-s*.20);
   shape(torso,s*w*.91,y-.01,.10,.045,.085,.07,s*.30);
   shape(torso,s*w*.54,y-.055,.19,w*.49,.032,.055,s*.23);
  }
 }
 shape(torso,0,.65,.22,.07,.29,.05);
 for(const s of [-1,1]){shape(torso,s*.33,.94,0,.19,.075,.08);shape(torso,s*.28,.08,0,.23,.15,.13,s*.35)}
 shape(torso,0,.015,.1,.15,.08,.08);
 const head=group("head");
 shape(head,0,.10,0,.39,.45,.32);
 shape(head,0,-.20,.12,.28,.20,.25);
 for(const s of [-1,1]){shape(head,s*.155,.10,.285,.11,.12,.045,0,true);shape(head,s*.095,-.30,.32,.053,.085,.045)}
 shape(head,0,-.05,.31,.06,.085,.035,0,true);
 shape(head,0,-.24,.33,.23,.035,.025,0,true);
 for(let i=-2;i<=2;i++)shape(head,i*.075,-.24,.354,.028,.034,.023);
 const materials=[{name:"Ivory",doubleSided:true,pbrMetallicRoughness:{baseColorFactor:[1,.91,.72,1],metallicFactor:0,roughnessFactor:1},extensions:{KHR_materials_unlit:{}}},{name:"Socket",doubleSided:true,pbrMetallicRoughness:{baseColorFactor:[.025,.018,.012,1],metallicFactor:0,roughnessFactor:1},extensions:{KHR_materials_unlit:{}}}];
 const doc={asset:{version:"2.0",generator:"FunnyCam original procedural skeleton",copyright:"Original FunnyCam project asset; CC0-1.0"},extensionsUsed:["KHR_materials_unlit"],scene:0,scenes:[{nodes:roots}],nodes,meshes,materials,accessors,bufferViews,buffers:[{byteLength:b.length}]};
 // All ASCII; JSON chunk padding must be spaces.
 const json=JSON.stringify(doc), jl=(json.length+3)&~3, bl=(b.length+3)&~3;
 const glb=new Uint8Array(12+8+jl+8+bl),v=new DataView(glb.buffer);
 v.setUint32(0,0x46546c67,true);v.setUint32(4,2,true);v.setUint32(8,glb.length,true);v.setUint32(12,jl,true);v.setUint32(16,0x4e4f534a,true);
 glb.fill(32,20,20+jl);for(let i=0;i<json.length;i++)glb[20+i]=json.charCodeAt(i);
 v.setUint32(20+jl,bl,true);v.setUint32(24+jl,0x004e4942,true);glb.set(b,28+jl);
 return {glb,doc};
}
const target=process.argv[2]||"app/src/main/assets/characters/skeleton.glb";
mkdirSync(dirname(target),{recursive:true});
writeFileSync(target,generateSkeleton().glb);
