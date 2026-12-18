import fs from "node:fs";
import path from "node:path";
import os from "node:os";
import {fileURLToPath,pathToFileURL} from "node:url";
import {spawnSync,execFileSync} from "node:child_process";
import {createServer} from "node:http";
import {chromium} from "playwright";

const here=path.dirname(fileURLToPath(import.meta.url));
const args=Object.fromEntries(process.argv.slice(2).map((v,i,a)=>v.startsWith("--")?[v.slice(2),a[i+1]]:null).filter(Boolean));
for(const k of ["storyboard","output"])if(!args[k])throw new Error(`Missing --${k}`);
const storyboardPath=path.resolve(args.storyboard), output=path.resolve(args.output);
const fps=Number(args.fps||15),width=Number(args.width||1080),height=Number(args.height||1920);
const voice=args.voice||"en-gb",speed=String(args.speed||155);
const storyboard=JSON.parse(fs.readFileSync(storyboardPath,"utf8"));
if(!Array.isArray(storyboard.scenes)||!storyboard.scenes.length)throw new Error("Storyboard has no scenes.");
const work=fs.mkdtempSync(path.join(os.tmpdir(),"ivy-threejs-"));
let staticServer;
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
 staticServer=createServer((req,res)=>{
  const pathname=decodeURIComponent(new URL(req.url,"http://127.0.0.1").pathname);
  const target=path.resolve(here,"."+pathname);
  if(!target.startsWith(here)){res.writeHead(403);res.end("Forbidden");return;}
  const types={".html":"text/html; charset=utf-8",".js":"text/javascript; charset=utf-8",".json":"application/json"};
  fs.readFile(target,(err,data)=>{if(err){res.writeHead(404);res.end("Not found");return;}res.writeHead(200,{"Content-Type":types[path.extname(target)]||"application/octet-stream","Access-Control-Allow-Origin":"*"});res.end(data);});
 });
 await new Promise(resolve=>staticServer.listen(0,"127.0.0.1",resolve));
 const port=staticServer.address().port;
 const browser=await chromium.launch({headless:true,args:["--no-sandbox","--use-gl=angle","--use-angle=swiftshader","--enable-webgl","--ignore-gpu-blocklist"]});
 const page=await browser.newPage({viewport:{width:432,height:768},deviceScaleFactor:1});
 page.on("pageerror",error=>console.error("Renderer page error:",error.message));
 page.on("console",message=>{if(message.type()==="error")console.error("Renderer console:",message.text());});
 await page.goto(`http://127.0.0.1:${port}/renderer.html`);
 await page.waitForFunction(()=>window.__IVY_READY__===true,{timeout:30000});
 const framePaths=[],previewPaths=[];let globalFrame=0;
 for(let i=0;i<storyboard.scenes.length;i++){
  const row=timing.scenes[i],scene=storyboard.scenes[i],count=Math.max(1,Math.ceil(row.duration_seconds*fps));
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
 await browser.close();
 const audioParts=[];
 for(let i=0;i<wavs.length;i++){
  const part=path.join(work,`audio_${String(i).padStart(3,"0")}.wav`),seconds=timing.scenes[i].duration_seconds;
  run("ffmpeg",["-y","-loglevel","error","-i",wavs[i],"-af",`apad=pad_dur=${Math.max(0,seconds-voiceDurations[i]).toFixed(3)}`,"-t",seconds.toFixed(3),part]);
  audioParts.push(part);
 }
 const concat=path.join(work,"audio-list.txt");fs.writeFileSync(concat,audioParts.map(p=>`file '${p}'`).join("\n")+"\n");
 const audio=path.join(work,"narration.wav");run("ffmpeg",["-y","-loglevel","error","-f","concat","-safe","0","-i",concat,"-c","copy",audio]);
 fs.mkdirSync(path.dirname(output),{recursive:true});
 const silent=path.join(work,"picture.mp4");
 run("ffmpeg",["-y","-loglevel","error","-framerate",String(fps),"-i",path.join(framesDir,"frame_%06d.jpg"),"-vf",`scale=${width}:${height}:flags=lanczos,format=yuv420p`,"-c:v","libx264","-preset","veryfast","-crf","20",silent]);
 run("ffmpeg",["-y","-loglevel","error","-i",silent,"-i",audio,"-map","0:v:0","-map","1:a:0","-c:v","copy","-c:a","aac","-b:a","160k","-shortest","-movflags","+faststart",output]);
 const outDir=path.dirname(output),base=path.basename(output,path.extname(output));
 const framesJson=path.join(work,"frames.json"),previewJson=path.join(work,"previews.json");
 fs.writeFileSync(framesJson,JSON.stringify(framePaths));fs.writeFileSync(previewJson,JSON.stringify(previewPaths));
 const timingOut=path.join(outDir,base+"-timing.json");fs.copyFileSync(timingPath,timingOut);
 const sheet=path.resolve(args["contact-sheet"]||path.join(outDir,base+"-contact-sheet.jpg"));
 run("python",[path.join(here,"contact_sheet.py"),"--frames-json",previewJson,"--output",sheet]);
 const storyboardOut=path.join(outDir,base+"-storyboard.json");fs.copyFileSync(storyboardPath,storyboardOut);
 const qaOut=path.join(outDir,base+"-qa.json");
 run("python",[path.join(here,"qa.py"),"--video",output,"--storyboard",storyboardPath,"--timing",timingPath,"--frames-json",framesJson,"--output",qaOut]);
 console.log(JSON.stringify({output,contact_sheet:sheet,timing:timingOut,qa:qaOut,frames:framePaths.length,preview_frames:previewPaths.length,duration_seconds:timing.total_seconds},null,2));
}finally{if(staticServer)await new Promise(resolve=>staticServer.close(resolve));fs.rmSync(work,{recursive:true,force:true});}
