import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import {fileURLToPath} from "node:url";
import {spawnSync,execFileSync} from "node:child_process";
import {createServer} from "node:http";
import {chromium} from "playwright";

const here=path.dirname(fileURLToPath(import.meta.url));
const args=Object.fromEntries(process.argv.slice(2).map((v,i,a)=>v.startsWith("--")?[v.slice(2),a[i+1]]:null).filter(Boolean));
for(const k of ["storyboard","output"])if(!args[k])throw new Error(`Missing --${k}`);
const storyboardPath=path.resolve(args.storyboard), output=path.resolve(args.output);
const fps=Number(args.fps||15),width=Number(args.width||1080),height=Number(args.height||1920);
if(!Number.isInteger(fps)||fps<=0)throw new Error("--fps must be a positive integer.");
if(!Number.isInteger(width)||width<=0||!Number.isInteger(height)||height<=0)throw new Error("--width and --height must be positive integers.");
const voice=args.voice||"en-gb",speed=String(args.speed||155);
const storyboard=JSON.parse(fs.readFileSync(storyboardPath,"utf8"));
if(!Array.isArray(storyboard.scenes)||!storyboard.scenes.length)throw new Error("Storyboard has no scenes.");
const work=fs.mkdtempSync(path.join(os.tmpdir(),"ivy-threejs-"));
let staticServer,browser;
const framesDir=path.join(work,"frames");fs.mkdirSync(framesDir);
const wavs=[],voiceDurations=[];
function run(cmd,argv){const r=spawnSync(cmd,argv,{encoding:"utf8"});if(r.status!==0)throw new Error(`${cmd} failed: ${r.stderr||r.stdout}`);return r.stdout.trim();}
function durationOf(wav){return Number(run("ffprobe",["-v","error","-show_entries","format=duration","-of","default=noprint_wrappers=1:nokey=1",wav]));}
try{
 for(let i=0;i<storyboard.scenes.length;i++){
  const text=String(storyboard.scenes[i].narration||"").trim();if(!text)throw new Error(`Scene ${i+1} has no narration`);
  const wav=path.join(work,`voice_${String(i).padStart(3,"0")}.wav`);
  execFileSync(process.env.ESPEAK||"espeak-ng",["-v",voice,"-s",speed,"-w",wav,text]);
  wavs.push(wav);voiceDurations.push(durationOf(wav));
 }
 const durationsJson=path.join(work,"voice-durations.json"),timingPath=path.join(work,"timing.json");
 fs.writeFileSync(durationsJson,JSON.stringify(voiceDurations));
 run("python",[path.join(here,"timing.py"),"--storyboard",storyboardPath,"--voice-durations-json",durationsJson,"--output",timingPath,"--fps",String(fps)]);
 const timing=JSON.parse(fs.readFileSync(timingPath,"utf8"));
 const mime={".html":"text/html; charset=utf-8",".js":"text/javascript; charset=utf-8",".mjs":"text/javascript; charset=utf-8",".json":"application/json; charset=utf-8",".css":"text/css; charset=utf-8",".wasm":"application/wasm"};
 staticServer=createServer((req,res)=>{
  if(req.method!=="GET"&&req.method!=="HEAD"){res.writeHead(405,{"Allow":"GET, HEAD"});res.end();return;}
  let pathname;
  try{pathname=decodeURIComponent(new URL(req.url,"http://127.0.0.1").pathname);}catch{res.writeHead(400);res.end("Bad request");return;}
  const target=path.resolve(here,"."+pathname),relative=path.relative(here,target);
  if(relative.startsWith("..")||path.isAbsolute(relative)){res.writeHead(403);res.end("Forbidden");return;}
  fs.readFile(target,(err,data)=>{
   if(err){res.writeHead(err.code==="ENOENT"?404:500,{"Content-Type":"text/plain; charset=utf-8"});res.end(err.code==="ENOENT"?"Not found":"Unable to read renderer asset");return;}
   res.writeHead(200,{"Content-Type":mime[path.extname(target)]||"application/octet-stream","Cache-Control":"no-store","X-Content-Type-Options":"nosniff"});
   if(req.method==="HEAD")res.end();else res.end(data);
  });
 });
 await new Promise((resolve,reject)=>{staticServer.once("error",reject);staticServer.listen(0,"127.0.0.1",resolve);});
 const port=staticServer.address().port,baseUrl=`http://127.0.0.1:${port}`;
 for(const asset of ["/renderer.html","/renderer.js","/scene.js","/motion.js","/node_modules/three/build/three.module.js"]){
  const response=await fetch(baseUrl+asset);
  if(!response.ok)throw new Error(`Renderer asset failed to load (${response.status}): ${asset}`);
 }
 browser=await chromium.launch({headless:true,args:["--no-sandbox","--use-gl=angle","--use-angle=swiftshader","--enable-webgl","--ignore-gpu-blocklist"]});
 const page=await browser.newPage({viewport:{width:432,height:768},deviceScaleFactor:1});
 const browserErrors=[];
 page.on("pageerror",error=>browserErrors.push(error.message));
 page.on("requestfailed",request=>browserErrors.push(`Request failed: ${request.url()} — ${request.failure()?.errorText||"unknown error"}`));
 page.on("response",response=>{if(response.status()>=400&&/\\.(?:m?js)(?:[?#]|$)/i.test(response.url()))browserErrors.push(`Module request returned ${response.status()}: ${response.url()}`);});
 await page.goto(`${baseUrl}/renderer.html`,{waitUntil:"load"});
 await page.waitForFunction(()=>window.__IVY_READY__===true||Boolean(window.__IVY_ERROR__),null,{timeout:30000});
 const startupError=await page.evaluate(()=>window.__IVY_ERROR__);
 if(startupError)throw new Error(`Three.js renderer failed to initialize: ${startupError}`);
 if(browserErrors.length)throw new Error(`Browser startup errors:\n${browserErrors.join("\n")}`);
 const framePaths=[],previewPaths=[];let globalFrame=0;
 for(let i=0;i<storyboard.scenes.length;i++){
  const row=timing.scenes[i],scene=storyboard.scenes[i],count=row.frame_count;
  for(let j=0;j<count;j++){
   const progress=count===1?1:j/(count-1),file=path.join(framesDir,`frame_${String(globalFrame).padStart(6,"0")}.jpg`);
   await page.evaluate(({scene,index,progress,frame})=>window.__IVY_RENDER_FRAME__(scene,index,progress,frame),{scene,index:i,progress,frame:globalFrame});
   const fade=scene.transition==="cut"?0:.08;
   const opacity=fade?Math.max(0,Math.min(1,progress/fade,(1-progress)/fade)):1;
   await page.locator("#frame").evaluate((el,a)=>{el.style.opacity=String(a);},opacity);
   await page.locator("#frame").screenshot({path:file,type:"jpeg",quality:88});
   framePaths.push(file);
   if(j===Math.floor(count/2))previewPaths.push(file);
   globalFrame++;
  }
 }
 if(globalFrame!==timing.total_frames)throw new Error(`Frame timeline mismatch: rendered ${globalFrame}, expected ${timing.total_frames}.`);
 if(browserErrors.length)throw new Error(`Browser errors during render:\n${browserErrors.join("\n")}`);
 await browser.close();browser=null;
 const audioParts=[];
 for(let i=0;i<wavs.length;i++){
  const row=timing.scenes[i],part=path.join(work,`audio_${String(i).padStart(3,"0")}.wav`);
  run("ffmpeg",["-y","-loglevel","error","-i",wavs[i],"-af",`aresample=${timing.sample_rate},apad,atrim=end_sample=${row.audio_samples},asetpts=PTS-STARTPTS`,"-ar",String(timing.sample_rate),"-ac","1","-c:a","pcm_s16le",part]);
  audioParts.push(part);
 }
 const concat=path.join(work,"audio-list.txt");fs.writeFileSync(concat,audioParts.map(p=>`file '${p}'`).join("\n")+"\n");
 const audio=path.join(work,"narration.wav");run("ffmpeg",["-y","-loglevel","error","-f","concat","-safe","0","-i",concat,"-c","copy",audio]);
 const audioInfo=JSON.parse(run("ffprobe",["-v","error","-show_entries","stream=sample_rate,duration_ts,time_base","-show_entries","format=duration","-of","json",audio]));
 const audioDuration=Number(audioInfo.format?.duration||0);
 if(Math.abs(audioDuration-timing.total_seconds)>1/timing.sample_rate)throw new Error(`Audio timeline mismatch: ${audioDuration}s vs ${timing.total_seconds}s.`);
 fs.mkdirSync(path.dirname(output),{recursive:true});
 const silent=path.join(work,"picture.mp4");
 run("ffmpeg",["-y","-loglevel","error","-framerate",String(fps),"-i",path.join(framesDir,"frame_%06d.jpg"),"-frames:v",String(timing.total_frames),"-vf",`scale=${width}:${height}:flags=lanczos,format=yuv420p`,"-c:v","libx264","-preset","veryfast","-crf","20",silent]);
 run("ffmpeg",["-y","-loglevel","error","-i",silent,"-i",audio,"-map","0:v:0","-map","1:a:0","-c:v","copy","-c:a","aac","-b:a","160k","-t",String(timing.total_seconds),"-movflags","+faststart",output]);
 const outDir=path.dirname(output),base=path.basename(output,path.extname(output));
 const framesJson=path.join(work,"frames.json"),previewJson=path.join(work,"previews.json");
 fs.writeFileSync(framesJson,JSON.stringify(framePaths));fs.writeFileSync(previewJson,JSON.stringify(previewPaths));
 const timingOut=path.join(outDir,base+"-timing.json");fs.copyFileSync(timingPath,timingOut);
 const sheet=path.resolve(args["contact-sheet"]||path.join(outDir,base+"-contact-sheet.jpg"));
 run("python",[path.join(here,"contact_sheet.py"),"--frames-json",previewJson,"--output",sheet]);
 const storyboardOut=path.join(outDir,base+"-storyboard.json");fs.copyFileSync(storyboardPath,storyboardOut);
 const qaOut=path.join(outDir,base+"-qa.json");
 run("python",[path.join(here,"qa.py"),"--video",output,"--storyboard",storyboardPath,"--timing",timingPath,"--frames-json",framesJson,"--output",qaOut]);
 console.log(JSON.stringify({output,contact_sheet:sheet,timing:timingOut,qa:qaOut,frames:framePaths.length,preview_frames:previewPaths.length,duration_seconds:timing.total_seconds,audio_duration_seconds:audioDuration},null,2));
}finally{
 if(browser)await browser.close().catch(()=>{});
 if(staticServer)await new Promise(resolve=>staticServer.close(resolve));
 fs.rmSync(work,{recursive:true,force:true});
}
