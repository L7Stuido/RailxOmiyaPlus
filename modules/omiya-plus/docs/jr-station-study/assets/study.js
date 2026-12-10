"use strict";
const el = id => document.getElementById(id);
const modes = {view:null,move:"translate",rotate:"rotate"};
const notes = {
  "标识":"安装基准取吊架顶点、柱脚或壁面挂耳。两面文字分别编排。照片用于参照造型，组合牌上的站名与方向可替换。",
  "乘车与停止位置":"布局演示。地贴拟随门位移动，停车目标独立绑定车头停车点；4、6、8 辆沿用同一支架规格。",
  "栏杆与门":"单件以地面为安装基准。游戏定稿时，控制点与末端收口随设施变换，检修门扇继续绕本地铰链开合。",
  "候车设施":"候车座、窗框、玻璃按部件分组。座位锚点、候车室地面及碰撞拟与模型共用安装变换。",
  "电显与广播":"显示窗单独分组。游戏定稿时接入现有 OS 数据，整机移动时，显示位置与广播声源随设备更新。",
  "改札设施":"通道传感区、挡板枢轴与交互位置拟跟随机体。普通通道与宽通道可相邻排布，工作人员窗口独立放置。"
};
let key, mode="view", local=false, root, meshHolder, texture, materials=[], pivot=new THREE.Vector3();
let renderer, orbit, transform, renderQueued=false, stage=el("canvasArea");
const camera=new THREE.OrthographicCamera(-36,36,20,-20,.02,2000);
const scene=new THREE.Scene(), color=new THREE.Color(0xdedfd7);
scene.background=color;
const axes=["x","y","z"];
const state={};
function requestRender(){
  if(!renderer||renderQueued)return;
  renderQueued=true;
  requestAnimationFrame(()=>{renderQueued=false;renderer.render(scene,camera);});
}
function buildStage(){
  try{renderer=new THREE.WebGLRenderer({antialias:true,preserveDrawingBuffer:true});}
  catch{el("fallback").hidden=false;el("help").textContent="静态样张 · 六轴拖动需要浏览器启用 WebGL";for(const id of ["move","rotate","space","snap"])el(id).disabled=true;return;}
  renderer.setPixelRatio(Math.min(2,window.devicePixelRatio));stage.appendChild(renderer.domElement);
  orbit=new THREE.OrbitControls(camera,renderer.domElement);
  orbit.addEventListener("change",requestRender);orbit.minZoom=.18;orbit.maxZoom=8;
  transform=new THREE.TransformControls(camera,renderer.domElement);transform.setSize(.83);
  transform.addEventListener("change",requestRender);
  transform.addEventListener("objectChange",readNumbers);
  transform.addEventListener("dragging-changed",e=>{orbit.enabled=!e.value;});
  scene.add(transform,new THREE.HemisphereLight(0xffffff,0xd5d2c6,1.05));
  const sun=new THREE.DirectionalLight(0xffffff,.48);sun.position.set(30,70,-50);scene.add(sun);
  const grid=new THREE.GridHelper(224,28,0x939a90,0xbcc1b7);grid.name="installationGrid";scene.add(grid);
  new ResizeObserver(()=>{if(!key)return;resize();}).observe(stage);
}
function resize(){
  if(!renderer)return;
  const w=stage.clientWidth,h=stage.clientHeight;
  renderer.setSize(w,h,false);
  const v=camera.top;camera.left=-v*w/h;camera.right=v*w/h;camera.updateProjectionMatrix();requestRender();
}
function frame(front=false){
  if(!root)return;
  const box=new THREE.Box3().setFromObject(meshHolder),center=box.getCenter(new THREE.Vector3()),size=box.getSize(new THREE.Vector3());
  const flat=size.y<1;
  const dir=front?(flat?new THREE.Vector3(0,1,-.001):new THREE.Vector3(0,.001,-1)):new THREE.Vector3(-.58,flat?1.35:.40,-1);
  camera.position.copy(center).addScaledVector(dir.normalize(),145);
  camera.zoom=1;orbit.target.copy(center);
  const ar=stage.clientWidth/stage.clientHeight;
  camera.top=Math.max(4, size.y*.57+size.z*.27,(size.x*.56+size.z*.32)/ar,flat?size.z*.60:0)*1.22;
  camera.bottom=-camera.top;resize();orbit.update();requestRender();
}
function createModel(m){
  texture=new THREE.TextureLoader().load(m.image,loaded=>{if(loaded===texture&&editedAtlas){loaded.image=editedAtlas;loaded.needsUpdate=true;}requestRender();});texture.magFilter=THREE.NearestFilter;texture.minFilter=THREE.LinearMipMapLinearFilter;
  texture.anisotropy=Math.min(8,renderer.capabilities.getMaxAnisotropy());
  const normal=new THREE.MeshLambertMaterial({map:texture,alphaTest:.32});
  const glass=new THREE.MeshLambertMaterial({map:texture,transparent:true,depthWrite:false,side:THREE.DoubleSide});
  materials=[normal,glass];root=new THREE.Group();root.position.copy(pivot);
  meshHolder=new THREE.Group();meshHolder.position.fromArray(m.pivot).negate();root.add(meshHolder);scene.add(root);
  scene.getObjectByName("installationGrid").position.y=-m.pivot[1]-.12;
  for(const c of m.cubes){
    const lo=new THREE.Vector3().fromArray(c.lo),hi=new THREE.Vector3().fromArray(c.hi),center=lo.clone().lerp(hi,.5);
    const dims=hi.clone().sub(lo),g=new THREE.BoxGeometry(dims.x,dims.y,dims.z);
    ["east","west","up","down","south","north"].forEach((side,face)=>{
      const [a,b,A,B]=c.uv[side],w=m.size[0],h=m.size[1];
      const corners=[[a,b],[A,b],[a,B],[A,B]];
      for(let j=0;j<4;j++)g.attributes.uv.setXY(face*4+j,corners[j][0]/w,1-corners[j][1]/h);
    });
    if(c.hidden?.length){
      const index=Array.from(g.index.array);
      const faces=["east","west","up","down","south","north"];
      g.setIndex(index.filter((v,i)=>!c.hidden.includes(faces[Math.floor(i/6)])));
    }
    const mesh=new THREE.Mesh(g,c.mat==="glass"?glass:normal);
    if(c.rotation){
      const hinge=new THREE.Group(),o=new THREE.Vector3().fromArray(c.origin||m.pivot);
      hinge.position.copy(o);hinge.rotation.set(...c.rotation.map(THREE.MathUtils.degToRad),"ZYX");
      mesh.position.copy(center).sub(o);hinge.add(mesh);meshHolder.add(hinge);
    }else{mesh.position.copy(center);meshHolder.add(mesh);}
  }
  const v=state[key];if(v){root.position.fromArray(v.position);root.rotation.fromArray(v.rotation);}
  syncMode();frame();
}
function readNumbers(){
  if(!root)return;
  state[key]={position:root.position.toArray(),rotation:root.rotation.toArray()};
  axes.forEach(a=>{
    if(document.activeElement!==el("pos-"+a))el("pos-"+a).value=Number(((root.position[a]-pivot[a])/16).toFixed(4));
    if(document.activeElement!==el("rot-"+a))el("rot-"+a).value=Number(THREE.MathUtils.radToDeg(root.rotation[a]).toFixed(3));
  });
  requestRender();
}
function syncMode(){
  for(const id of Object.keys(modes))el(id).setAttribute("aria-pressed",String(mode===id));
  if(!transform)return;
  transform.detach();
  if(root&&mode!=="view"){transform.setMode(modes[mode]);transform.setSpace(local?"local":"world");transform.attach(root);}
  const snap=el("snap").checked;
  transform.setTranslationSnap(snap?1:null);transform.setRotationSnap(snap?Math.PI/128:null);
  if(mode==="move")el("help").textContent="拖动单根轴箭头移动 · 吸附为 1/16 格";
  else if(mode==="rotate")el("help").textContent="拖动对应轴的圆环旋转 · 吸附为 1.40625°";
  else el("help").textContent="拖动空白处环视 · 滚轮缩放";
  readNumbers();
}
function dispose(){
  if(!root)return;
  transform.detach();scene.remove(root);root.traverse(o=>{if(o.geometry)o.geometry.dispose();});
  materials.forEach(m=>m.dispose());texture.dispose();root=null;
}
function buildList(){
  const group=el("group").value;el("list").replaceChildren();
  for(const [id,m] of Object.entries(catalog)){
    if(group&&group!==m.kind)continue;
    const b=document.createElement("button");b.textContent=m.title;b.dataset.key=id;b.setAttribute("aria-current",String(id===key));
    b.onclick=()=>choose(id);el("list").append(b);
  }
}
function choose(id){
  const m=catalog[id];if(!m)return;
  dispose();key=id;const ref=refs[m.ref];
  el("kind").textContent=m.kind;el("title").textContent=m.title;el("desc").textContent=m.description;el("formnotes").textContent=notes[m.kind];
  el("sourceModel").href="models/"+id+".bbmodel";el("photo").src="reference/"+m.ref+".jpg";
  el("photo").alt=ref.title;el("photoTitle").textContent=ref.title;el("credit").textContent=ref.artist+" · "+ref.license;
  el("photoSource").href=el("photoLink").href=ref.url;el("fallback").src="assets/views/"+id+".png";
  if(renderer)createModel(m);showArtwork();buildList();history.replaceState(null,"","#"+id);
}
for(const kind of new Set(Object.values(catalog).map(m=>m.kind)))el("group").add(new Option(kind,kind));
el("group").onchange=()=>choose(Object.keys(catalog).find(id=>!el("group").value||catalog[id].kind===el("group").value));
for(const a of axes)for(const type of ["pos","rot"]){
  const label=document.createElement("label"),input=document.createElement("input");
  label.textContent=a.toUpperCase();input.type="number";input.id=type+"-"+a;input.step=type==="pos"?.0625:1.40625;
  input.setAttribute("aria-label",(type==="pos"?"位移":"旋转")+" "+a.toUpperCase());
  input.addEventListener("change",()=>{if(!root||!Number.isFinite(input.valueAsNumber))return;
    if(type==="pos")root.position[a]=pivot[a]+input.valueAsNumber*16;
    else root.rotation[a]=THREE.MathUtils.degToRad(input.valueAsNumber);readNumbers();
  });label.append(input);el(type).append(label);
}
for(const id of Object.keys(modes))el(id).onclick=()=>{mode=id;syncMode();};
el("front").onclick=()=>frame(true);el("angle").onclick=el("frame").onclick=()=>frame(false);
el("space").onclick=()=>{local=!local;el("space").textContent=local?"本地轴":"世界轴";syncMode();};
el("snap").onchange=syncMode;el("reset").onclick=()=>{if(root){root.position.copy(pivot);root.rotation.set(0,0,0);readNumbers();frame();}};
for(const [n,c] of [["箱体","#3c3e41"],["钢管","#7e7d78"],["金属边","#bdbbb9"],["木条","#8f6b48"],["改札绿","#598a2b"]]){
  const s=document.createElement("span"),i=document.createElement("i");i.style.background=c;s.append(i,n);el("swatches").append(s);
}
for(const [id,name] of [["concourse","改札前　看发车与番线"],["wide-gate","检票口　通过宽通道"],["transfer","楼梯口　确认换乘方向"],["boarding","站台上　按车号和门位排队"],["departure","乘车前　核对发车标"]]){
  const b=document.createElement("button");b.textContent=name+"　→";b.onclick=()=>{el("group").value="";choose(id);};el("route").append(b);
}
function startStudy(){buildStage();choose(catalog[location.hash.slice(1)]?location.hash.slice(1):"departure");}
