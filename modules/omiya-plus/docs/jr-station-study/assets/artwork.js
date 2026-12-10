"use strict";

const panelNames = {
  station:"站名板",platform:"番线与方向",exit:"出口",transfer:"换乘",facility:"无障碍设施","gate-sign":"改札口",
  priority:"优先席",shelter:"候车室",booth:"有人窗口",doorvertical:"乘车口",boarding:"门位地贴",queue:"排队箭头",
  "led-head":"固定线路牌","led-screen":"双行 LED","lcd-a":"左屏","lcd-b":"中屏","lcd-c":"右屏",
  ic:"刷卡标志",enter:"通行指示",nosign:"闸门图案"
};
const faceNames = {north:"正面",south:"背面",east:"右侧",west:"左侧",up:"顶面",down:"底面"};
const draftKey = "rop-jr-artwork-v1";
let drafts = {};
try { drafts = JSON.parse(localStorage.getItem(draftKey) || "{}") || {}; } catch {}
let paintGeneration=0, editedAtlas, selectedSlot, customFont;
const imagePromises=new Map();
function decodePicture(url) {
  if (!imagePromises.has(url)) imagePromises.set(url,new Promise((ok,fail)=>{
    const im=new Image();im.onload=()=>ok(im);im.onerror=()=>fail(new Error("图像解码失败"));im.src=url;
  }));
  return imagePromises.get(url);
}
function canvasOf(w,h) {const c=document.createElement("canvas");c.width=w;c.height=h;return c;}
function storeDrafts() {
  try {localStorage.setItem(draftKey,JSON.stringify(drafts));el("artStatus").textContent="已保存在本机浏览器";}
  catch {el("artStatus").textContent="浏览器存储空间不足，请导出模型保存";}
}
function draftFor(model,id) {return (drafts[model]??={})[id]??={text:{}};}
function downloadFile(blob,filename) {
  const url=URL.createObjectURL(blob),link=document.createElement("a");
  link.href=url;link.download=filename;link.click();setTimeout(()=>URL.revokeObjectURL(url),3000);
}
function drawField(ctx,field,value,W,H,tag) {
  const x=Math.round(field.x*W), y=Math.round(field.y*H);
  const w=Math.max(1,Math.round(field.w*W)), h=Math.max(1,Math.round(field.h*H));
  const family=field.dynamic?'Consolas, "MS Gothic", monospace':(customFont||'"JNR_Font"')+', "Yu Gothic", "Microsoft YaHei", sans-serif';
  let fontSize=Math.max(1,Math.round(h*(field.rotate?.65:.94)));
  ctx.save();
  if(field.rotate){ctx.translate(W/2,H/2);ctx.rotate(field.rotate*Math.PI/180);ctx.translate(-W/2,-H/2);}
  ctx.beginPath();ctx.rect(x,y,w,h);ctx.clip();
  ctx.font=fontSize+"px "+family;
  while(fontSize>1 && ctx.measureText(value).width>w){fontSize--;ctx.font=fontSize+"px "+family;}
  const metrics=ctx.measureText(value), left=field.align==="center"?x+w/2:field.align==="right"?x+w:x;
  ctx.textAlign=field.align;ctx.fillStyle=field.color;
  ctx.fillText(value,left,y+h/2+(metrics.actualBoundingBoxAscent-metrics.actualBoundingBoxDescent)/2);
  ctx.restore();
  if(tag==="led-screen"){
    ctx.fillStyle="#17191a";
    for(let i=x+(2-x%3+3)%3;i<x+w;i+=3)ctx.fillRect(i,y,1,h);
    for(let j=y+(2-y%3+3)%3;j<y+h;j+=3)ctx.fillRect(x,j,w,1);
  }
}
async function drawSlot(base,slot,draft) {
  const [u,v,U,V]=slot.original,W=U-u,H=V-v,c=canvasOf(W,H),ctx=c.getContext("2d");
  ctx.drawImage(base,u,v,W,H,0,0,W,H);
  if(!draft)return c;
  if(draft.png){
    const pic=await decodePicture(draft.png),scale=Math.min(W/pic.width,H/pic.height);
    ctx.clearRect(0,0,W,H);ctx.imageSmoothingEnabled=false;
    ctx.drawImage(pic,(W-pic.width*scale)/2,(H-pic.height*scale)/2,pic.width*scale,pic.height*scale);
    return c;
  }
  const bg=await decodePicture(slot.background);
  for(const [index,value] of Object.entries(draft.text||{})){
    const f=slot.fields[index];if(!f||value===f.text)continue;
    const x=f.rotate?0:Math.floor(f.x*W),y=f.rotate?0:Math.floor(f.y*H);
    const w=f.rotate?W:Math.min(W-x,Math.ceil((f.x+f.w)*W)-x),h=f.rotate?H:Math.min(H-y,Math.ceil((f.y+f.h)*H)-y);
    ctx.clearRect(x,y,w,h);ctx.drawImage(bg,x,y,w,h,x,y,w,h);
    drawField(ctx,f,value,W,H,slot.tag);
  }
  return c;
}
async function renderArtwork() {
  const gen=++paintGeneration,model=key,m=catalog[model],active=selectedSlot;
  editedAtlas=null;
  if(!active)return;
  const base=await decodePicture(m.image),atlas=canvasOf(...m.size),ctx=atlas.getContext("2d");
  ctx.drawImage(base,0,0);
  for(const [id,slot] of Object.entries(m.art)){
    const draft=drafts[model]?.[id];
    if(!draft&&id!==active)continue;
    const c=await drawSlot(base,slot,draft);
    if(gen!==paintGeneration)return;
    const [x,y,X,Y]=slot.uv;
    ctx.clearRect(x-1,y-1,X-x+2,Y-y+2);ctx.drawImage(c,x,y);
    // Keep the border texels of each independent UV island at mip boundaries.
    ctx.drawImage(c,0,0,1,c.height,x-1,y,1,c.height);
    ctx.drawImage(c,c.width-1,0,1,c.height,X,y,1,c.height);
    ctx.drawImage(c,0,0,c.width,1,x,y-1,c.width,1);
    ctx.drawImage(c,0,c.height-1,c.width,1,x,Y,c.width,1);
    if(id===active){const out=el("artPreview");out.width=c.width;out.height=c.height;out.getContext("2d").drawImage(c,0,0);}
  }
  if(gen!==paintGeneration)return;
  editedAtlas=atlas;
  if(renderer&&texture){texture.image=atlas;texture.needsUpdate=true;requestRender();}
}
function displaySlot() {
  selectedSlot=el("artSlot").value;const slot=catalog[key].art[selectedSlot],fields=el("artFields");
  const draft=drafts[key]?.[selectedSlot];fields.replaceChildren();
  slot.fields.forEach((f,i)=>{
    const label=document.createElement("label"),input=document.createElement("input");
    label.textContent=f.text;input.value=draft?.text?.[i]??f.text;input.maxLength=96;input.disabled=Boolean(draft?.png);
    input.addEventListener("input",()=>{const item=draftFor(key,selectedSlot);
      if(input.value===f.text)delete item.text[i];else item.text[i]=input.value;
      storeDrafts();renderArtwork();});
    label.append(input);fields.append(label);
  });
  el("artStatus").textContent=draft?.png?"当前牌面使用自定义 PNG":"";
  renderArtwork();
}
function showArtwork() {
  ++paintGeneration;editedAtlas=null;selectedSlot=null;
  const art=catalog[key].art||{},panel=el("artEditor");
  panel.hidden=!Object.keys(art).length;if(panel.hidden)return;
  const menu=el("artSlot");menu.replaceChildren();
  for(const [id,s] of Object.entries(art))menu.add(new Option((panelNames[s.tag]||(s.tag.startsWith("stop")?"停车目标":s.tag))+" · "+faceNames[s.side],id));
  displaySlot();
}
el("artSlot").onchange=displaySlot;
el("restoreFace").onclick=()=>{if(drafts[key])delete drafts[key][selectedSlot];storeDrafts();displaySlot();};
el("importArtwork").onchange=async event=>{
  const input=event.target,file=input.files[0],model=key,id=selectedSlot;input.value="";if(!file)return;
  try{
    if(file.size>4*1024*1024)throw new Error("请选择 4 MiB 以内的 PNG");
    const header=new Uint8Array(await file.slice(0,8).arrayBuffer());
    if(header.join()!=="137,80,78,71,13,10,26,10")throw new Error("请选择 PNG 文件");
    const bitmap=await createImageBitmap(file),canvas=canvasOf(1,1),slot=catalog[model].art[id];
    const scale=Math.min(1,(slot.uv[2]-slot.uv[0])/bitmap.width,(slot.uv[3]-slot.uv[1])/bitmap.height);
    canvas.width=Math.max(1,Math.round(bitmap.width*scale));canvas.height=Math.max(1,Math.round(bitmap.height*scale));
    canvas.getContext("2d").drawImage(bitmap,0,0,canvas.width,canvas.height);bitmap.close();
    draftFor(model,id).png=canvas.toDataURL();storeDrafts();if(key===model&&selectedSlot===id)displaySlot();
  }catch(e){el("artStatus").textContent=e.message;}
};
el("artFont").onchange=async e=>{
  const file=e.target.files[0];if(!file)return;
  try {const font=await new FontFace("StationReviewJNR",await file.arrayBuffer()).load();document.fonts.add(font);customFont='"StationReviewJNR"';await renderArtwork();el("artStatus").textContent="已加载 "+file.name;}
  catch{el("artStatus").textContent="字体读取失败";}
};
el("exportArtwork").onclick=async()=>{
  const model=key,id=selectedSlot;await renderArtwork();if(!editedAtlas||model!==key||id!==selectedSlot)return;
  const canvas=el("artPreview"),scale=Math.min(1,128/Math.max(canvas.width,canvas.height)),out=canvasOf(Math.max(1,Math.round(canvas.width*scale)),Math.max(1,Math.round(canvas.height*scale)));
  out.getContext("2d").drawImage(canvas,0,0,out.width,out.height);
  const blob=await new Promise(ok=>out.toBlob(ok));
  if(blob.size>24576){el("artStatus").textContent="PNG 超出游戏图块上限 24 KiB";return;}
  downloadFile(blob,model+"-"+id+".png");
};
el("exportBB").onclick=async()=>{
  const model=key;await renderArtwork();if(!editedAtlas||model!==key)return;
  const b=structuredClone(editableModels[model]);
  b.textures[0].source=editedAtlas.toDataURL();b.textures[0].path="";b.textures[0].internal=true;
  downloadFile(new Blob([JSON.stringify(b)],{type:"application/json"}),model+"-custom.bbmodel");
};
