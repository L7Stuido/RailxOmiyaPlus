package com.omiyaplus.railx.platform.door;

import com.google.gson.*;
import net.minecraft.world.phys.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** Blockbench Generic Model: cubes/meshes, hierarchy, numeric animation and embedded PNGs. */
public final class DoorModel {
    public record Key(double time,Vector3f value,boolean step) {}
    public record Bone(String id,int parent,Vector3f pivot,Vector3f rotation,List<Key> position,List<Key> angles) {}
    public record Face(int texture,float u0,float v0,float u1,float v1,int rotation,int side) {}
    public record Cube(int bone,Vector3f from,Vector3f to,Matrix4f local,List<Face> faces,boolean glow,boolean collision) {}
    public record Texture(byte[] png,int width,int height,float uvWidth,float uvHeight,String id,boolean glow) {}
    public record Solid(int bone,AABB box,Matrix4f local) {}
    public final List<Bone> bones;
    /** Highest animated ancestor owns a mechanically linked branch; siblings move independently. */
    private final int[] motionRoots;
    public final List<Integer> movingParts;
    public final List<Cube> cubes;
    public final List<DoorMesh> meshes;
    public final List<Texture> textures;
    public final List<Solid> solids;
    public final List<Solid> motionSolids;
    public final int collisionCost;
    public final double seconds;
    public final Vec3 anchor;
    public final AABB closedBounds;
    public final AABB sweep;
    public final double width;
    public final double travelPerPhase;
    public List<Vec3> stationEmitters=List.of();
    public Map<String,String> groupNames=Map.of();
    private byte[] proxy;
    private static final String[] SIDES={"north","east","south","west","up","down"};
    private DoorModel(List<Bone> bones,List<Cube> cubes,List<Texture> textures,double seconds,Vec3 anchor) {
        this(bones,cubes,textures,seconds,anchor,List.of());
    }
    private DoorModel(List<Bone> bones,List<Cube> cubes,List<Texture> textures,double seconds,Vec3 anchor,List<DoorMesh> meshes) {
        this.bones=List.copyOf(bones);this.cubes=List.copyOf(cubes);this.textures=List.copyOf(textures);this.seconds=seconds;this.anchor=anchor;
        motionRoots=new int[bones.size()];List<Integer> roots=new ArrayList<>();
        for(int i=0;i<bones.size();i++){
            var b=bones.get(i);int inherited=b.parent<0?-1:motionRoots[b.parent];
            motionRoots[i]=inherited>=0?inherited:varies(b.position)||varies(b.angles)?i:-1;
            if(motionRoots[i]==i)roots.add(i);
        }
        movingParts=List.copyOf(roots);
        this.meshes=List.copyOf(meshes);
        // Preserve openings between cubes in the same bone. A bounding box around a frame
        // would make an invisible solid wall across its doorway.
        List<Solid> groups=new ArrayList<>();
        for(var c:cubes)if(c.collision) {
            AABB b=new AABB(c.from.x,c.from.y,c.from.z,c.to.x,c.to.y,c.to.z);
            if(groups.stream().anyMatch(s->s.bone==c.bone&&s.local.equals(c.local)&&contains(s.box,b)))continue;
            groups.removeIf(s->s.bone==c.bone&&s.local.equals(c.local)&&contains(b,s.box));groups.add(new Solid(c.bone,b,new Matrix4f(c.local)));
        }
        solids=List.copyOf(groups);
        int keyCount=bones.stream().mapToInt(b->b.position.size()+b.angles.size()).sum();
        if(keyCount>1024)throw new IllegalArgumentException("动画总关键帧超过 1024");
        double travel=0;
        for(var c:cubes){
            AABB cb=box(c.from,c.to,c.local);
            double radius=Math.sqrt(Math.pow(Math.max(Math.abs(cb.minX),Math.abs(cb.maxX)),2)+Math.pow(Math.max(Math.abs(cb.minY),Math.abs(cb.maxY)),2)+Math.pow(Math.max(Math.abs(cb.minZ),Math.abs(cb.maxZ)),2));
            double speed=0;
            for(int i=c.bone;i>=0;i=bones.get(i).parent){
                var bone=bones.get(i);double pivot=bone.pivot.length();
                speed+=slope(bone.position,false)+(radius+pivot)*slope(bone.angles,true)*Math.PI/180;
                radius+=2*pivot+bone.position.stream().mapToDouble(k->k.value.length()).max().orElse(0);
            }
            travel=Math.max(travel,speed*seconds);
        }
        if(travel/seconds>64)throw new IllegalArgumentException("动画速度/旋转范围过大，请减慢动作或简化骨骼");
        travelPerPhase=travel;
        AABB all=null, closed=null;Matrix4f[][] samples=new Matrix4f[65][];
        for(int step=0;step<=64;step++){
            var pose=pose(step/64d);samples[step]=pose;
            for(var c:cubes){
                AABB b=box(c.from,c.to,new Matrix4f(pose[c.bone]).mul(c.local));
                if(b.minX < -16 || b.maxX > 16 || b.minY < -.5 || b.maxY > 8 || b.minZ < -8 || b.maxZ > 8)
                    throw new IllegalArgumentException("模型/动画超出 32×8×16 m 范围");
                all=all==null?b:all.minmax(b);
            }
            if (step == 0) closed = all;
        }
        if(all==null||solids.isEmpty())throw new IllegalArgumentException("模型缺少参与碰撞的实体部件");
        // A Lipschitz bound covers extrema between samples, including rotating panels.
        closedBounds = closed;
        sweep=all.inflate(.03+travel/128);width=all.getXsize();
        List<Solid> envelopes=new ArrayList<>();
        for(var solid:solids){
            AABB envelope=null;boolean moving=DoorCollision.moves(this,solid.bone);
            for(int i=0;i<=(moving?64:0);i++){
                var b=solid.box;var matrix=new Matrix4f(samples[i][solid.bone]).mul(solid.local);
                var at=box(new Vector3f((float)b.minX,(float)b.minY,(float)b.minZ),new Vector3f((float)b.maxX,(float)b.maxY,(float)b.maxZ),matrix);
                envelope=envelope==null?at:envelope.minmax(at);
            }
            envelopes.add(new Solid(0,moving?envelope.inflate(travel/128):envelope,new Matrix4f()));
        }
        motionSolids=List.copyOf(envelopes);
        collisionCost=(int)envelopes.stream().mapToDouble(s->Math.ceil((s.box.getXsize()+s.box.getZsize())*32)+1).sum();
        if(collisionCost>8192)throw new IllegalArgumentException("碰撞模型过复杂，请合并实体部件或给装饰部件设置 collision=false");
    }
    private static double slope(List<Key> keys,boolean rotation){
        double speed=0;
        for(int i=1;i<keys.size();i++){
            var a=keys.get(i-1);var b=keys.get(i);var delta=new Vector3f(b.value).sub(a.value);
            double distance=rotation?Math.abs(delta.x)+Math.abs(delta.y)+Math.abs(delta.z):delta.length();
            if(a.step&&distance>1e-7)throw new IllegalArgumentException("门体动画不能瞬移，请使用 linear 关键帧");
            speed=Math.max(speed,distance/(b.time-a.time));
        }return speed;
    }
    public double ticks(){return seconds*20;}
    private static boolean contains(AABB a,AABB b){return a.minX<=b.minX&&a.minY<=b.minY&&a.minZ<=b.minZ&&a.maxX>=b.maxX&&a.maxY>=b.maxY&&a.maxZ>=b.maxZ;}
    public Matrix4f[] pose(double phase) {
        return pose(i->phase);
    }
    public int motionRoot(int bone){return motionRoots[bone];}
    private static boolean varies(List<Key> keys){return keys.size()>1&&keys.stream().anyMatch(k->k.value.distanceSquared(keys.getFirst().value)>1e-12);}
    public Matrix4f[] pose(List<Double> phases){
        if(phases.size()!=bones.size())throw new IllegalArgumentException("Mismatched door pose");
        return pose(phases::get);
    }
    private Matrix4f[] pose(java.util.function.IntToDoubleFunction phases) {
        Matrix4f[] result=new Matrix4f[bones.size()];
        for(int i=0;i<result.length;i++){
            double phase=phases.applyAsDouble(i);
            var b=bones.get(i);Vector3f p=sample(b.position,phase*seconds),r=sample(b.angles,phase*seconds).add(b.rotation);
            var m=b.parent<0?new Matrix4f().translate((float)-anchor.x,(float)-anchor.y,(float)-anchor.z):new Matrix4f(result[b.parent]);
            result[i]=m.translate(p).translate(b.pivot).rotateZYX(rad(r.z),rad(r.y),rad(r.x)).translate(-b.pivot.x,-b.pivot.y,-b.pivot.z);
        }return result;
    }
    private static float rad(float v){return v*(float)(Math.PI/180);}
    static Vector3f sample(List<Key> keys,double time) {
        if(keys.isEmpty())return new Vector3f();
        Key a=keys.getFirst();if(time<=a.time)return new Vector3f(a.value);
        for(int i=1;i<keys.size();i++){Key b=keys.get(i);if(time<=b.time)return a.step?new Vector3f(a.value):
            new Vector3f(a.value).lerp(b.value,(float)((time-a.time)/(b.time-a.time)));a=b;}
        return new Vector3f(a.value);
    }
    public static DoorModel parse(byte[] bytes) { return parse(bytes,false); }
    public static DoorModel parseStation(byte[] bytes) { return parse(bytes,true); }
    private static DoorModel parse(byte[] bytes, boolean station) {
        if(bytes.length>3*1024*1024)throw new IllegalArgumentException("bbmodel 上限 3 MiB");
        JsonObject root=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
        var textures=new ArrayList<Texture>();int pixels=0;
        for(var raw:array(root,"textures")){
            if(textures.size()>=8)throw new IllegalArgumentException("最多 8 张贴图");
            var t=raw.getAsJsonObject();String source=string(t,"source","");
            if(!source.startsWith("data:image/png;base64,"))throw new IllegalArgumentException("仅支持内嵌 PNG，请在 Blockbench 中嵌入材质");
            byte[] png=Base64.getDecoder().decode(source.substring(22));
            if(png.length>2*1024*1024)throw new IllegalArgumentException("PNG 太大");
            try(var input=ImageIO.createImageInputStream(new ByteArrayInputStream(png))){
                var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IllegalArgumentException("无效 PNG");
                var reader=readers.next();try{
                    reader.setInput(input);int w=reader.getWidth(0),h=reader.getHeight(0);
                    if(w<1||h<1||w>2048||h>2048||(pixels+=w*h)>4*1024*1024)throw new IllegalArgumentException("贴图像素数超限");
                    var resolution=root.has("resolution")?root.getAsJsonObject("resolution"):new JsonObject();
                    float uw=(float)number(t,"uv_width",number(resolution,"width",w)),uh=(float)number(t,"uv_height",number(resolution,"height",h));
                    DoorConfig.range(uw,1,65536);DoorConfig.range(uh,1,65536);
                    reader.read(0);textures.add(new Texture(png,w,h,uw,uh,string(t,"uuid",""),!station&&glow(t)));
                }finally{reader.dispose();}
            }catch(IOException e){throw new IllegalArgumentException("PNG 解码失败",e);}
        }
        if(textures.isEmpty())throw new IllegalArgumentException("模型缺少内嵌贴图");
        JsonObject animation=null;
        for(var a:array(root,"animations"))if(string(a.getAsJsonObject(),"name","").equals("open"))animation=a.getAsJsonObject();
        if(station){animation=new JsonObject();animation.addProperty("length",1);}
        if(animation==null)throw new IllegalArgumentException("请提供名为 open 的开门动画（关闭沿此路径倒播）");
        double seconds=number(animation,"length",0);DoorConfig.range(seconds,.1,10);
        JsonObject animators=animation.has("animators")?animation.getAsJsonObject("animators"):new JsonObject();
        List<Bone> bones=new ArrayList<>();bones.add(new Bone("root",-1,new Vector3f(),new Vector3f(),List.of(),List.of()));
        Map<String,Integer> owners=new HashMap<>();
        Set<String> ids=new HashSet<>();ids.add("root");
        Map<String,JsonObject> definitions=new HashMap<>();
        for(var raw:array(root,"groups")){var definition=raw.getAsJsonObject();String id=string(definition,"uuid","");
            if(id.isEmpty()||definitions.put(id,definition)!=null)throw new IllegalArgumentException("重复/无效骨骼定义");}
        for(var node:array(root,"outliner"))tree(node,0,bones,owners,ids,animators,seconds,0,definitions);
        for(String key:animators.keySet())if(!ids.contains(key))throw new IllegalArgumentException("动画含未知骨骼或效果通道");
        Map<Integer,String> namesByBone=new HashMap<>();
        if(station)for(int i=0;i<bones.size();i++){
            var definition=definitions.get(bones.get(i).id());
            if(definition!=null)namesByBone.put(i,string(definition,"name",""));
        }
        List<Cube> cubes=new ArrayList<>();List<DoorMesh> meshes=new ArrayList<>();long[] budget={0,0};int triangles=0;
        if(array(root,"elements").size()>256)throw new IllegalArgumentException("最多 256 个 cube/mesh 元素");
        for(var raw:array(root,"elements")){
            JsonObject c=raw.getAsJsonObject();
            if(c.has("export")&&!c.get("export").getAsBoolean())continue;
            String type=string(c,"type","cube"),name=string(c,"name","").toLowerCase(Locale.ROOT);
            int owner=owners.getOrDefault(string(c,"uuid",""),0);
            boolean glow=glow(c);
            if(station){
                glow|=stationLampName(name);
                for(int i=owner;i>0&&!glow;i=bones.get(i).parent())glow=stationLampName(namesByBone.getOrDefault(i,""));
            }
            boolean collision=!(c.has("collision")&&!c.get("collision").getAsBoolean())&&!name.contains("nocollision")&&(station||!glow);
            if(type.equals("mesh")){
                var mesh=DoorMesh.parse(c,owner,textures,glow,collision);meshes.add(mesh);
                if((triangles+=mesh.triangles().size())>16384)throw new IllegalArgumentException("模型三角面总数超过 16384");
                // Non-rendered proxy boxes carry the same local transform and animated bone.
                for(var b:collision?DoorMeshCollision.boxes(mesh,budget):List.of(mesh.bounds())){
                    cubes.add(new Cube(owner,new Vector3f((float)b.minX,(float)b.minY,(float)b.minZ),
                        new Vector3f((float)b.maxX,(float)b.maxY,(float)b.maxZ),mesh.local(),List.of(),glow,collision));
                }
                if(cubes.size()>2048)throw new IllegalArgumentException("模型碰撞片段总数超过 2048");
                continue;
            }
            if(!type.equals("cube"))throw new IllegalArgumentException("不支持元素类型: "+type);
            if(c.has("rescale")&&c.get("rescale").getAsBoolean())throw new IllegalArgumentException("不支持 rescale");
            Vector3f from=vec(c.getAsJsonArray("from"),1f/16),to=vec(c.getAsJsonArray("to"),1f/16);
            if(from.x>=to.x||from.y>=to.y||from.z>=to.z)throw new IllegalArgumentException("cube 尺寸必须大于零");
            var origin=c.has("origin")?vec(c.getAsJsonArray("origin"),1f/16):new Vector3f();
            var rotation=c.has("rotation")?vec(c.getAsJsonArray("rotation"),1):new Vector3f();
            Matrix4f local=new Matrix4f().translate(origin).rotateZYX(rad(rotation.z),rad(rotation.y),rad(rotation.x)).translate(-origin.x,-origin.y,-origin.z);
            var faces=new ArrayList<Face>();JsonObject fs=c.getAsJsonObject("faces");
            for(int side=0;side<6;side++){
                if(!fs.has(SIDES[side]))continue;JsonObject f=fs.getAsJsonObject(SIDES[side]);
                int tex=texture(f,textures);if(tex<0)continue;
                var uv=f.getAsJsonArray("uv");if(uv.size()!=4)throw new IllegalArgumentException("UV 无效");
                float w=textures.get(tex).uvWidth,h=textures.get(tex).uvHeight;
                int rot=(int)number(f,"rotation",0);if(rot%90!=0)throw new IllegalArgumentException("UV 旋转需为 90° 倍数");
                faces.add(new Face(tex,finite(uv.get(0))/w,finite(uv.get(1))/h,finite(uv.get(2))/w,finite(uv.get(3))/h,Math.floorMod(rot/90,4),side));
            }
            cubes.add(new Cube(owner,from,to,local,List.copyOf(faces),glow,collision));
            if(cubes.size()>2048)throw new IllegalArgumentException("模型碰撞片段总数超过 2048");
        }
        Vec3 anchor=root.has("omiya_anchor")?new Vec3(vec(root.getAsJsonArray("omiya_anchor"),1f/16)):Vec3.ZERO;
        var model=new DoorModel(bones,cubes,textures,seconds,anchor,meshes);
        var names=new HashMap<String,String>();definitions.forEach((id,d)->names.put(id,string(d,"name","")));
        model.groupNames=Map.copyOf(names);
        if(station){
            var pose=model.pose(0);List<Vec3> emitters=new ArrayList<>();
            for(var cube:cubes)if(cube.glow()&&!cube.faces().isEmpty()){
                var middle=new Vector3f(cube.from()).lerp(cube.to(),.5f);
                emitters.add(new Vec3(new Matrix4f(pose[cube.bone()]).mul(cube.local()).transformPosition(middle)));
            }
            for(var mesh:meshes)if(mesh.glow()){
                var middle=mesh.bounds().getCenter().toVector3f();emitters.add(new Vec3(new Matrix4f(pose[mesh.bone()]).mul(mesh.local()).transformPosition(middle)));
            }
            model.stationEmitters=List.copyOf(emitters);
        }
        return model;
    }
    private static void tree(JsonElement raw,int parent,List<Bone> bones,Map<String,Integer> owners,Set<String> ids,JsonObject animators,double duration,int depth,Map<String,JsonObject> definitions) {
        if(depth>16)throw new IllegalArgumentException("骨骼层级过深");
        if(raw.isJsonPrimitive()&&!definitions.containsKey(raw.getAsString())){
            String id=raw.getAsString();if(owners.put(id,parent)!=null)throw new IllegalArgumentException("重复 cube 引用");return;
        }
        var n=raw.isJsonPrimitive()?definitions.get(raw.getAsString()):raw.getAsJsonObject();String id=string(n,"uuid","");
        if(definitions.containsKey(id)){
            var merged=definitions.get(id).deepCopy();for(var entry:n.entrySet())merged.add(entry.getKey(),entry.getValue());n=merged;
        }
        definitions.putIfAbsent(id,n);
        if(!ids.add(id)||bones.size()>=64)throw new IllegalArgumentException("骨骼重复或超过 64");
        List<Key> position=new ArrayList<>(),angles=new ArrayList<>();
        if(animators.has(id)){
            var a=animators.getAsJsonObject(id);
            if(a.has("rotation_global")&&a.get("rotation_global").getAsBoolean())throw new IllegalArgumentException("不支持全局旋转动画");
            var frames=array(a,"keyframes");if(frames.size()>512)throw new IllegalArgumentException("关键帧过多");
            for(var k:frames){
                var f=k.getAsJsonObject();String channel=string(f,"channel","");
                if(!channel.equals("position")&&!channel.equals("rotation"))throw new IllegalArgumentException("不支持动画通道: "+channel);
                double time=number(f,"time",0);DoorConfig.range(time,0,duration);
                String interpolation=string(f,"interpolation","linear");
                if(!interpolation.equals("linear")&&!interpolation.equals("step"))throw new IllegalArgumentException("仅支持 linear/step 关键帧");
                var points=array(f,"data_points");if(points.size()!=1)throw new IllegalArgumentException("不支持双值/表达式关键帧");
                var point=points.get(0).getAsJsonObject();
                Vector3f value=new Vector3f((float)number(point,"x",0),(float)number(point,"y",0),(float)number(point,"z",0));
                if(channel.equals("position"))value.mul(1f/16);
                else if(Math.max(Math.abs(value.x),Math.max(Math.abs(value.y),Math.abs(value.z)))>360)throw new IllegalArgumentException("旋转关键帧限 ±360°");
                (channel.equals("position")?position:angles).add(new Key(time,value,interpolation.equals("step")));
            }
        }
        for(var keys:List.of(position,angles)){
            keys.sort(Comparator.comparingDouble(Key::time));
            for(int i=1;i<keys.size();i++)if(keys.get(i).time<=keys.get(i-1).time)throw new IllegalArgumentException("同通道关键帧时间重复");
        }
        int owner=bones.size();
        bones.add(new Bone(id,parent,n.has("origin")?vec(n.getAsJsonArray("origin"),1f/16):new Vector3f(),
            n.has("rotation")?vec(n.getAsJsonArray("rotation"),1):new Vector3f(),List.copyOf(position),List.copyOf(angles)));
        for(var child:array(n,"children"))tree(child,owner,bones,owners,ids,animators,duration,depth+1,definitions);
    }
    public static boolean stationLampName(String input){
        String name=input.toLowerCase(Locale.ROOT);
        if(name.contains("灯")||name.contains("燈")||name.contains("照明")||name.contains("ライト"))return true;
        for(String token:name.split("[^a-z]+"))if(Set.of("lamp","light","lights","lighting","emissive","fluorescent").contains(token))return true;
        return false;
    }
    private static boolean glow(JsonObject object){
        String name=string(object,"name","").toLowerCase(Locale.ROOT);
        return (object.has("emissive")&&object.get("emissive").getAsBoolean())||name.contains("emissive")||name.contains("fluorescent")||name.contains("warning_light")||name.contains("荧光");
    }
    /** Compact validated collision skeleton, without image data or arbitrary model JSON. */
    public synchronized byte[] collisionProxy(){
        if(proxy!=null)return proxy;
        try{
            var bytes=new ByteArrayOutputStream();var out=new DataOutputStream(bytes);
            out.writeDouble(seconds);out.writeDouble(anchor.x);out.writeDouble(anchor.y);out.writeDouble(anchor.z);
            out.writeInt(bones.size());
            for(var b:bones){out.writeInt(b.parent);vector(out,b.pivot);vector(out,b.rotation);
                for(var keys:List.of(b.position,b.angles)){out.writeInt(keys.size());for(var k:keys){out.writeDouble(k.time);vector(out,k.value);out.writeBoolean(k.step);}}}
            out.writeInt(cubes.size());for(var c:cubes){out.writeInt(c.bone);vector(out,c.from);vector(out,c.to);for(float v:c.local.get(new float[16]))out.writeFloat(v);out.writeBoolean(c.collision);}
            proxy=bytes.toByteArray();return proxy;
        }catch(IOException impossible){throw new IllegalStateException(impossible);}
    }
    public static DoorModel fromProxy(byte[] bytes){
        if(bytes.length>300*1024)throw new IllegalArgumentException("Collision skeleton too large");
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            double duration=in.readDouble();DoorConfig.range(duration,.1,10);
            var anchor=new Vec3(in.readDouble(),in.readDouble(),in.readDouble());
            for(double value:new double[]{anchor.x,anchor.y,anchor.z})DoorConfig.range(value,-4096,4096);
            int n=in.readInt();if(n<1||n>64)throw new IOException("Invalid bones");
            List<Bone> bones=new ArrayList<>();int keysTotal=0;
            for(int i=0;i<n;i++){
                int parent=in.readInt();if(parent< -1||parent>=i)throw new IOException("Invalid parent");
                Vector3f pivot=vector(in),rotation=vector(in);List<List<Key>> channels=new ArrayList<>();
                for(int ch=0;ch<2;ch++){
                    int size=in.readInt();if(size<0||(keysTotal+=size)>1024)throw new IOException("Too many keys");
                    List<Key> keys=new ArrayList<>();double last=-1;
                    for(int j=0;j<size;j++){double time=in.readDouble();DoorConfig.range(time,0,duration);if(time<=last)throw new IOException("Invalid key time");last=time;keys.add(new Key(time,vector(in),in.readBoolean()));}channels.add(List.copyOf(keys));
                }
                bones.add(new Bone("proxy-"+i,parent,pivot,rotation,channels.get(0),channels.get(1)));
            }
            int count=in.readInt();if(count<1||count>2048)throw new IOException("Invalid collision pieces");
            List<Cube> cubes=new ArrayList<>();for(int i=0;i<count;i++){
                int owner=in.readInt();if(owner<0||owner>=n)throw new IOException("Invalid bone");
                Vector3f from=vector(in),to=vector(in);if(from.x>=to.x||from.y>=to.y||from.z>=to.z)throw new IOException("Invalid cube");
                float[] matrix=new float[16];for(int j=0;j<16;j++){matrix[j]=in.readFloat();DoorConfig.range(matrix[j],-4096,4096);}
                cubes.add(new Cube(owner,from,to,new Matrix4f().set(matrix),List.of(),false,in.readBoolean()));
            }
            if(in.available()!=0)throw new IOException("Trailing collision data");
            return new DoorModel(bones,cubes,List.of(),duration,anchor);
        }catch(IOException e){throw new IllegalArgumentException("Invalid collision skeleton",e);}
    }
    private static void vector(DataOutputStream out,Vector3f v)throws IOException{out.writeFloat(v.x);out.writeFloat(v.y);out.writeFloat(v.z);}
    private static Vector3f vector(DataInputStream in)throws IOException{
        float x=in.readFloat(),y=in.readFloat(),z=in.readFloat();for(float v:new float[]{x,y,z})DoorConfig.range(v,-4096,4096);return new Vector3f(x,y,z);
    }
    static JsonArray array(JsonObject object,String name){return object.has(name)?object.getAsJsonArray(name):new JsonArray();}
    static String string(JsonObject object,String name,String fallback){return object.has(name)?object.get(name).getAsString():fallback;}
    static double number(JsonObject o,String name,double fallback){
        double v=o.has(name)?o.get(name).getAsDouble():fallback;
        if(!Double.isFinite(v)||Math.abs(v)>100000)throw new IllegalArgumentException("非有限数值/表达式");return v;
    }
    static int texture(JsonObject face,List<Texture> textures){
        if(!face.has("texture")||face.get("texture").isJsonNull())return -1;
        String id=face.get("texture").getAsString();
        for(int i=0;i<textures.size();i++)if(!textures.get(i).id.isEmpty()&&textures.get(i).id.equals(id))return i;
        try{int index=Integer.parseInt(id);if(index==-1)return -1;if(index>=0&&index<textures.size())return index;}catch(NumberFormatException ignored){}
        throw new IllegalArgumentException("贴图引用无效: "+id);
    }
    static float finite(JsonElement e){float v=e.getAsFloat();if(!Float.isFinite(v)||Math.abs(v)>65536)throw new IllegalArgumentException("UV 数值非法");return v;}
    static Vector3f vec(JsonArray a,float scale){
        if(a==null||a.size()!=3)throw new IllegalArgumentException("无效向量");
        return new Vector3f(finite(a.get(0)),finite(a.get(1)),finite(a.get(2))).mul(scale);
    }
    public static AABB box(Vector3f from,Vector3f to,Matrix4f matrix){
        Vector3f min=new Vector3f(Float.POSITIVE_INFINITY),max=new Vector3f(Float.NEGATIVE_INFINITY);
        for(int i=0;i<8;i++){
            var v=matrix.transformPosition(new Vector3f((i&1)==0?from.x:to.x,(i&2)==0?from.y:to.y,(i&4)==0?from.z:to.z));
            min.min(v);max.max(v);
        }
        return new AABB(min.x,min.y,min.z,max.x,max.y,max.z);
    }
}

