import * as THREE from "three";
import { M, clamp, idle, blinkAt, camFromKeys } from "./motion.js";
import { createStickman } from "./characters.js";
import { createPaintMaterials } from "./paint.js";

const SKY = {
  city:0x8ca6b9, street:0x8ca6b9, office:0x9aaeb8, studio:0x353947,
  home:0xb4a18b, warehouse:0x75838b, forest:0x7fa1a0, mountains:0x91a9bb,
  railway:0x879eae, laboratory:0x9bb8c4, server_room:0x29394d,
  beach:0x8ec2d1, desert:0xd8b28a, castle:0x8493a0
};
const clamp01 = v => clamp(Number(v) || 0);
const keyOf = value => String(value || "city").toLowerCase().replaceAll(" ", "_").replaceAll("-", "_");

function addBox(parent, w, h, d, material, x, y, z, options = {}) {
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), material);
  mesh.position.set(x, y, z);
  mesh.castShadow = options.cast !== false;
  mesh.receiveShadow = true;
  parent.add(mesh);
  return mesh;
}
function addPlane(parent, w, d, material, x, y, z) {
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(w, d), material);
  mesh.rotation.x = -Math.PI / 2;
  mesh.position.set(x, y, z);
  mesh.receiveShadow = true;
  parent.add(mesh);
  return mesh;
}
function addCylinder(parent, radiusTop, radiusBottom, height, material, x, y, z, segments = 16) {
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radiusTop, radiusBottom, height, segments), material);
  mesh.position.set(x, y, z); mesh.castShadow = true; mesh.receiveShadow = true; parent.add(mesh);
  return mesh;
}
function addTree(parent, mats, x, z, scale = 1, pine = false) {
  const tree = new THREE.Group(); tree.position.set(x, 0, z); tree.scale.setScalar(scale); parent.add(tree);
  addCylinder(tree, .12, .2, 1.45, mats.wood, 0, .72, 0, 9);
  if (pine) {
    for (let i = 0; i < 3; i++) {
      const crown = new THREE.Mesh(new THREE.ConeGeometry(1.05 - i * .15, 1.65, 9), new THREE.MeshStandardMaterial({ color: i % 2 ? 0x41634b : 0x527653, roughness: .95 }));
      crown.position.y = 1.45 + i * .72; crown.castShadow = true; tree.add(crown);
    }
  } else {
    const crown = new THREE.Mesh(new THREE.IcosahedronGeometry(1.05, 1), new THREE.MeshStandardMaterial({ color: 0x557e55, roughness: .95 }));
    crown.position.y = 2.15; crown.scale.set(1.1, 1.05, 1); crown.castShadow = true; tree.add(crown);
    for (let i = 0; i < 5; i++) {
      const leaf = new THREE.Mesh(new THREE.IcosahedronGeometry(.48, 1), new THREE.MeshStandardMaterial({ color: i % 2 ? 0x668e5d : 0x496f4b, roughness: 1 }));
      const a = i * Math.PI * 2 / 5; leaf.position.set(Math.cos(a) * .72, 1.85 + (i % 2) * .45, Math.sin(a) * .72); leaf.castShadow = true; tree.add(leaf);
    }
  }
  return tree;
}
function addLamp(parent, mats, x, z) {
  addCylinder(parent, .045, .065, 4.2, mats.trim, x, 2.1, z, 8);
  addBox(parent, .55, .16, .28, mats.warmLight, x, 4.2, z);
}
function addBuilding(parent, mats, x, z, w, h, d, material, seed = 0) {
  addBox(parent, w, h, d, material, x, h / 2, z);
  addBox(parent, w + .12, .18, d + .12, mats.trim, x, h + .08, z);
  const rows = Math.max(2, Math.floor(h / 1.55));
  const cols = Math.max(2, Math.floor(w / 1.15));
  for (let row = 0; row < rows; row++) for (let col = 0; col < cols; col++) {
    const wx = x - w / 2 + (col + .5) * w / cols;
    const wy = .85 + row * (h - 1.1) / rows;
    addBox(parent, Math.min(.55, w / cols * .55), .58, .045, (row + col + seed) % 4 === 0 ? mats.warmLight : mats.darkGlass, wx, wy, z + d / 2 + .035, { cast:false });
  }
  addBox(parent, w * .18, 1.35, .06, mats.trim, x, .68, z + d / 2 + .07);
}
function createCity(parent, mats) {
  addPlane(parent, 90, 90, mats.asphalt, 0, -.08, 0);
  addPlane(parent, 90, 4.5, mats.concrete, 0, -.015, 5.6);
  addPlane(parent, 90, 4.5, mats.concrete, 0, -.015, -5.6);
  for (let x = -40; x <= 40; x += 8) addBox(parent, 3.6, .035, .13, mats.warmLight, x, -.005, 0, {cast:false});
  const facades = [mats.brick, mats.concrete, mats.plaster, mats.metal];
  for (let i = 0; i < 8; i++) {
    const x = -28 + i * 8;
    addBuilding(parent, mats, x, -15 - (i % 2) * 2, 5.6, 8 + (i * 7 % 13), 4.2, facades[i % facades.length], i);
    addBuilding(parent, mats, x + 2, 17 + (i % 3), 5.1, 7 + (i * 5 % 10), 4, facades[(i + 2) % facades.length], i + 2);
  }
  for (const x of [-22, -7, 9, 24]) { addLamp(parent, mats, x, 4.1); addTree(parent, mats, x + 2.2, 7.6, .72, false); }
  // Parked cars and a busier foreground curb.
  for (const x of [-12, 12]) {
    addBox(parent, 3.2, .85, 1.5, x < 0 ? mats.trim : mats.darkGlass, x, .55, 2.7);
    addBox(parent, 1.8, .45, 1.25, mats.darkGlass, x, 1.15, 2.7);
    for (const wx of [x - 1, x + 1]) addCylinder(parent, .36, .36, .18, mats.trim, wx, .34, 3.45, 16).rotation.x = Math.PI / 2;
  }
}
function createOffice(parent, mats) {
  addPlane(parent, 32, 28, mats.wood, 0, 0, 0);
  addBox(parent, 32, 9, .5, mats.plaster, 0, 4.5, -10);
  addBox(parent, .5, 9, 20, mats.plaster, -15.8, 4.5, 0);
  addBox(parent, .5, 9, 20, mats.plaster, 15.8, 4.5, 0);
  for (let i = 0; i < 4; i++) {
    const x = -11 + i * 7.3;
    addBox(parent, 5.9, 4.8, .12, mats.glass, x, 5.1, -9.68, {cast:false});
    addBox(parent, .12, 5, .18, mats.trim, x, 5.1, -9.55);
    addBox(parent, 5.9, .12, .18, mats.trim, x, 5.1, -9.55);
  }
  for (const x of [-7, 4]) {
    addBox(parent, 5.8, .28, 2.2, mats.wood, x, 1.45, -1.5);
    addBox(parent, .18, 1.35, .18, mats.trim, x - 2.4, .72, -1.5);
    addBox(parent, .18, 1.35, .18, mats.trim, x + 2.4, .72, -1.5);
    addBox(parent, 1.45, 1.05, .12, mats.darkGlass, x, 2.15, -2.15);
    addBox(parent, 1.35, .08, .08, mats.coolLight, x, 2.16, -2.07, {cast:false});
    addBox(parent, .75, .75, .7, mats.trim, x, .8, 1.3);
    addBox(parent, .78, .12, .75, mats.plaster, x, 1.25, 1.3);
  }
  addBox(parent, 3.2, 4.2, .6, mats.wood, 12.5, 2.1, -8.7);
  for (let y = .9; y < 4; y += 1) addBox(parent, 3.25, .08, .72, mats.trim, 12.5, y, -8.25);
  for (const x of [-9, 0, 9]) addBox(parent, 4.5, .12, 2.2, mats.warmLight, x, 8.4, -2, {cast:false});
}
function createHome(parent, mats) {
  addPlane(parent, 28, 24, mats.wood, 0, 0, 0);
  addBox(parent, 28, 8.5, .5, mats.plaster, 0, 4.25, -8);
  addBox(parent, .5, 8.5, 17, mats.plaster, -14, 4.25, 0);
  addBox(parent, .5, 8.5, 17, mats.plaster, 14, 4.25, 0);
  addBox(parent, 5.8, 2.1, 1.15, mats.trim, -5.2, 1.05, -4.2);
  addBox(parent, 5.5, .85, 1.35, mats.plaster, -5.2, 1.8, -4.05);
  for (const x of [-7.2, -3.2]) addBox(parent, .22, 1.5, 1.2, mats.warmLight, x, 1.8, -3.95);
  addBox(parent, 3.4, .28, 2.1, mats.wood, 3.4, .95, -1.7);
  for (const x of [2.2, 4.6]) addBox(parent, .16, .9, .16, mats.trim, x, .45, -1.7);
  addBox(parent, 4.2, 3.5, .45, mats.wood, 9.5, 1.75, -7.3);
  for (let y = .8; y < 3.2; y += .85) addBox(parent, 4.25, .08, .5, mats.trim, 9.5, y, -7.02);
  addBox(parent, 4.5, 3.5, .15, mats.glass, 4.2, 4.8, -7.68);
  addBox(parent, .12, 3.6, .22, mats.trim, 4.2, 4.8, -7.5);
  addBox(parent, 4.5, .12, .22, mats.trim, 4.2, 4.8, -7.5);
  addCylinder(parent, .12, .12, 2.5, mats.trim, -10, 1.25, 2.8, 10);
  addBox(parent, 1.6, .12, 1.6, mats.warmLight, -10, 2.55, 2.8);
}
function createStudio(parent, mats) {
  addPlane(parent, 32, 26, mats.concrete, 0, 0, 0);
  addBox(parent, 32, 9, .45, mats.trim, 0, 4.5, -9);
  for (let i = 0; i < 9; i++) {
    const x = -13 + i * 3.25;
    addBox(parent, 2.5, 5.8, .12, i % 2 ? mats.darkGlass : mats.plaster, x, 3.2, -8.7);
  }
  addBox(parent, 11, .35, 5.2, mats.wood, 0, .18, -3.4);
  for (const x of [-7, 7]) {
    addCylinder(parent, .09, .12, 5.4, mats.trim, x, 2.7, -2, 10);
    addBox(parent, 2.6, .18, 1.2, mats.warmLight, x, 5.35, -2);
  }
  // Tripod camera and a monitor make this read as a production studio.
  addCylinder(parent, .16, .2, 1.8, mats.trim, 7, .9, 3.4, 12);
  for (let i = 0; i < 3; i++) {
    const leg = addBox(parent, .09, 2.2, .09, mats.trim, 7, .9, 3.4);
    leg.rotation.z = (i - 1) * .42;
  }
  addBox(parent, 1.35, .9, .65, mats.darkGlass, 7, 2.15, 3.4);
  addBox(parent, 3.2, 1.8, .12, mats.darkGlass, -8, 2.4, -8.65);
}
function createWarehouse(parent, mats) {
  addPlane(parent, 44, 38, mats.concrete, 0, 0, 0);
  addBox(parent, 44, 11, .5, mats.brick, 0, 5.5, -17);
  for (const x of [-18, -9, 0, 9, 18]) addBox(parent, .28, 10, .35, mats.metal, x, 5, -16.55);
  addBox(parent, 9, 7, .35, mats.metal, 0, 3.5, -16.5);
  for (let row = 0; row < 3; row++) for (let col = 0; col < 5; col++) {
    const x = -13 + col * 6.5, z = -8 + row * 7;
    addBox(parent, 3.2, 2.4, 2.8, row % 2 ? mats.wood : mats.brick, x, 1.2, z);
    addBox(parent, 3.25, .12, 2.85, mats.trim, x, 2.45, z);
  }
  for (const x of [-14, -5, 5, 14]) {
    addCylinder(parent, .12, .12, 8, mats.metal, x, 4, -13, 10);
    addBox(parent, 3.5, .12, .18, mats.metal, x, 8, -13);
  }
}
function createForest(parent, mats) {
  addPlane(parent, 100, 100, mats.grass, 0, -.08, 0);
  const path = addPlane(parent, 9, 65, mats.sand, 0, -.015, 2); path.rotation.z = -.12;
  for (let i = 0; i < 34; i++) {
    const x = -25 + (i * 17 % 51), z = -25 + (i * 23 % 55);
    if (Math.abs(x) < 5 && z > -15 && z < 18) continue;
    addTree(parent, mats, x, z, .75 + (i % 4) * .2, i % 3 !== 0);
  }
  for (let i = 0; i < 18; i++) {
    const rock = new THREE.Mesh(new THREE.DodecahedronGeometry(.55 + (i % 4) * .18, 0), mats.concrete);
    rock.position.set(-23 + (i * 13 % 47), .3, -24 + (i * 19 % 50)); rock.scale.y = .55; rock.castShadow = true; parent.add(rock);
  }
  for (let i = 0; i < 7; i++) {
    const hill = new THREE.Mesh(new THREE.SphereGeometry(13 + i % 3 * 3, 18, 10), mats.grass);
    hill.position.set(-35 + i * 12, -7, -34 - (i % 2) * 5); hill.scale.y = .65; parent.add(hill);
  }
}
function createMountains(parent, mats) {
  addPlane(parent, 100, 100, mats.sand, 0, -.08, 0);
  for (let i = 0; i < 9; i++) {
    const h = 12 + (i * 7 % 15), x = -36 + i * 9, z = -24 - (i % 3) * 4;
    const mountain = new THREE.Mesh(new THREE.ConeGeometry(7 + i % 3, h, 7), new THREE.MeshStandardMaterial({ color: i % 2 ? 0x647d8c : 0x8095a1, roughness: 1 }));
    mountain.position.set(x, h / 2 - .1, z); mountain.castShadow = true; parent.add(mountain);
    const snow = new THREE.Mesh(new THREE.ConeGeometry(2.6 + i % 2, 4.1, 7), new THREE.MeshStandardMaterial({ color: 0xe4e9e8, roughness: .95 }));
    snow.position.set(x, h - 1.8, z); parent.add(snow);
  }
  for (let i = 0; i < 20; i++) addTree(parent, mats, -24 + (i * 11 % 48), -8 + (i * 7 % 22), .55 + (i % 3) * .18, true);
}
function createRailway(parent, mats) {
  addPlane(parent, 70, 38, mats.concrete, 0, -.08, 0);
  addPlane(parent, 70, 6, mats.asphalt, 0, -.015, 1.2);
  for (let x = -30; x <= 30; x += 1.4) addBox(parent, .24, .16, 5.6, mats.wood, x, .04, 1.2);
  for (const z of [-1.1, 3.5]) addBox(parent, 70, .22, .18, mats.metal, 0, .16, z);
  addBox(parent, 70, .22, .18, mats.trim, 0, .1, -6);
  addBox(parent, 70, .3, 3.8, mats.wood, 0, .15, -9);
  for (const x of [-22, -11, 0, 11, 22]) addCylinder(parent, .12, .12, 7, mats.trim, x, 3.5, -10.5, 10);
  addBox(parent, 70, .25, 1.1, mats.metal, 0, 7, -10.5);
  addBox(parent, 4.2, 2.2, 1.6, mats.darkGlass, 0, 1.4, -13.5);
}
function createLab(parent, mats) {
  addPlane(parent, 34, 30, mats.tile, 0, 0, 0);
  addBox(parent, 34, 9, .5, mats.plaster, 0, 4.5, -11);
  for (let i = 0; i < 5; i++) addBox(parent, 5.8, 4.7, .12, mats.glass, -12 + i * 6, 5, -10.7, {cast:false});
  for (const x of [-8, 2, 11]) {
    addBox(parent, 5.2, .22, 2.4, mats.trim, x, 1.35, -2);
    for (const dx of [-2.2, 2.2]) addBox(parent, .14, 1.25, .14, mats.metal, x + dx, .65, -2);
    for (let i = 0; i < 3; i++) addCylinder(parent, .15, .2, .9, mats.glass, x - .8 + i * .8, 1.9, -2, 12);
  }
  for (const x of [-13, 0, 13]) addBox(parent, 4.2, .16, 2.4, mats.warmLight, x, 8.5, -2, {cast:false});
}
function createServerRoom(parent, mats) {
  addPlane(parent, 36, 32, mats.tile, 0, 0, 0);
  addBox(parent, 36, 10, .5, mats.trim, 0, 5, -12);
  for (let row = 0; row < 2; row++) for (let col = 0; col < 6; col++) {
    const x = -14 + col * 5.5, z = -7 + row * 5;
    addBox(parent, 3.6, 7.4, 2.5, mats.metal, x, 3.7, z);
    for (let y = .7; y < 7; y += .85) {
      addBox(parent, 3.15, .48, .07, mats.darkGlass, x, y, z + 1.3, {cast:false});
      for (let led = 0; led < 5; led++) addBox(parent, .07, .07, .05, led % 2 ? mats.coolLight : mats.warmLight, x - 1.3 + led * .52, y, z + 1.36, {cast:false});
    }
  }
}
function createBeach(parent, mats) {
  addPlane(parent, 100, 100, mats.sand, 0, -.08, 0);
  const water = addPlane(parent, 90, 28, mats.glass, 0, -.02, -27);
  water.material = new THREE.MeshStandardMaterial({ color: 0x3c8fa9, roughness: .22, metalness: .08 });
  for (let i = 0; i < 6; i++) addBox(parent, 90, .05, .25, mats.warmLight, 0, .01, -9 - i * 2.6, {cast:false});
  for (let i = 0; i < 6; i++) addTree(parent, mats, -24 + i * 9, 12 + (i % 2) * 4, .85, false);
}
function createDesert(parent, mats) {
  addPlane(parent, 100, 100, mats.sand, 0, -.08, 0);
  for (let i = 0; i < 14; i++) {
    const dune = new THREE.Mesh(new THREE.SphereGeometry(12 + i % 4 * 2, 18, 10), new THREE.MeshStandardMaterial({ color: i % 2 ? 0xc39b6a : 0xd4b17e, roughness: 1 }));
    dune.position.set(-38 + i * 6, -8, -22 - (i % 3) * 7); dune.scale.y = .65; parent.add(dune);
  }
  for (const x of [-14, 0, 14]) {
    addCylinder(parent, .18, .22, 2.8, mats.wood, x, 1.4, 3, 8);
    addCylinder(parent, .1, .1, 1.1, mats.grass, x, 2.8, 3, 8);
  }
}
function createCastle(parent, mats) {
  addPlane(parent, 70, 60, mats.grass, 0, -.08, 0);
  addBox(parent, 18, 9, 2.5, mats.concrete, 0, 4.5, -12);
  for (const x of [-8, 8]) {
    addCylinder(parent, 2.2, 2.4, 13, mats.concrete, x, 6.5, -12, 12);
    const roof = new THREE.Mesh(new THREE.ConeGeometry(2.8, 3.2, 8), new THREE.MeshStandardMaterial({ color: 0x654d43, roughness: .9 }));
    roof.position.set(x, 14.5, -12); parent.add(roof);
  }
  addBox(parent, 3.4, 5.6, .3, mats.wood, 0, 2.8, -10.6);
  for (let i = 0; i < 9; i++) addTree(parent, mats, -27 + i * 6.8, 12 + (i % 2) * 5, .7, true);
}
function buildEnvironment(scene, key, mats) {
  const group = new THREE.Group(); group.name = "ivy-environment-" + key;
  const sky = SKY[key] || SKY.city;
  scene.background = new THREE.Color(sky);
  scene.fog = new THREE.Fog(sky, key === "server_room" || key === "studio" ? 35 : 45, key === "forest" || key === "mountains" ? 100 : 82);
  if (key === "office") createOffice(group, mats);
  else if (key === "studio") createStudio(group, mats);
  else if (key === "home") createHome(group, mats);
  else if (key === "warehouse") createWarehouse(group, mats);
  else if (key === "forest") createForest(group, mats);
  else if (key === "mountains") createMountains(group, mats);
  else if (key === "railway") createRailway(group, mats);
  else if (key === "laboratory") createLab(group, mats);
  else if (key === "server_room") createServerRoom(group, mats);
  else if (key === "beach") createBeach(group, mats);
  else if (key === "desert") createDesert(group, mats);
  else if (key === "castle") createCastle(group, mats);
  else createCity(group, mats);
  scene.add(group);
  return group;
}
function cameraFrame(data, progress) {
  const shot = keyOf(data.shot_size || "medium");
  const framing = {
    extreme_wide:[6.4,22,48], wide:[5.0,18,44], full_body:[4.0,15.5,40],
    medium:[3.4,13.2,37], medium_close_up:[3.0,10.8,34], close_up:[2.8,9.2,32], insert:[2.3,8.1,30]
  }[shot] || [3.4,13.2,37];
  const [y,z,fov] = framing;
  const move = keyOf(data.camera || "push_in");
  const endX = move.includes("left") ? -1.6 : move.includes("right") ? 1.6 : 0;
  const endY = y + (move === "tilt_up" ? 1.1 : move === "tilt_down" ? -1 : 0);
  const endZ = move === "pull_out" ? z + 3.2 : move === "static" ? z : z - 1.8;
  return camFromKeys([
    {f:0,pos:[0,y,z],look:[0,1.55,0],fov},
    {f:30,pos:[endX,endY,endZ],look:[0,1.62,0],fov:fov-1.5}
  ], clamp01(progress) * 30, {creep:0});
}
function clearEnvironment(group) {
  if (!group) return;
  group.traverse(object => { if (object.geometry) object.geometry.dispose(); });
  group.parent?.remove(group);
}

export function createIvyScene(canvas, {width=432,height=768}={}) {
  const scene = new THREE.Scene();
  scene.background = new THREE.Color(SKY.city);
  const camera = new THREE.PerspectiveCamera(37, width / height, .1, 180);
  camera.position.set(0, 3.4, 13.2); camera.lookAt(0, 1.55, 0);
  const renderer = new THREE.WebGLRenderer({canvas, antialias:true, alpha:false, preserveDrawingBuffer:true});
  renderer.setSize(width, height, false);
  renderer.setPixelRatio(1);
  renderer.shadowMap.enabled = true;
  renderer.shadowMap.type = THREE.PCFSoftShadowMap;
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.12;

  const hemi = new THREE.HemisphereLight(0xdceaff, 0x51463b, 1.55); scene.add(hemi);
  const keyLight = new THREE.DirectionalLight(0xffe2c2, 3.0);
  keyLight.position.set(-7, 12, 8); keyLight.castShadow = true;
  keyLight.shadow.mapSize.set(1024, 1024);
  keyLight.shadow.camera.left = -24; keyLight.shadow.camera.right = 24;
  keyLight.shadow.camera.top = 22; keyLight.shadow.camera.bottom = -22;
  keyLight.shadow.bias = -.0005; scene.add(keyLight);
  const rim = new THREE.DirectionalLight(0x9dcfff, 1.7); rim.position.set(8, 7, -8); scene.add(rim);
  const fill = new THREE.PointLight(0xffc58d, .8, 40); fill.position.set(0, 6, 7); scene.add(fill);

  const mats = createPaintMaterials();
  let activeIndex = -1, environment = null, actors = [];
  return {
    render(data, index, progress, frame) {
      if (activeIndex !== index) {
        actors.forEach(actor => { scene.remove(actor.root); actor.dispose(); });
        actors = [];
        clearEnvironment(environment);
        const env = keyOf(data.environment || data.environment_id || "city");
        environment = buildEnvironment(scene, env, mats);
        const ids = Array.isArray(data.character_ids) && data.character_ids.length
          ? data.character_ids
          : [data.character || "ivy"];
        const positions = Array.isArray(data.character_positions) ? data.character_positions : [];
        actors = ids.map((id, i) => createStickman(THREE, scene, id, Number(positions[i] ?? (ids.length === 1 ? 0 : i === 0 ? -.95 : .95)), Number(data.character_scale || 1)));
        activeIndex = index;
      }

      const move = keyOf(data.camera || "push_in");
      const c = cameraFrame(data, progress);
      camera.position.set(...c.pos); camera.lookAt(...c.look);
      camera.fov = c.fov; camera.updateProjectionMatrix();

      const action = keyOf(data.action || "talk");
      const expression = keyOf(data.expression || (action === "celebrate" ? "happy" : action === "react" ? "surprised" : action === "think" ? "worried" : "neutral"));
      actors.forEach((actor, i) => actor.update(frame + i * 7, action, expression, progress));

      // A subtle moving key-light gives the shot life without changing the narration timeline.
      const pulse = Math.sin(frame * .018) * .06;
      keyLight.position.x = -7 + pulse;
      fill.intensity = .78 + Math.sin(frame * .035) * .05;
      renderer.render(scene, camera);
    }
  };
}
