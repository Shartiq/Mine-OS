// Run from the repository root with Node 20+. Native Blockbench free meshes.
import {mkdirSync, writeFileSync} from 'node:fs';
import {deflateSync} from 'node:zlib';
import {createHash} from 'node:crypto';

const out='models/blockbench/components/fans';
mkdirSync(out,{recursive:true});
const tau=Math.PI*2, {sin,cos,min,max,round,hypot}=Math;
const polar=(r,t,z)=>[r*cos(t),r*sin(t),z];
const mix=(a,b,t)=>a.map((v,i)=>v*(1-t)+b[i]*t);
const rgb=h=>[0,2,4].map(i=>parseInt(h.slice(i,i+2),16));
const line=(n,f)=>Array.from({length:n},(_,i)=>f(i));
const models=[
  ['frostik_p12','Frostik P12',5,'222d38 415363 151c27 364858 617989 66e0c7 91ffe3 1f3640'],
  ['hush_wings_3','Hush Wings 3',7,'252731 424654 11141b 353945 606572 ff792c ffbd57 382623'],
  ['noctis_n12','Noctis N12',9,'dbc7a0 ffeac3 65362b 884636 b4694c eac798 ffe1ac 482a25'],
  ['lumi_li_sl_arc','Lumi Li SL Arc',7,'202037 434463 0d1020 6871ac a1bfff 25ecff fc59ff 26204a'],
  ['cosair_ql_pearl','Cosair QL Pearl',9,'dce6f4 f9fdff 8795ac bdd5ee f6fcff 35efff fc79de 6575a2']
];
function word(i){let b=Buffer.alloc(4);b.writeUInt32BE(i>>>0);return b}
function chunk(type,data){
  const bytes=Buffer.concat([Buffer.from(type),data]);
  let c=-1;
  for(const x of bytes){c^=x;for(let i=0;i<8;i++)c=(c>>>1)^((c&1)?0xedb88320:0)}
  return Buffer.concat([word(data.length),bytes,word(~c)]);
}
function png(w,h,pixel){
  const buf=Buffer.alloc(h*(3*w+1));
  for(let y=0;y<h;y++)for(let x=0;x<w;x++)
    buf.set(pixel(x,y).map(v=>min(255,max(0,round(v)))),y*(3*w+1)+1+3*x);
  return Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),
    chunk('IHDR',Buffer.concat([word(w),word(h),Buffer.from([8,2,0,0,0])])),
    chunk('IDAT',deflateSync(buf,{level:9})),chunk('IEND',Buffer.alloc(0))]);
}
for(const [tier,[file,name,n,colors]] of models.entries()){
  const luxe=tier>=3, pearl=tier===4, arc=tier===3;
  const palette=colors.split(' ').map(rgb);
  const stops=(pearl?'4beafa 56aaff a48aff ff7bc4 ffc981 81ffdb 4beafa':'2cfcff 499eff 824fff f85afe 824fff 499eff 2cfcff').split(' ').map(rgb);
  for(let i=0;i<48;i++)palette.push(mix(stops[i>>3],stops[(i>>3)+1],(i%8)/8));
  const led=t=>8+((round(t/tau*48)%48+48)%48);
  const elements=[],outliner=[];
  let id=0,group,el,keys;
  function uuid(){
    const s=createHash('sha256').update(file+':'+id++).digest('hex');
    return [s.slice(0,8),s.slice(8,12),'4'+s.slice(13,16),'b'+s.slice(17,20),s.slice(20,32)].join('-');
  }
  function section(name){
    group={name,origin:[0,6,0],uuid:uuid(),children:[],isOpen:false};
    outliner.push(group);
  }
  function part(name){
    keys=new Map();
    el={name,type:'mesh',origin:[0,6,0],rotation:[0,0,0],vertices:{},faces:{},uuid:uuid()};
    elements.push(el);group.children.push(el.uuid);
  }
  function vertex(pt){
    let p=pt.map((x,i)=>round((i===1?x:-x)*1e5)/1e5),key=p.join(',');
    if(!keys.has(key)){let v='v'+keys.size;el.vertices[v]=p;keys.set(key,v)}
    return keys.get(key);
  }
  let index=0;
  function face(mat,...pts){
    const vs=pts.map(vertex),uv={};
    if(new Set(vs).size!==vs.length)throw Error(el.name);
    vs.forEach((v,i)=>uv[v]=[(mat%8)*16+[2,14,14,2][i],(mat>>3)*16+[14,14,2,2][i]]);
    el.faces['f'+index++]={vertices:vs,texture:0,uv};
  }
  function strip(a,b,mat,closed=false){
    for(let i=0;i<a.length-(closed?0:1);i++){
      const j=(i+1)%a.length;
      face(typeof mat==='function'?mat(i):mat,a[i],a[j],b[j],b[i]);
    }
  }
  function ring(r,R,z,mat,k=48){
    const circle=r=>line(k,i=>polar(r,tau*i/k,z));
    strip(circle(R),circle(r),typeof mat==='function'?i=>mat(tau*(i+.5)/k):mat,true);
  }
  function sleeve(r,z0,z1,mat,k=48){
    strip(line(k,i=>polar(r,tau*i/k,z0)),line(k,i=>polar(r,tau*i/k,z1)),mat,true);
  }
  function disc(r,z,m,back=false,k=32){
    for(let i=0;i<k;i++){
      const t=(back?-1:1)*tau/k;
      face(m,[0,0,z],polar(r,i*t,z),polar(r,(i+1)*t,z));
    }
  }
  function turn(p,t){return [p[0]*cos(t)-p[1]*sin(t),p[0]*sin(t)+p[1]*cos(t),p[2]]}
  function slab(poly,a,b,m,side,t=0){
    const loop=z=>poly.map(([x,y])=>turn([x,y,z],t));
    let base=loop(a),top=loop(b);
    strip(base,top,side,true);
    for(let i=1;i<poly.length-1;i++){
      face(m,top[0],top[i],top[i+1]);
      face(side,base[0],base[i+1],base[i]);
    }
  }
  section('Chassis');
  const inside=arc?5.29:pearl?5.12:5.45;
  const depth=arc?1.35:1.25;
  part('Air duct');
  sleeve(inside,depth-.1,-depth,2);
  strip(line(48,i=>polar(inside+.1,tau*i/48,depth)),line(48,i=>polar(inside,tau*i/48,depth-.1)),1,true);
  ring(inside+.1,5.66,depth,luxe?led:0);
  if(pearl)ring(5.51,5.57,depth+.008,1);
  for(let q=0;q<4;q++){
    const t=q*tau/4;
    part('Quarter frame '+(q+1));
    // Quarter shell with a real pass-through bolt bore, not a painted dot.
    const bevel=[.21,.47,.35,.57,.43][tier];
    // Use the middle arc for the corner, then bridge the flat edge at each end.
    const flat=5.66*sin(tau/24);
    const rim=[[6,flat],[6,4.3],[6,4.78],[6,5.08],[6,5.36],[6,6-bevel],
      ...line(3,i=>[6-bevel*(i+1)/4,6-bevel*(3-i)/4]),
      [6-bevel,6],[5.36,6],[5.08,6],[4.78,6],[4.3,6],[flat,6]];
    const outline=[...rim,...line(9,i=>polar(5.66,(10-i)*tau/48,0))];
    const edge=z=>outline.map(([x,y])=>turn([x,y,z],t));
    const middle=z=>line(5,i=>turn([6,5.66*sin((i-2)*tau/48),z],t));
    const throat=(r,z)=>line(5,i=>polar(r,t+(i-2)*tau/48,z));
    strip(middle(depth),throat(5.66,depth),0);
    strip(throat(5.66,-depth),middle(-depth),0);
    strip(throat(inside,-depth),throat(5.66,-depth),2);
    strip(middle(-depth),middle(depth),0);
    const bore=(z,r)=>outline.map(([x,y])=>{
      const a=Math.atan2(y-5.25,x-5.25);
      return turn([5.25+r*cos(a),5.25+r*sin(a),z],t);
    });
    strip(edge(depth),bore(depth,.41),0,true);
    strip(bore(-depth,.41),edge(-depth),0,true);
    strip(bore(depth,.31),bore(-depth,.31),2,true);
    for(const sign of [1,-1]){
      const z=sign*depth;
      let layers=[bore(z,.41),bore(z+sign*.065,.61),bore(z+sign*.065,.37),bore(z,.31)];
      if(sign<0)layers.reverse();
      for(let j=0;j<3;j++)strip(layers[j],layers[j+1],j===1?2:1,true);
    }
    strip(edge(-depth).slice(0,rim.length),edge(depth).slice(0,rim.length),0);
    strip(edge(-depth).slice(rim.length).map(([x,y,z])=>[x*inside/5.66,y*inside/5.66,z]),edge(-depth).slice(rim.length),2);
    if(tier!==0){
      part('Isolation pad '+(q+1));
      const pad=[[5.87,3.58],[5.87,4.82],[5.55,4.51],[4.64,4.33]];
      slab(pad,depth,depth+.055,2,2,t);
      slab(pad.map(([x,y])=>[y,x]).reverse(),depth,depth+.055,2,2,t);
    }
    if(arc||tier===1){
      part('Inset chevron '+(q+1));
      const a=arc?4.1:2.76;
      slab([[-a,5.93],[-a+.55,5.74],[a-.55,5.74],[a,5.93]],depth,depth+.025,arc?led(t+1.5):5,7,t);
    }
    if(luxe){
      part('Lateral light rail '+(q+1));
      const rail=(x,z)=>turn([x,6.01,z],t);
      for(let j=0;j<16;j++)for(const z of (arc?[-.57,.38]:[-.28])){
        const x=-4.65+j*.58,h=arc?.2:.56;
        face(led(t+Math.PI/2-x*.15),rail(x,z),rail(x,z+h),rail(x+.58,z+h),rail(x+.58,z));
      }
    }
  }
  section('Motor support');
  part('Rear hub');
  sleeve(1.46,-depth,-.8,2,32);
  disc(1.46,-depth,0,true);
  disc(1.46,-.8,2);
  for(let i=0;i<4;i++){
    part(i===0?'Power conduit':'Rear stay '+i);
    slab([[1.16,-.21],[inside,-1.27],[inside,-.89],[1.16,.19]],-depth,-.96,0,2,i*tau/4);
  }
  section('Rotor');
  const hub=[1.66,1.76,1.84,1.67,1.55][tier],tip=inside-.13;
  const span=tau/n;
  for(let i=0;i<n;i++){
    part('Swept blade '+String(i+1).padStart(2,'0'));
    function point(s,w,under=false){
      const x=s*(tip-hub+.14)+hub-.14;
      const r=x-(s**5)*.21*(2*w-1)**4;
      const bend=[.75,.51,.45,.66,.58][tier];
      const pitch=span*(.87-.22*s+.115*sin(s*Math.PI));
      const theta=span*i-bend*(s*s-.27*s)+(w-.5)*pitch;
      const z=.035+(.5-w)*(1.27-.39*s)+.19*sin(w*Math.PI)+.085*s-(under?.096:0);
      return polar(r,theta,z);
    }
    const steps=6, cuts=3;
    const row=(s,under)=>line(cuts+1,j=>point(s,j/cuts,under));
    for(let j=0;j<steps;j++){
      const s=j/steps,d=(j+1)/steps;
      strip(row(d,false),row(s,false),k=>k===0?4:3);
      strip(row(s,true),row(d,true),3);
      for(const w of [0,1]){
        const wall=[point(s,w),point(d,w),point(d,w,true),point(s,w,true)];
        face(w?3:4,...(w?wall:wall.reverse()));
      }
    }
    strip(row(1,true),row(1,false),luxe?led(i*span):4);
    strip(row(0,false),row(0,true),3);
    if(tier===1){
      for(const w of [.38,.53,.68,.83]){
        const rib=(s,u)=>point(s,u).map((x,k)=>k===2?x+.042:x);
        for(let j=1;j<steps;j++){
          const s=j/steps,d=(j+1)/steps;
          face(4,rib(s,w),rib(d,w),rib(d,w+.025),rib(s,w+.025));
        }
      }
    }
  }
  part('Motor bell');
  sleeve(hub,-.78,.85,3,36);
  disc(hub,-.78,2,true,36);
  strip(line(36,i=>polar(hub,tau*i/36,.85)),line(36,i=>polar(hub-.14,tau*i/36,.99)),4,true);
  disc(hub-.14,.99,arc?2:0,false,36);
  if(luxe)ring(hub-.37,hub-.14,1.005,led);
  if(arc)for(let i=0;i<3;i++)ring(1.09-i*.17,1.14-i*.17,1.016,i===0?5:i===1?6:4);
  if(!luxe)ring(hub-.38,hub-.29,1.013,tier===1?5:4);
  part('Hub insignia');
  for(let j=0;j<3;j++){
    const x=(j-1)*.39;
    slab([[x-.21,-.42],[x+.04,-.42],[x+.27,j===1?.54:.25],[x+.02,j===1?.54:.25]],1.023,1.067,tier===2?2:j===1?6:5,7,0);
  }
  const texture=png(128,128,(x,y)=>{
    const mat=8*(y>>4)+(x>>4);
    return (palette[mat]||palette[2]).map(c=>c*(1+((x%16)-(y%16))*.0025));
  });
  const doc={name,meta:{format_version:'4.10',model_format:'free',box_uv:false},
    resolution:{width:128,height:128},elements,outliner,
    textures:[{name:file+'.png',id:'0',uuid:uuid(),mode:'bitmap',internal:true,
      width:128,height:128,uv_width:128,uv_height:128,source:'data:image/png;base64,'+texture.toString('base64')}]};
  const faces=elements.reduce((a,e)=>a+Object.keys(e.faces).length,0);
  console.log(name,elements.length,'meshes',faces,'faces');
  writeFileSync(out+'/'+file+'.bbmodel',JSON.stringify(doc)+'\n');
}
