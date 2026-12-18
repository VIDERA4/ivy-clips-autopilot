import * as THREE from "three";
import { M, clamp, idle, blinkAt, walk, camFromKeys } from "./motion.js";

const palette = { studio:0x32263f, city:0x476a8b, office:0x6f7f8a, railway:0x526a7c, warehouse:0x65564d, mountains:0x718b99, laboratory:0x486c78, castle:0x655d78, street:0x667d8d, home:0x897a70 };
const colors = [0x4c79b8,0xd86d32,0x4d8b76,0x8762ad,0xc18b37,0x527f9e];
const mat = (color, roughness=.78)=>new THREE.MeshStandardMaterial({color,roughness});
const sphere = (r,m)=>new THREE.Mesh(new THREE.SphereGeometry(r,18,14),m);
const cylinder = (a,b,h,m)=>new THREE.Mesh(new THREE.CylinderGeometry(a,b,h,12),m);
const env = new THREE.Group();
let renderer, scene, camera, actors=[], props=[], activeId=-1, frameNo=0;
const clock = new THREE.Clock();

function limb(parent,a,b,r,material){
 const A=new THREE.Vector3(...a), B=new THREE.Vector3(...b), d=B.clone().sub(A);
 const mesh=new THREE.Mesh(new THREE.CylinderGeometry(r*.72,r,d.length(),10),material);
 mesh.position.copy(A).add(B).multiplyScalar(.5); mesh.quaternion.setFromUnitVectors(new THREE.Vector3(0,1,0),d.normalize());
 parent.add(mesh); return mesh;
}
function addActor(id,index,position,scale=1){
 const root=new THREE.Group(); root.position.set(position,0,0); root.scale.setScalar(scale);
 const body=mat(colors[index%colors.length]), skin=mat(0xffe4cd), ink=mat(0x241b2b), accent=mat(0xf4c65e);
 const torso=new THREE.Mesh(new THREE.CapsuleGeometry(.34,.72,5,10),body); torso.position.y=1.25; root.add(torso);
 const head=sphere(.43,skin); head.position.set(0,2.12,0); root.add(head);
 const hair=sphere(.445,ink); hair.scale.set(1,.55,1); hair.position.set(0,2.42,-.015); root.add(hair);
 const eyeMat=mat(0x171521); for(const x of [-.15,.15]){const e=sphere(.035,eyeMat);e.position.set(x,2.16,.395);root.add(e);}
 const mouth=new THREE.Mesh(new THREE.TorusGeometry(.09,.012,6,16,Math.PI),ink); mouth.position.set(0,1.99,.41); root.add(mouth);
 const legs=[],arms=[];
 for(const side of [-1,1]){
  legs.push(limb(root,[side*.15,.92,0],[side*.19,.12,.02],.095,body));
  arms.push(limb(root,[side*.31,1.55,0],[side*.58,1.02,.02],.075,body));
  const hand=sphere(.09,skin);hand.position.set(side*.58,1.02,.02);root.add(hand);
 }
 const pin=sphere(.055,accent);pin.position.set(.27,1.38,.28);root.add(pin);
 scene.add(root); actors.push({id,root,head,legs,arms,index});
}
function clearGroup(g){while(g.children.length){const o=g.children.pop();o.parent=null;}}
function buildEnvironment(data){
 clearGroup(env); props=[];
 const key=String(data.environment||data.environment_id||"city").toLowerCase();
 const ground=new THREE.Mesh(new THREE.PlaneGeometry(60,60),mat(0x414452));ground.rotation.x=-Math.PI/2;ground.position.y=-.04;env.add(ground);
 const backdrop=new THREE.Mesh(new THREE.PlaneGeometry(60,25),new THREE.MeshStandardMaterial({color:palette[key]||palette.city,roughness:1}));backdrop.position.set(0,10,-13);env.add(backdrop);
 const sun=new THREE.Mesh(new THREE.SphereGeometry(1.4,18,14),new THREE.MeshBasicMaterial({color:0xffd28a}));sun.position.set(7,9,-10);env.add(sun);
 if(["mountains","castle"].includes(key)){
  for(let i=0;i<7;i++){const m=new THREE.Mesh(new THREE.ConeGeometry(3.2+i%2,5+i%3,5),mat(i%2?0x526579:0x66788a));m.position.set(-16+i*5,2,-8-i%3);env.add(m);}
 } else {
  for(let i=0;i<10;i++){const h=3+(i*7%8),w=1.5+(i%3)*.55;const b=new THREE.Mesh(new THREE.BoxGeometry(w,h,1.8),mat(i%2?0x3b4658:0x596577));b.position.set(-17+i*3.8,h/2-0.1,-8-(i%3));env.add(b);
   for(let y=1;y<h-0.3;y+=1.1){const win=new THREE.Mesh(new THREE.PlaneGeometry(.22,.3),new THREE.MeshBasicMaterial({color:0xf1c98c}));win.position.set(b.position.x,y,-7.05-(i%3));env.add(win);}
  }
 }
 const path=new THREE.Mesh(new THREE.PlaneGeometry(18,22),mat(0x81796c));path.rotation.x=-Math.PI/2;path.position.set(0,.005,2);env.add(path);
 for(let i=0;i<6;i++){const tree=new THREE.Group(),tr=new THREE.Mesh(new THREE.CylinderGeometry(.13,.18,1.3,8),mat(0x604a3c));tr.position.y=.65;tree.add(tr);const crown=new THREE.Mesh(new THREE.ConeGeometry(.85,2.1,8),mat(0x49745a));crown.position.y=2.1;tree.add(crown);tree.position.set(-10+i*4,.0,-4-(i%2)*2);env.add(tree);}
 for(const p of (data.props||[])){const g=new THREE.Group();const base=new THREE.Mesh(new THREE.BoxGeometry(.8,.8,.8),mat(0xf2bd55));g.add(base);const top=sphere(.28,mat(0xffedc1));top.position.y=.55;g.add(top);g.position.set(0,.6,-1);env.add(g);props.push(g);}
 scene.add(env);
}
function setupScene(data,index){
 actors.forEach(a=>scene.remove(a.root)); actors=[];
 buildEnvironment(data);
 const ids=data.character_ids|| (data.character?[data.character]:["ivy"]);
 const positions=data.character_positions||ids.map((_,i)=>ids.length===1?0:(i===0?-.9:.9));
 ids.forEach((id,i)=>addActor(id,i,Number(positions[i]??0),Number(data.character_scale||1)));
 activeId=index;
}
export function createIvyScene(canvas,{width=432,height=768}={}){
 scene=new THREE.Scene(); scene.background=new THREE.Color(0x252436); scene.fog=new THREE.Fog(0x252436,24,58);
 camera=new THREE.PerspectiveCamera(38,width/height,.1,120);camera.position.set(0,4.2,15);camera.lookAt(0,1.4,0);
 renderer=new THREE.WebGLRenderer({canvas,antialias:true,alpha:false,preserveDrawingBuffer:true});
 renderer.setSize(width,height,false);renderer.setPixelRatio(1);renderer.shadowMap.enabled=true;renderer.shadowMap.type=THREE.PCFSoftShadowMap;
 renderer.outputColorSpace=THREE.SRGBColorSpace;renderer.toneMapping=THREE.ACESFilmicToneMapping;
 scene.add(new THREE.HemisphereLight(0xddeaff,0x403344,2.1));
 const key=new THREE.DirectionalLight(0xffe0b6,3.1);key.position.set(-5,10,7);key.castShadow=true;scene.add(key);
 const rim=new THREE.DirectionalLight(0x85b8e8,1.8);rim.position.set(7,5,-5);scene.add(rim);
 const fill=new THREE.PointLight(0xffbd72,1.1,28);fill.position.set(0,4,5);scene.add(fill);
 return {render(data,index,progress,frame){
  if(activeId!==index)setupScene(data,index);
  const p=clamp(progress),ease=M.smooth(p),move=data.camera||"push_in";
  const keys=[{f:0,pos:[0,4.2,15],look:[0,1.35,0],fov:38},{f:30,pos:[move.includes("left")?-1.1:move.includes("right")?1.1:0,4.0,move==="pull_out"?17:move==="static"?15:12.8],look:[0,1.45,0],fov:36}];
  const c=camFromKeys(keys,p*30,{creep:0});camera.position.set(...c.pos);camera.lookAt(...c.look);camera.fov=c.fov;camera.updateProjectionMatrix();
  actors.forEach((a,i)=>{const m=idle(frame,i+1),phase=(frame/30+i*.31);a.root.position.y=m.bob;
   const action=data.action||"idle";if(action==="walk"||action==="run"){const w=walk(frame,0,action==="run"?1.9:1.05);a.root.position.x+=Math.sin(w.phase*Math.PI*2)*.08;}
   a.root.rotation.y=(move==="orbit_left"?-.18:move==="orbit_right"?.18:0)*ease+m.tilt*.006;
   a.head.rotation.z=m.headTilt*.006;
   a.legs.forEach((leg,j)=>{leg.rotation.x=(action==="walk"||action==="run"?Math.sin(phase*6.28+j*Math.PI)*.55:Math.sin(phase*2)*.025);});
   a.arms.forEach((arm,j)=>{arm.rotation.z=(action==="celebrate"?.9:action==="point"?.5:action==="talk"?.18:0)*(j===0?-1:1)+Math.sin(phase*2)*.04;});
  });
  props.forEach((o,i)=>{o.rotation.y=frame*.012;o.position.y=.6+Math.sin(frame*.07+i)*.08;});
  renderer.render(scene,camera);
 }};
}
