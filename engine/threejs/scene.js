import * as THREE from "three";
import { M, clamp, idle, blinkAt, walk, camFromKeys } from "./motion.js";

const PALETTES = {
  studio:0x3a2c48, city:0x526f91, office:0x74828c, railway:0x526d82,
  warehouse:0x746052, mountains:0x7893a6, laboratory:0x477783,
  castle:0x675e7c, street:0x71899a, home:0x9a8574, forest:0x476c55,
  beach:0x4e8eaa, desert:0xa87952, server_room:0x263d59
};
const CHARACTER_COLORS = [0x477fc0,0xd66d37,0x4e927b,0x8964b1,0xc28b3e,0x527f9e,0xb45e68,0x6b7d43];
const V3_UP = new THREE.Vector3(0,1,0);
const clamp01 = v => clamp(Number(v)||0);
const hash = value => [...String(value||"ivy")].reduce((a,c)=>((a*31)+c.charCodeAt(0))>>>0,7);
const toon = (color) => new THREE.MeshToonMaterial({color});
const standard = (color,roughness=.82) => new THREE.MeshStandardMaterial({color,roughness});
const basic = color => new THREE.MeshBasicMaterial({color});
const sphereGeo = new THREE.SphereGeometry(1,24,18);

function outlinedMesh(parent,geometry,material,position=[0,0,0],scale=1,outline=true) {
  if (outline) {
    const shell = new THREE.Mesh(geometry,new THREE.MeshBasicMaterial({color:0x17151d,side:THREE.BackSide}));
    shell.position.set(...position); shell.scale.setScalar(scale*1.055); shell.renderOrder=1;
    parent.add(shell);
  }
  const mesh = new THREE.Mesh(geometry,material);
  mesh.position.set(...position); mesh.scale.setScalar(scale); mesh.castShadow=true; mesh.receiveShadow=true;
  mesh.renderOrder=2; parent.add(mesh); return mesh;
}
function makeLimb(parent,length,radius,material) {
  const pivot=new THREE.Group(); parent.add(pivot);
  const geometry=new THREE.CapsuleGeometry(radius,Math.max(.05,length-radius*2),5,10);
  const mesh=outlinedMesh(pivot,geometry,material,[0,-length/2,0],1,true);
  return {pivot,mesh};
}
function addActor(id,index,x,scale=1) {
  const seed=hash(id), color=CHARACTER_COLORS[seed%CHARACTER_COLORS.length];
  const root=new THREE.Group(); root.position.set(x,0,0); root.scale.setScalar(scale); scene.add(root);
  const body=toon(color), skin=toon(0xffdfc5), ink=basic(0x17151d);
  const torso=outlinedMesh(root,new THREE.CapsuleGeometry(.34,.7,6,12),body,[0,1.22,0],1);
  torso.scale.set(.92,1.12,.62);
  const headGroup=new THREE.Group(); headGroup.position.set(0,2.12,0); root.add(headGroup);
  outlinedMesh(headGroup,sphereGeo,skin,[0,0,0],.43);
  const hairColor=[0x241d25,0x3d2b24,0x181a20,0x67472e][seed%4];
  const hair=outlinedMesh(headGroup,new THREE.SphereGeometry(.445,20,14),toon(hairColor),[0,.24,-.015],1);
  hair.scale.set(1,.55,1);
  const eyes=[];
  for(const side of [-1,1]){
    const eye=outlinedMesh(headGroup,new THREE.SphereGeometry(.038,12,10),ink,[side*.145,.035,.393],1,false);
    eyes.push(eye);
    const brow=new THREE.Mesh(new THREE.BoxGeometry(.115,.025,.025),ink);
    brow.position.set(side*.145,.125,.39); brow.rotation.z=side*-.12; headGroup.add(brow);
  }
  const mouth=new THREE.Mesh(new THREE.TorusGeometry(.075,.012,6,18,Math.PI),ink);
  mouth.position.set(0,-.13,.407); headGroup.add(mouth);
  const nose=new THREE.Mesh(new THREE.SphereGeometry(.025,10,8),toon(0xe9bda7));
  nose.position.set(0,-.035,.42); headGroup.add(nose);
  const shoulders=[],hips=[],hands=[];
  for(const side of [-1,1]){
    const shoulder=new THREE.Group(); shoulder.position.set(side*.31,1.53,0); root.add(shoulder);
    const arm=makeLimb(shoulder,.62,.095,body);
    const hand=outlinedMesh(shoulder,new THREE.SphereGeometry(.095,14,10),skin,[0,-.68,.015],1);
    shoulders.push({pivot:shoulder,limb:arm}); hands.push(hand);
    const hip=new THREE.Group(); hip.position.set(side*.15,.88,0); root.add(hip);
    const leg=makeLimb(hip,.76,.105,body);
    const shoe=outlinedMesh(hip,new THREE.SphereGeometry(.13,14,10),toon(0x25232d),[0,-.77,.07],1);
    shoe.scale.set(1.25,.62,1.5); hips.push({pivot:hip,limb:leg,shoe});
  }
  const badge=outlinedMesh(root,new THREE.SphereGeometry(.055,12,10),toon(0xf2c35d),[.25,1.38,.24],1);
  return {id,root,headGroup,eyes,mouth,shoulders,hips,hands,badge,seed,index};
}
function disposeGroup(group){
  group.traverse(o=>{if(o.geometry)o.geometry.dispose();if(o.material){for(const m of (Array.isArray(o.material)?o.material:[o.material]))m.dispose();}});
  while(group.children.length)group.remove(group.children[0]);
}
function addBox(parent,w,h,d,color,x,y,z,opts={}) {
  const mesh=new THREE.Mesh(new THREE.BoxGeometry(w,h,d),opts.toon?toon(color):standard(color));
  mesh.position.set(x,y,z); mesh.castShadow=true; mesh.receiveShadow=true; parent.add(mesh); return mesh;
}
function addTree(parent,x,z,size=1) {
  const g=new THREE.Group();g.position.set(x,0,z);g.scale.setScalar(size);parent.add(g);
  const trunk=new THREE.Mesh(new THREE.CylinderGeometry(.12,.18,1.25,9),standard(0x604633));trunk.position.y=.62;trunk.castShadow=true;g.add(trunk);
  const crown=new THREE.Mesh(new THREE.ConeGeometry(.9,2.1,9),toon(0x497652));crown.position.y=2.15;crown.castShadow=true;g.add(crown);
}
function buildEnvironment(data) {
  disposeGroup(env); props=[];
  const key=String(data.environment||data.environment_id||"city").toLowerCase().replaceAll(" ","_");
  const sky=PALETTES[key]||PALETTES.city;
  env.add(new THREE.Mesh(new THREE.PlaneGeometry(80,45),new THREE.MeshBasicMaterial({color:sky})).translateZ(-22).translateY(8));
  const ground=new THREE.Mesh(new THREE.PlaneGeometry(80,80),standard(key==="beach"?0xd0b58a:key==="desert"?0xb98a5b:0x424650));
  ground.rotation.x=-Math.PI/2;ground.position.y=-.06;ground.receiveShadow=true;env.add(ground);
  const path=new THREE.Mesh(new THREE.PlaneGeometry(13,42),standard(key==="beach"?0xe0c999:0x77736e));
  path.rotation.x=-Math.PI/2;path.position.set(0,.006,2);env.add(path);
  // Distant skyline/mountains provide a clear far plane for portrait compositions.
  if(["mountains","castle","forest","beach","desert"].includes(key)){
    for(let i=0;i<9;i++){
      const h=5+(i*7%8),geo=key==="mountains"||key==="castle"?new THREE.ConeGeometry(3.2+(i%2),h,6):new THREE.SphereGeometry(1,12,8);
      const ridge=new THREE.Mesh(geo,standard(i%2?0x526b7c:0x718b8c));ridge.scale.set(key==="forest"?2.2:1.5,key==="forest"?1.8:1,1);
      ridge.position.set(-22+i*5.5,key==="forest"?1.2:h/2-1,-13-(i%3)*2);env.add(ridge);
    }
  } else {
    for(let i=0;i<13;i++){
      const h=4+(i*7%11),w=1.7+(i%3)*.6,x=-23+i*3.9,z=-13-(i%3)*1.3;
      const b=addBox(env,w,h,2.4,i%2?0x3b4b61:0x596779,x,h/2-.1,z);
      for(let y=1;y<h-.4;y+=1.15){
        const win=new THREE.Mesh(new THREE.PlaneGeometry(.24,.32),basic(i%3?0xf2d39a:0x9cc7d7));
        win.position.set(x-w*.22,y,z+1.22);env.add(win);
        const win2=win.clone();win2.position.x=x+w*.22;env.add(win2);
      }
    }
  }
  // Midground structures, trees and practical light sources.
  if(["city","street","office","home","forest","castle"].includes(key)){
    for(let i=0;i<7;i++)addTree(env,-13+i*4.2,-3-(i%2)*2,.72+(i%3)*.12);
  }
  if(key==="office"||key==="laboratory"||key==="server_room"||key==="warehouse"){
    addBox(env,9,3.2,.35,key==="server_room"?0x26394e:0x59616c,0,1.6,-4);
    for(let i=0;i<5;i++){
      const rack=addBox(env,1.05,2.8,.65,key==="server_room"?0x182a40:0x68717a,-4+i*2,1.4,-3.55);
      for(let y=.5;y<2.5;y+=.55){
        const led=new THREE.Mesh(new THREE.BoxGeometry(.12,.08,.035),basic(i%2?0x5fe3c1:0x75baff));
        led.position.set(rack.position.x-.25,y,-3.19);env.add(led);
      }
    }
  }
  // Foreground framing creates depth without obscuring the characters.
  for(const side of [-1,1]){
    const post=addBox(env,.34,5,.42,0x282a35,side*9,2.45,4.4);
    post.material=standard(0x282a35);
  }
  const sun=new THREE.Mesh(new THREE.SphereGeometry(1.35,18,14),basic(0xffd49a));sun.position.set(7,9,-17);env.add(sun);
  const specs=Array.isArray(data.props)?data.props:[];
  specs.forEach((p,i)=>{
    const g=new THREE.Group();g.position.set((i-(specs.length-1)/2)*1.3,.55,-1.8);env.add(g);
    const base=addBox(g,.72,.72,.72,0xf0b94f,0,0,0,{toon:true});
    const cap=new THREE.Mesh(new THREE.SphereGeometry(.25,16,12),toon(0xffe4aa));cap.position.y=.48;g.add(cap);
    props.push(g);
  });
  scene.add(env);
}
function setupScene(data,index) {
  actors.forEach(a=>{scene.remove(a.root);disposeGroup(a.root);});actors=[];
  buildEnvironment(data);
  const ids=data.character_ids||(data.character?[data.character]:["ivy"]);
  const positions=data.character_positions||ids.map((_,i)=>ids.length===1?0:(i===0?-.95:.95));
  ids.forEach((id,i)=>actors.push(addActor(id,i,Number(positions[i]??0),Number(data.character_scale||1))));
  activeId=index;
}
function cameraKeys(data) {
  const shot=String(data.shot_size||"medium").toLowerCase();
  const framing={extreme_wide:{z:21,y:6.2,fov:48},wide:{z:17,y:4.8,fov:43},full_body:{z:14.5,y:3.8,fov:39},medium:{z:12.7,y:3.3,fov:36},medium_close_up:{z:10.4,y:3.0,fov:34},close_up:{z:8.8,y:2.7,fov:32},insert:{z:7.8,y:2.2,fov:30}};
  const f=framing[shot]||framing.medium;
  const move=String(data.camera||"push_in").toLowerCase();
  const start=[0,f.y,f.z],end=[0,f.y,move==="pull_out"?f.z+3:move==="static"?f.z:f.z-1.7];
  if(move.includes("left"))end[0]=-1.4;
  if(move.includes("right"))end[0]=1.4;
  if(move==="tilt_up")end[1]=f.y+1.1;
  if(move==="tilt_down")end[1]=f.y-1;
  return [{f:0,pos:start,look:[0,1.35,0],fov:f.fov},{f:30,pos:end,look:[0,1.5,0],fov:f.fov-1.5}];
}
export function createIvyScene(canvas,{width=432,height=768}={}) {
  const scene=new THREE.Scene();scene.background=new THREE.Color(0x252436);
  scene.fog=new THREE.Fog(0x252436,26,65);
  const camera=new THREE.PerspectiveCamera(38,width/height,.1,150);
  camera.position.set(0,4.2,15);camera.lookAt(0,1.4,0);
  const renderer=new THREE.WebGLRenderer({canvas,antialias:true,alpha:false,preserveDrawingBuffer:true});
  renderer.setSize(width,height,false);renderer.setPixelRatio(1);
  renderer.shadowMap.enabled=true;renderer.shadowMap.type=THREE.PCFSoftShadowMap;
  renderer.outputColorSpace=THREE.SRGBColorSpace;renderer.toneMapping=THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure=1.12;
  const hemi=new THREE.HemisphereLight(0xe1edff,0x403344,1.85);scene.add(hemi);
  const key=new THREE.DirectionalLight(0xffe0bf,3.2);key.position.set(-6,11,8);key.castShadow=true;
  key.shadow.mapSize.set(1024,1024);key.shadow.camera.left=-18;key.shadow.camera.right=18;key.shadow.camera.top=18;key.shadow.camera.bottom=-18;scene.add(key);
  const rim=new THREE.DirectionalLight(0x88bfff,2);rim.position.set(8,6,-7);scene.add(rim);
  const fill=new THREE.PointLight(0xffbd82,1.05,32);fill.position.set(0,4.5,6);scene.add(fill);
  let activeId=-1,actors=[],props=[];
  const environment=new THREE.Group();
  // Keep the module-level scene references isolated to this renderer instance.
  const originalScene=scene;
  return {render(data,index,progress,frame) {
    if(activeId!==index){
      actors.forEach(a=>{originalScene.remove(a.root);disposeGroup(a.root);});actors=[];
      disposeGroup(environment);props=[];
      const keyName=String(data.environment||data.environment_id||"city").toLowerCase().replaceAll(" ","_");
      const sky=PALETTES[keyName]||PALETTES.city;
      originalScene.background=new THREE.Color(sky);
      const ground=new THREE.Mesh(new THREE.PlaneGeometry(80,80),standard(0x424650));ground.rotation.x=-Math.PI/2;ground.position.y=-.06;ground.receiveShadow=true;environment.add(ground);
      const path=new THREE.Mesh(new THREE.PlaneGeometry(13,42),standard(0x77736e));path.rotation.x=-Math.PI/2;path.position.set(0,.006,2);environment.add(path);
      if(["mountains","castle","forest","beach","desert"].includes(keyName)){
        for(let i=0;i<9;i++){const h=5+(i*7%8),ridge=new THREE.Mesh(new THREE.ConeGeometry(3.2+(i%2),h,6),standard(i%2?0x526b7c:0x718b8c));ridge.position.set(-22+i*5.5,h/2-1,-13-(i%3)*2);environment.add(ridge);}
      } else {
        for(let i=0;i<13;i++){const h=4+(i*7%11),w=1.7+(i%3)*.6,x=-23+i*3.9,z=-13-(i%3)*1.3;addBox(environment,w,h,2.4,i%2?0x3b4b61:0x596779,x,h/2-.1,z);
          for(let y=1;y<h-.4;y+=1.15){const win=new THREE.Mesh(new THREE.PlaneGeometry(.24,.32),basic(0xf2d39a));win.position.set(x-w*.22,y,z+1.22);environment.add(win);const win2=win.clone();win2.position.x=x+w*.22;environment.add(win2);}
        }
      }
      for(let i=0;i<7;i++)addTree(environment,-13+i*4.2,-3-(i%2)*2,.72+(i%3)*.12);
      for(const side of [-1,1])addBox(environment,.34,5,.42,0x282a35,side*9,2.45,4.4);
      const sun=new THREE.Mesh(new THREE.SphereGeometry(1.35,18,14),basic(0xffd49a));sun.position.set(7,9,-17);environment.add(sun);
      (Array.isArray(data.props)?data.props:[]).forEach((p,i)=>{const g=new THREE.Group();g.position.set((i-(data.props.length-1)/2)*1.3,.55,-1.8);environment.add(g);addBox(g,.72,.72,.72,0xf0b94f,0,0,0,{toon:true});const cap=new THREE.Mesh(new THREE.SphereGeometry(.25,16,12),toon(0xffe4aa));cap.position.y=.48;g.add(cap);props.push(g);});
      originalScene.add(environment);
      const ids=data.character_ids||(data.character?[data.character]:["ivy"]),positions=data.character_positions||ids.map((_,i)=>ids.length===1?0:(i===0?-.95:.95));
      actors=ids.map((id,i)=>addActor(id,i,Number(positions[i]??0),Number(data.character_scale||1)));
      activeId=index;
    }
    const p=clamp01(progress),ease=M.smooth(p),move=String(data.camera||"push_in").toLowerCase();
    const shot=String(data.shot_size||"medium").toLowerCase();
    const framing={extreme_wide:[6.2,21,48],wide:[4.8,17,43],full_body:[3.8,14.5,39],medium:[3.3,12.7,36],medium_close_up:[3,10.4,34],close_up:[2.7,8.8,32],insert:[2.2,7.8,30]}[shot]||[3.3,12.7,36];
    const [camY,camZ,fov]=framing;
    const endX=move.includes("left")?-1.4:move.includes("right")?1.4:0;
    const endY=camY+(move==="tilt_up"?1:move==="tilt_down"?-1:0);
    const endZ=move==="pull_out"?camZ+3:move==="static"?camZ:camZ-1.7;
    const c=camFromKeys([{f:0,pos:[0,camY,camZ],look:[0,1.35,0],fov},{f:30,pos:[endX,endY,endZ],look:[0,1.5,0],fov:fov-1.5}],p*30,{creep:0});
    camera.position.set(...c.pos);camera.lookAt(...c.look);camera.fov=c.fov;camera.updateProjectionMatrix();
    actors.forEach((a,i)=>{
      const motion=idle(frame,a.seed%17+1),phase=frame/30+i*.31,action=String(data.action||"idle").toLowerCase();
      const walking=action==="walk"||action==="run",speed=action==="run"?1.9:1.05;
      const stride=walking?Math.sin(phase*6.28*speed):0;
      a.root.position.y=motion.bob+(walking?Math.abs(stride)*.055:0);
      a.root.rotation.y=(move==="orbit_left"?-.18:move==="orbit_right"?.18:0)*ease+motion.tilt*.004;
      a.root.position.x=Number((data.character_positions||[])[i]??(actors.length===1?0:(i===0?-.95:.95)))+(walking?Math.sin(phase*2.4)*.08:0);
      a.headGroup.rotation.z=motion.headTilt*.006+(action==="react"?Math.sin(p*Math.PI)*-.18:0);
      const blink=blinkAt(frame,a.seed%13+1)===0?1:.12;
      a.eyes.forEach(eye=>{eye.scale.y=blink;});
      const talk=Math.sin(phase*8)*.12;
      a.mouth.scale.y=action==="talk"||action==="speak"?1+Math.abs(talk):1;
      a.hips.forEach((leg,j)=>{leg.pivot.rotation.x=walking?Math.sin(phase*6.28*speed+j*Math.PI)*.55:Math.sin(phase*2+j)*.025;});
      a.shoulders.forEach((arm,j)=>{
        const sign=j===0?-1:1;
        let angle=walking?-stride*.62:action==="celebrate"?-1.05:action==="point"?(j===1?-1.05:.18):action==="wave"?(j===1?-1.15:.08):action==="think"?(j===1?-.78:.08):action==="react"?-.8:action==="talk"?-.22:0;
        if(action==="wave"&&j===1)angle+=Math.sin(frame*.24)*.32;
        arm.pivot.rotation.z=sign*angle+Math.sin(phase*2+j)*.045;
        arm.pivot.rotation.x=walking?Math.cos(phase*6.28*speed+j*Math.PI)*.2:0;
      });
      a.badge.rotation.y=frame*.025;
    });
    props.forEach((o,i)=>{o.rotation.y=frame*.012;o.position.y=.55+Math.sin(frame*.07+i)*.07;});
    renderer.render(originalScene,camera);
  }};
}
