"""Ivy Clips V4 renderer: reference-aware 2D characters, cinematic scene templates and camera motion."""
import argparse, json, math, shutil, subprocess, tempfile, wave
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageEnhance, ImageFilter

W, H, FPS = 720, 1280, 15
ROOT = Path(__file__).resolve().parents[1]
ENV = {
 "city":("#6FADE0","#E7A36E","#453D4B"), "office":("#7FB8D8","#E4C49A","#66524A"),
 "studio":("#30254C","#8C5D78","#352D45"), "home":("#9ABBC5","#D6B99B","#61544C"),
 "street":("#77B5DC","#E9B47C","#594B48"), "warehouse":("#4D627D","#C17B53","#403D48"),
 "railway":("#77B8E8","#E7A16D","#4C3944"), "mountains":("#72A9D5","#E9B68C","#514B4C"),
 "laboratory":("#638DAE","#D6DDE0","#3C4C58"), "castle":("#657FA4","#D6A47B","#51414A")
}
MOVES={"static","push_in","pull_out","pan_left","pan_right","slow_dolly","tracking_left","tracking_right","orbit_left","orbit_right","tilt_up","tilt_down"}
ACTIONS={"idle","talk","explain","point","think","walk","run","celebrate","react"}
FONTS=["/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf","C:/Windows/Fonts/arialbd.ttf"]

def load_json(path, default):
 try: return json.loads(Path(path).read_text(encoding="utf-8"))
 except (OSError, ValueError): return default

def get_font(size):
 for p in FONTS:
  if Path(p).exists(): return ImageFont.truetype(p,size)
 return ImageFont.load_default()

def ease(t, mode):
 t=max(0,min(1,t))
 if mode=="ease_in": return t*t
 if mode=="ease_out": return 1-(1-t)*(1-t)
 if mode=="smoother": return t*t*t*(t*(t*6-15)+10)
 if mode=="ease_in_out": return t*t*(3-2*t)
 return t

def palette_from_reference(path, fallback):
 if not path or not Path(path).is_file(): return fallback
 try:
  im=Image.open(path).convert("RGB")
  # Sample the central picture area, excluding most phone UI bars.
  w,h=im.size
  im=im.crop((int(w*.05),int(h*.05),int(w*.95),int(h*.78))).resize((180,180))
  q=im.quantize(colors=8,method=Image.Quantize.MEDIANCUT).convert("RGB")
  colors=q.getcolors(180*180) or []
  colors.sort(reverse=True)
  chosen=[]
  for _,c in colors:
   if max(c)-min(c)>35 and sum(c)>180:
    chosen.append("#%02X%02X%02X"%c)
   if len(chosen)==6: break
  return chosen or fallback
 except Exception: return fallback

def resolve_scene(scene, templates):
 base=dict(templates.get(scene.get("template_id",""),{}))
 base.update(scene)
 return base

def draw_bg(im, scene, frame, style, palette):
 d=ImageDraw.Draw(im)
 env=str(scene.get("environment",scene.get("environment_id","city"))).lower()
 env_name=str(scene.get("environment_name",env)).lower()
 if any(k in env_name for k in ("office","bank","boardroom","business","trading","financial")): env_key="office"
 elif any(k in env_name for k in ("home","living","apartment","bedroom","kitchen","family")): env_key="home"
 elif any(k in env_name for k in ("station","railway","platform","train")): env_key="railway"
 elif any(k in env_name for k in ("lab","server","data","robot","technology","computer")): env_key="laboratory"
 elif any(k in env_name for k in ("castle","medieval","historic","ancient","forum","village")): env_key="castle"
 elif any(k in env_name for k in ("mountain","forest","beach","river","farm","desert","garden","park","coast")): env_key="mountains"
 elif any(k in env_name for k in ("warehouse","factory","industrial","workshop","loading","construction")): env_key="warehouse"
 elif any(k in env_name for k in ("street","avenue","city","downtown","intersection","alley","market","plaza","road")): env_key="street"
 else: env_key="city"
 top,bottom,ground=ENV.get(env_key,ENV["city"])
 if style.get("sky_top"): top=style["sky_top"]
 if style.get("sky_bottom"): bottom=style["sky_bottom"]
 if style.get("ground"): ground=style["ground"]
 # Reference-derived colours are used as an actual frame grade.
 if palette and style.get("reference_influence",0)>0:
  amount=max(0,min(1,float(style.get("reference_influence",1))))
  try:
   from PIL import ImageColor
   c=ImageColor.getrgb(palette[0]); top="#%02X%02X%02X"%tuple(int(a*(1-amount*.22)+b*amount*.22) for a,b in zip(ImageColor.getrgb(top),c))
  except Exception: pass
 a=tuple(int(top[i:i+2],16) for i in (1,3,5)); b=tuple(int(bottom[i:i+2],16) for i in (1,3,5))
 for y in range(H):
  t=y/H; col=tuple(int(a[k]*(1-t)+b[k]*t) for k in range(3))
  d.line((0,y,W,y),fill=col)
 horizon=760
 d.ellipse((W-155,105,W-65,195),fill="#F7D18B")
 # layered distant terrain/buildings
 for layer in range(3):
  col=["#536A83","#40566E","#34485E"][layer]
  shift=int((frame*(layer+1)*.12)%160)
  if env in ("mountains","castle"):
   for x in range(-220,W+220,230):
    xx=x-shift
    d.polygon([(xx,horizon),(xx+100,350-layer*55),(xx+220,horizon)],fill=col)
    if env=="mountains": d.polygon([(xx+75,390-layer*55),(xx+100,350-layer*55),(xx+130,400-layer*55)],fill="#E9E8DF")
  else:
   for x in range(-180,W+180,150):
    xx=x-shift; hh=170+((x//150*41+layer*67)%270)
    d.rectangle((xx,horizon-hh,xx+132,horizon),fill=col)
    for wx in range(xx+18,xx+120,34):
     for wy in range(horizon-hh+25,horizon-18,48): d.rectangle((wx,wy,wx+9,wy+14),fill="#F1C88C")
 d.rectangle((0,horizon,W,H),fill=ground)
 # stylised perspective floor
 d.polygon([(0,horizon),(W,horizon),(W,H),(0,H)],fill=ground)
 for x in range(-W,W*2,145): d.line((W//2,horizon,x,H),fill="#FFFFFF",width=2)
 # environment-specific landmark silhouettes
 if env=="railway":
  for y in (880,940): d.line((0,y,W,y-35),fill="#D5C5B0",width=9)
  for x in range(-50,W,85): d.line((x,870,x+40,1010),fill="#3C3538",width=5)
 elif env=="laboratory":
  for x in (55,520):
   d.rounded_rectangle((x,330,x+135,700),18,fill="#A8D3D8",outline="#243C55",width=7)
   d.line((x+15,420,x+120,420),fill="#E8F4E8",width=6)
 elif env=="castle":
  for x in (45,560):
   d.rectangle((x,470,x+105,790),fill="#6E7180",outline="#252C42",width=7)
   d.polygon([(x-12,470),(x+52,365),(x+118,470)],fill="#8B5360")
 # template props as legible focal geometry
 for prop in scene.get("props",[]):
  if prop in ("hero_object","reveal_object"):
   d.ellipse((W//2-82,650,W//2+82,814),fill="#F2C35D",outline="#35283A",width=9)
   d.ellipse((W//2-35,690,W//2+35,760),fill="#FFF0C5")
  elif prop=="foreground_silhouette":
   d.polygon([(0,780),(100,620),(190,790)],fill="#26334A")

def draw_character(layer, cx, ground, t, char, action, expression, speaking, scale=1.0, phase_offset=0):
 d=ImageDraw.Draw(layer)
 s=max(.45,min(1.7,float(scale))); ink=char.get("outline","#24172D"); lw=max(3,int(char.get("outline_width",7)*s))
 body=char.get("body_color","#6D48B8"); skin=char.get("head_color","#FFF4E8"); accent=char.get("accent","#F4C95D")
 sway=math.sin((t+phase_offset)*math.tau); bob=math.sin((t+phase_offset)*math.tau*2)*7*s
 head_r=43*s; head_y=ground-245*s+bob; torso_top=head_y+head_r*.88; hip=ground-90*s+bob
 # shadow
 d.ellipse((cx-72*s,ground-1,cx+72*s,ground+24*s),fill="#241F2D")
 # legs with gait cycle
 stride=(math.sin(t*math.tau*2)*34*s) if action in ("walk","run") else 5*s*sway
 legw=max(5,int(13*s))
 d.line((cx-7*s,hip,cx-31*s+stride,ground-40*s,cx-36*s+stride,ground),fill=ink,width=legw+lw,joint="curve")
 d.line((cx+7*s,hip,cx+31*s-stride,ground-40*s,cx+36*s-stride,ground),fill=ink,width=legw+lw,joint="curve")
 d.line((cx-7*s,hip,cx-31*s+stride,ground-40*s,cx-36*s+stride,ground),fill=body,width=legw,joint="curve")
 d.line((cx+7*s,hip,cx+31*s-stride,ground-40*s,cx+36*s-stride,ground),fill=body,width=legw,joint="curve")
 # jacket/torso
 d.rounded_rectangle((cx-34*s,torso_top,cx+34*s,hip),radius=18*s,fill=body,outline=ink,width=lw)
 d.line((cx,torso_top+7*s,cx,hip-4*s),fill=accent,width=max(2,int(4*s))
 )
 # arms: action phases include a brief anticipation and settle
 anticip=max(0,1-abs(t-.16)/.16); settle=max(0,1-abs(t-.86)/.14)
 swing=sway*12*s
 poses={
  "think":((-38,-12,-25,-65),(38,35,68,30)),
  "point":((-40,25,-78,75),(42,-8,118,-35)),
  "celebrate":((-40,-45,-65,-95),(40,-45,65,-95)),
  "explain":((-48,20,-98,2),(48,18,102,-18)),
  "react":((-42,-5,-75,-55),(42,-5,75,-55))
 }
 if action in poses: arms=poses[action]
 else: arms=((-42,22,-78,45+swing),(42,22,78,45-swing))
 if action=="walk" or action=="run":
  arms=((-42,15,-66,-25-swing),(42,15,66,-25+swing))
 if action=="talk": arms=((-42,25,-76,48+swing),(42,25,76,48-swing))
 if anticip: arms=tuple(tuple(v*(1-anticip*.18) for v in a) for a in arms)
 if settle: arms=tuple(tuple(v*(1-settle*.12) for v in a) for a in arms)
 for side in arms:
  pts=[(cx+side[0]*s,torso_top+side[1]*s),(cx+side[2]*s,torso_top+side[3]*s)]
  d.line(pts,fill=ink,width=lw+int(11*s))
  d.line(pts,fill=body,width=max(4,int(11*s)),joint="curve")
 # bean head, outline and facial acting
 box=(cx-head_r,head_y-head_r,cx+head_r,head_y+head_r*.95)
 d.ellipse(box,fill=skin,outline=ink,width=lw)
 eye_y=head_y-4*s; eye_dx=15*s
 if expression=="surprised": eye_r=5*s
 else: eye_r=4*s
 d.ellipse((cx-eye_dx-eye_r,eye_y-eye_r,cx-eye_dx+eye_r,eye_y+eye_r),fill=ink)
 d.ellipse((cx+eye_dx-eye_r,eye_y-eye_r,cx+eye_dx+eye_r,eye_y+eye_r),fill=ink)
 mouth_y=head_y+19*s
 if speaking and int(t*24)%2==0:
  d.ellipse((cx-8*s,mouth_y-2*s,cx+8*s,mouth_y+10*s),outline=ink,width=max(2,int(3*s)))
 elif expression in ("happy","determined"):
  d.arc((cx-12*s,mouth_y-8*s,cx+12*s,mouth_y+12*s),0,180,fill=ink,width=max(2,int(3*s)))
 else: d.line((cx-9*s,mouth_y,cx+9*s,mouth_y),fill=ink,width=max(2,int(3*s)))
 # signature accessory
 if char.get("accessory")=="round spectacles":
  for ex in (cx-eye_dx,cx+eye_dx): d.ellipse((ex-9*s,eye_y-9*s,ex+9*s,eye_y+9*s),outline=accent,width=max(2,int(3*s)))
 if char.get("accessory")=="small gold pin": d.ellipse((cx+16*s,torso_top+25*s,cx+24*s,torso_top+33*s),fill=accent,outline=ink,width=1)

def camera_frame(im, scene, p, style):
 move=scene.get("camera",style.get("camera_default","static"))
 if move not in MOVES: move="static"
 e=ease(p,scene.get("camera_easing","smoother"))
 zoom={"push_in":1+.13*e,"slow_dolly":1+.10*e,"pull_out":1.12-.12*e,"orbit_left":1+.07*e,"orbit_right":1+.07*e,"pan_left":1.06,"pan_right":1.06,"tracking_left":1.05,"tracking_right":1.05,"tilt_up":1.05,"tilt_down":1.05}.get(move,1)
 dx={"pan_left":-38*e,"pan_right":38*e,"tracking_left":-24*e,"tracking_right":24*e,"orbit_left":-22*math.sin(e*math.pi),"orbit_right":22*math.sin(e*math.pi)}.get(move,0)
 dy={"tilt_up":-24*e,"tilt_down":24*e}.get(move,0)
 nw,nh=int(W*zoom),int(H*zoom)
 im=im.resize((nw,nh),Image.Resampling.LANCZOS)
 left=max(0,min(nw-W,(nw-W)//2-int(dx))); top=max(0,min(nh-H,(nh-H)//2+int(dy)))
 return im.crop((left,top,left+W,top+H))

def make_frame(scene, idx, count, frame, total_frames, elapsed, speech_dur, style, chars, templates, palette, path):
 scene=resolve_scene(scene,templates); im=Image.new("RGB",(W,H)); draw_bg(im,scene,frame,style,palette)
 dof=scene.get("depth_of_field","deep")
 if dof=="shallow": im=im.filter(ImageFilter.GaussianBlur(2.4))
 elif dof=="medium": im=im.filter(ImageFilter.GaussianBlur(1.0))
 layer=Image.new("RGBA",(W,H),(0,0,0,0))
 ids=scene.get("character_ids") or [scene.get("character","ivy")]
 positions=scene.get("character_positions") or ([.34,.68][:len(ids)] if len(ids)>1 else [float(scene.get("character_x",.5))])
 scale=float(scene.get("character_scale",1.0))
 action=scene.get("action",scene.get("pose","talk")); expression=scene.get("expression","neutral")
 for n,cid in enumerate(ids):
  c=chars.get(cid,chars.get("ivy",{}))
  x=int(W*float(positions[min(n,len(positions)-1)]))
  ground=int(scene.get("ground_y",970))
  draw_character(layer,x,ground,elapsed/max(.1,float(scene.get("duration",1))),c,action,expression,elapsed<speech_dur,scale,phase_offset=n*.21)
 im=Image.alpha_composite(im.convert("RGBA"),layer).convert("RGB")
 p=(elapsed/max(.1,float(scene.get("duration",1))))
 im=camera_frame(im,scene,p,style)
 # Optional requested caption only; reference kit default is clean frame without title/subtitle UI.
 if scene.get("caption") and scene.get("show_caption",style.get("caption_default",False)):
  d=ImageDraw.Draw(im); f=get_font(25); txt=str(scene["caption"])
  lines=[]; line=""
  for word in txt.split():
   trial=(line+" "+word).strip()
   if d.textbbox((0,0),trial,font=f)[2] < W-70: line=trial
   else:
    if line: lines.append(line)
    line=word
  if line: lines.append(line)
  y=H-145-len(lines)*34
  d.rounded_rectangle((22,y-12,W-22,H-35),radius=18,fill=(20,17,30))
  for line in lines[:3]: d.text((38,y),line,font=f,fill="white",stroke_width=1,stroke_fill="#24172D"); y+=34
 # Lighting profile controls final grade and contrast, not just metadata.
 lighting=scene.get("lighting",scene.get("lighting_profile","warm_directional"))
 if lighting in ("dramatic_rim","spotlight"): im=ImageEnhance.Contrast(im).enhance(1.16)
 elif lighting=="soft_key": im=ImageEnhance.Contrast(im).enhance(.94)
 tint={"golden_hour":"#F3B46B","warm_directional":"#F3B46B","night_blue":"#456A9B","cool":"#80A9D1"}.get(lighting)
 if tint:
  overlay=Image.new("RGB",im.size,tint); im=Image.blend(im,overlay,.075)
 if style.get("reference_influence",0)>0: im=ImageEnhance.Color(im).enhance(1.0+.22*float(style["reference_influence"]))
 im.save(path,quality=90)

def wav_duration(path):
 with wave.open(str(path),"rb") as w: return w.getnframes()/w.getframerate()

def speak(text,out,voice,speed):
 exe=shutil.which("espeak-ng") or shutil.which("espeak")
 if not exe: raise RuntimeError("eSpeak NG is required for generated narration.")
 subprocess.run([exe,"-v",voice,"-s",str(speed),"-w",str(out),text],check=True)

def main():
 p=argparse.ArgumentParser(description="Ivy Clips V4 reference-driven renderer")
 p.add_argument("--storyboard",required=True); p.add_argument("--output",default="dist/ivy-clips-v4.mp4")
 p.add_argument("--target-duration",type=int,choices=[60,75,90],default=60); p.add_argument("--voice",default="en-gb")
 p.add_argument("--speed",type=int,default=155); p.add_argument("--characters",default="data/v4_character_library.json")
 p.add_argument("--templates",default="data/v4_scene_templates.json"); p.add_argument("--styles",default="data/v4_style_profiles.json")
 args=p.parse_args()
 for exe in ("ffmpeg","ffprobe"):
  if not shutil.which(exe): raise SystemExit(f"{exe} is required.")
 data=json.loads(Path(args.storyboard).read_text(encoding="utf-8"))
 char_data=load_json(args.characters,{"characters":[]})
 raw_chars=char_data.get("characters",{})
 if isinstance(raw_chars,list):
  chars={}
  palette_bank=[("#315A88","#F3E5D0","#D7A94A"),("#334C43","#F0D8C4","#E18C54"),("#5A3F73","#F7E8D8","#D6B56D"),("#5C4B3F","#E9C9A7","#7BA7C9")]
  for item in raw_chars:
   outfit=str(item.get("outfit","")).lower()
   body,head,accent=palette_bank[(int(item.get("variant",1))-1)%len(palette_bank)]
   if "white coat" in outfit: body="#E7E9E8"
   elif "high-visibility" in outfit: body="#E1B832"
   elif "hoodie" in outfit: body="#344052"
   elif "charcoal suit" in outfit or "formal suit" in outfit: body="#343B4C"
   elif "navy" in outfit: body="#263E65"
   accessory="round spectacles" if "glasses" in outfit else ("small gold pin" if "tie" in outfit else "")
   chars[item["id"]]={"body_color":body,"head_color":head,"accent":accent,"outline":"#24172D","outline_width":7,"accessory":accessory,"library_name":item.get("name","")}
  chars.setdefault("ivy",{"body_color":"#315A88","head_color":"#FFF4E8","accent":"#F4C95D","outline":"#24172D","outline_width":7})
  chars.setdefault("aloysius",{"body_color":"#D86D32","head_color":"#FFF4E8","accent":"#F4C95D","outline":"#24172D","outline_width":7})
 else:
  chars=raw_chars
 templates=load_json(args.templates,{"templates":{}}).get("templates",{})
 styles=load_json(args.styles,{"profiles":{}}).get("profiles",{})
 profile_name=data.get("style_profile","ivy_reference")
 style=dict(styles.get(profile_name,styles.get("classic_ivy",{})))
 style.update(data.get("style",{}))
 ref=data.get("reference_image") or style.get("reference_image")
 if ref and not Path(ref).is_absolute(): ref=str(ROOT/ref)
 fallback=style.get("palette",["#72B6E8","#D86D32","#E7A84B","#C82F79"])
 palette=palette_from_reference(ref,fallback)
 scenes=data.get("scenes",[])
 if len(scenes)<1: raise SystemExit("Storyboard has no scenes.")
 out=Path(args.output); out.parent.mkdir(parents=True,exist_ok=True)
 with tempfile.TemporaryDirectory() as td:
  tmp=Path(td); wavs=[]; durations=[]; speech=[]
  default=args.target_duration/len(scenes)
  for i,s in enumerate(scenes):
   w=tmp/f"voice_{i:03d}.wav"; text=str(s.get("narration","")).strip()
   if not text: text=str(s.get("caption","")).strip()
   speak(text,w,args.voice,args.speed); sd=wav_duration(w)
   dur=max(float(s.get("duration",default)),sd+.12)
   wavs.append(w); speech.append(sd); durations.append(dur)
  total=sum(durations)
  if total>100: raise SystemExit(f"Storyboard narration expands to {total:.1f}s; shorten script or increase speech speed.")
  audio_parts=[]
  for i,(w,dur) in enumerate(zip(wavs,durations)):
   part=tmp/f"audio_{i:03d}.wav"
   subprocess.run(["ffmpeg","-loglevel","error","-y","-i",str(w),"-af",f"apad=pad_dur={dur}","-t",f"{dur:.3f}",str(part)],check=True)
   audio_parts.append(part)
  concat=tmp/"audio.txt"
  concat.write_text("".join(f"file '{x.as_posix()}'\n" for x in audio_parts))
  audio=tmp/"narration.wav"
  subprocess.run(["ffmpeg","-loglevel","error","-y","-f","concat","-safe","0","-i",str(concat),"-c","copy",str(audio)],check=True)
  frame_counts=[max(1,math.ceil(d*FPS)) for d in durations]; total_frames=sum(frame_counts)
  frames=tmp/"frames"; frames.mkdir(); g=0
  for i,(scene,n,sd) in enumerate(zip(scenes,frame_counts,speech)):
   for j in range(n):
    make_frame(scene,i,len(scenes),j,total_frames,j/FPS,sd,style,chars,templates,palette,frames/f"frame_{g:06d}.jpg"); g+=1
  silent=tmp/"video.mp4"
  subprocess.run(["ffmpeg","-loglevel","error","-y","-framerate",str(FPS),"-i",str(frames/"frame_%06d.jpg"),"-vf","scale=1080:1920:flags=lanczos,format=yuv420p","-c:v","libx264","-preset","veryfast","-crf","21",str(silent)],check=True)
  subprocess.run(["ffmpeg","-loglevel","error","-y","-i",str(silent),"-i",str(audio),"-map","0:v:0","-map","1:a:0","-c:v","copy","-c:a","aac","-b:a","160k","-shortest","-movflags","+faststart",str(out)],check=True)
 print(f"Rendered Ivy Clips V4: {out} | {total:.1f}s | {len(scenes)} scenes | style={profile_name} | reference={'yes' if ref and Path(ref).is_file() else 'profile'}")

if __name__=="__main__": main()
