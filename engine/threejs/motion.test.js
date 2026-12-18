import test from "node:test";
import assert from "node:assert/strict";
import {M,clamp,lerp,spline,idle,blinkAt,walk,camFromKeys} from "./motion.js";

test("clamp and interpolation stay within expected bounds",()=>{
  assert.equal(clamp(2),1); assert.equal(clamp(-1),0); assert.equal(lerp(0,10,.25),2.5);
});
test("spline returns exact endpoints",()=>{
  const pts=[[0,0,0],[1,2,3],[4,5,6]];
  assert.deepEqual(spline(pts,0),pts[0]); assert.deepEqual(spline(pts,1),pts[2]);
});
test("camera key interpolation is deterministic",()=>{
  const keys=[{f:0,pos:[0,0,10],look:[0,0,0],fov:40},{f:30,pos:[0,2,8],look:[0,0,0],fov:35}];
  const a=camFromKeys(keys,15),b=camFromKeys(keys,15);
  assert.deepEqual(a,b); assert.ok(a.pos[1]>0 && a.pos[1]<2);
});
test("idle, blink and walk helpers return finite motion values",()=>{
  const i=idle(10,2),w=walk(60,0);
  assert.ok(Number.isFinite(i.bob)); assert.ok(blinkAt(10,2)>=0);
  assert.ok(w.dist>0 && w.phase>=0 && w.phase<1);
  assert.ok(M.smooth(.5)>0 && M.smooth(.5)<1);
});
