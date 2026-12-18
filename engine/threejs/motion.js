// Ported from the supplied cartoon-short-kit motion.js. Deterministic camera and character motion helpers.
export const clamp = (x, a = 0, b = 1) => Math.max(a, Math.min(b, x));
export const lerp = (a, b, t) => a + (b - a) * t;
export const lerp3 = (a, b, t) => a.map((v, i) => lerp(v, b[i], t));
export const ramp = (f, a, b) => clamp((f - a) / (b - a));
export const M = {
  smooth: t => { t = clamp(t); return t*t*t*(t*(t*6-15)+10); },
  easeOut: t => 1-Math.pow(1-clamp(t),3),
  easeIn: t => Math.pow(clamp(t),3),
  back: (t,s=1.7) => { t=clamp(t)-1; return t*t*((s+1)*t+s)+1; },
  anticip: (t,s=.12) => { t=clamp(t); return t<.25 ? -s*Math.sin(t/.25*Math.PI) : M.back((t-.25)/.75); },
  spring: (t,freq=3,damp=5) => 1-Math.exp(-damp*Math.max(0,t))*Math.cos(freq*2*Math.PI*Math.max(0,t))
};
export const spline = (pts,u) => {
  const n=pts.length-1, x=clamp(u)*n, i=Math.min(n-1,Math.floor(x)), t=x-i;
  const p0=pts[Math.max(0,i-1)],p1=pts[i],p2=pts[i+1],p3=pts[Math.min(n,i+2)];
  return p1.map((_,k)=>.5*(2*p1[k]+(-p0[k]+p2[k])*t+(2*p0[k]-5*p1[k]+4*p2[k]-p3[k])*t*t+(-p0[k]+3*p1[k]-3*p2[k]+p3[k])*t*t*t));
};
export const camFromKeys = (keys,frame,{creep=.0012,kicks=[]}={}) => {
  let c;
  if(frame<=keys[0].f)c={...keys[0]};
  else if(frame>=keys[keys.length-1].f)c={...keys[keys.length-1]};
  else {
    const i=keys.findIndex((k,j)=>frame>=k.f&&frame<=keys[j+1].f),a=keys[i],b=keys[i+1];
    const ease=M[b.ease||"smooth"],t=ease((frame-a.f)/(b.f-a.f));
    c=b.path?{pos:spline([a.pos,...b.path,b.pos],t),look:lerp3(a.look,b.look,t),fov:lerp(a.fov,b.fov,t),roll:lerp(a.roll||0,b.roll||0,t)}:{pos:lerp3(a.pos,b.pos,t),look:lerp3(a.look,b.look,t),fov:lerp(a.fov,b.fov,t),roll:lerp(a.roll||0,b.roll||0,t)};
  }
  c.fov*=1-creep*Math.max(0,frame-keys[0].f)*.15;
  for(const k of kicks){const d=frame-k.f;if(d>=0&&d<7){const s=(d%2?-1:1)*k.a*(1-d/7);c.look=[c.look[0],c.look[1]+s*3,c.look[2]+s*2];c.roll=(c.roll||0)+s*20;}}
  return c;
};
export const idle = (f,seed=1)=>({bob:.006*Math.sin((f+seed*11)*.11),tilt:1.2*Math.sin((f+seed*7)*.05),headTilt:1.5*Math.sin((f+seed*5)*.037+1)});
export const blinkAt = (f,seed)=>{const per=38+(seed*17)%31,ph=(f+seed*13)%per;return ph<2?.5:ph<4?1:0;};
export const walk = (f,f0,speed=1.1,stride=.8)=>{const t=Math.max(0,f-f0)/30;return{dist:t*speed,phase:(t*speed/(2*stride))%1};};
export const q = (x,n=2)=>Math.round(x*10**n)/10**n;
