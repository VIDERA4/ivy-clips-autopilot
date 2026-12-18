import {createIvyScene} from "./scene.js";
const canvas=document.querySelector("#frame");
const engine=createIvyScene(canvas,{width:432,height:768});
window.__IVY_RENDER_FRAME__=(scene,index,progress,frame)=>engine.render(scene,index,progress,frame);
window.__IVY_READY__=true;
