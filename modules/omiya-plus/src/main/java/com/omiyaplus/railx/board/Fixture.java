package com.omiyaplus.railx.board;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.nbt.CompoundTag;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.nio.charset.StandardCharsets;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class Fixture {
    public static final List<String> NEW = List.of("station","station-post","platform-number","exit","transfer","gate-sign","facilities","door-overhead","boarding","queue","stop4","stop6","stop8","stair-rail","service-gate","bench","priority","perch","shelter","speaker","gate","wide-gate","booth");
    public record Field(String text,double x,double y,double w,double h,String color,String align,int rotate){}
    public record Face(float[] xyz,float[] uv,String slot,boolean glass,String group){}
    public record Box(float[] lo,float[] hi,String group){}
    public record Mesh(Map<String,List<Field>> slots,List<Face> faces,List<Box> boxes,List<Box> collision){}
    private static final Map<String,Mesh> models=new ConcurrentHashMap<>();
    public static Mesh mesh(String key){
        return models.computeIfAbsent(key,id->{
            try(var input=Fixture.class.getResourceAsStream("/assets/railxomiyaplus/fixtures/"+id+".json")){
                return BoardDesign.JSON.fromJson(new InputStreamReader(Objects.requireNonNull(input),StandardCharsets.UTF_8),Mesh.class);
            }catch(IOException e){throw new UncheckedIOException(e);}
        });
    }
    public enum Lettering { AUTO, ZH, JA }
    public record Art(Map<Integer,String> fields,String image,Map<Integer,Lettering> fonts,Set<Integer> light,String lineColor,Map<Integer,String> typefaces){
        public Art(Map<Integer,String> fields,String image,Map<Integer,Lettering> fonts,Set<Integer> light,String lineColor){this(fields,image,fonts,light,lineColor,Map.of());}
        public Art(Map<Integer,String> fields,String image){this(fields,image,Map.of(),Set.of(),"");}
        public Art{
            fields=Map.copyOf(fields);typefaces=typefaces==null?Map.of():Map.copyOf(typefaces);typefaces.values().forEach(BoardDesign::fontName);
            light=light==null?Set.of():Set.copyOf(light);
            lineColor=lineColor==null?"":lineColor;
            if(!lineColor.isEmpty()&&!lineColor.matches("[0-9A-Fa-f]{6}"))throw new IllegalArgumentException("无效线路色");
            fonts=fonts==null?Map.of():Map.copyOf(fonts);
            fields.values().forEach(v->BoardDesign.clean(v,96));
            if(!image.isEmpty()&&!image.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("无效图案");
        }
    }
    public record Placement(int x,int y,int z,int pitch,int yaw,int roll,Map<String,Art> panels){
        public static final Placement ZERO=new Placement(0,0,0,0,0,0,Map.of());
        public Placement {
            if(x < -32||x>32||y < -32||y>32||z < -32||z>32)throw new IllegalArgumentException("各方向位移限两格");
            pitch=Math.floorMod(pitch+128,256)-128;yaw=Math.floorMod(yaw+128,256)-128;roll=Math.floorMod(roll+128,256)-128;
            panels=Map.copyOf(panels);
        }
        public boolean references(String hash){return panels.values().stream().anyMatch(a->a.image.equals(hash));}
        public void validate(String key){
            var slots=key.isEmpty()?Map.<String,List<Field>>of():mesh(key).slots();
            for(var e:panels.entrySet()){
                var fields=slots.get(e.getKey());
                if(fields==null||live(e.getKey()))throw new IllegalArgumentException("未知牌面");
                for(int i:e.getValue().typefaces().keySet())if(i<0||i>=fields.size())throw new IllegalArgumentException("未知文字栏");
                for(int i:e.getValue().light())if(i<0||i>=fields.size())throw new IllegalArgumentException("未知字重栏");
                for(int i:java.util.stream.Stream.concat(e.getValue().fields().keySet().stream(),e.getValue().fonts().keySet().stream()).toList())if(i<0||i>=fields.size())throw new IllegalArgumentException("未知文字栏");
            }
        }
        public static Placement parse(String json){if(json.length()>16384)throw new IllegalArgumentException("设施参数过长");return Objects.requireNonNull(BoardDesign.JSON.fromJson(json,Placement.class));}
    }
    public static boolean live(String slot){return slot.startsWith("led-screen_")||slot.startsWith("lcd-");}
    public static boolean display(String key){return key.equals("departure")||key.equals("concourse");}
    public static boolean gate(String key){return Set.of("service-gate","gate","wide-gate").contains(key);}
    public static Matrix4f transform(String key,BoardDesign design,Placement p){
        return transform(key,design.heading(),design.width(),design.mount(),p);
    }
    public static Matrix4f transform(String key,int heading,int widthInBlocks,BoardDesign.Mount mount,Placement p){
        boolean board=display(key);
        var m=new Matrix4f().translation(.5f+p.x/16f,p.y/16f+(key.isEmpty()?.55f:0),.5f+p.z/16f);
        float unit=(float)(Math.PI/128);
        m.rotateY((heading+p.yaw)*unit+(key.isEmpty()?0:(float)Math.PI)).rotateX(p.pitch*unit).rotateZ(p.roll*unit);
        if(board){
            float width=key.equals("departure")?39:71;
            float scale=widthInBlocks*16f/width;
            m.translate(0,mount==BoardDesign.Mount.POST?.42f*scale:.12f,0).scale(scale);
            if(mount==BoardDesign.Mount.WALL)m.translate(0,0,.33f);
        }
        return m;
    }
    public static Matrix4f part(Matrix4f base,String group,boolean open){
        if(!open)return base;
        return switch(group){
            case "gate_leaf" -> new Matrix4f(base).translate(-.48f,0,0).rotateY((float)Math.PI/2).translate(.48f,0,0);
            case "flap_left" -> new Matrix4f(base).translate(-.29f,0,0);
            case "flap_right" -> new Matrix4f(base).translate(.29f,0,0);
            default -> base;
        };
    }
    public static boolean visible(String group,String key,BoardDesign.Mount mount){
        if(!display(key))return true;
        return switch(group){
            case "mount"->mount==BoardDesign.Mount.HANGING;
            case "post_mount"->mount==BoardDesign.Mount.POST;
            case "wall_mount"->mount==BoardDesign.Mount.WALL;
            default->true;
        };
    }
    public static AABB bounds(Box b,Matrix4f m){
        return com.omiyaplus.railx.platform.door.DoorModel.box(new Vector3f(b.lo),new Vector3f(b.hi),m);
    }
    public static List<Box> selection(String key,BoardDesign design){
        if(!key.isEmpty())return mesh(key).collision();
        float half=design.width()/2f;
        return List.of(new Box(new float[]{-half,-.29f,-.075f},new float[]{half,.29f,.075f},"body"));
    }
    public static AABB local(Box b){return new AABB(b.lo[0],b.lo[1],b.lo[2],b.hi[0],b.hi[1],b.hi[2]);}
    public static List<AABB> boxes(String key,BoardDesign design,Placement placement,boolean open){

        var base=transform(key,design,placement);
        var result=new ArrayList<AABB>();
        for(var b:selection(key,design))if(visible(b.group,key,design.mount())){
            if(b.group.equals("entrance_sign"))continue;
            var matrix=part(base,b.group,open);
            Vector3f min=new Vector3f(b.lo),max=new Vector3f(b.hi);
            // The standard gate has a nominal 0.6-block passage. Leave clearance for the player.
            if(key.equals("gate") && b.group.equals("body")){
                if(max.x<0)max.x-=.02f;
                else if(min.x>0)min.x+=.02f;
            }
            var size=new Vector3f(max).sub(min);
            int axis=size.maxComponent();
            var direction=matrix.transformDirection(new Vector3f().setComponent(axis,1)).normalize();
            int steps=Math.abs(direction.get(direction.maxComponent()))>.9999f?1:Math.max(1,(int)Math.ceil(size.get(axis)*4));
            for(int i=0;i<steps;i++){
                var start=new Vector3f(min).setComponent(axis,min.get(axis)+size.get(axis)*i/steps);
                var end=new Vector3f(max).setComponent(axis,min.get(axis)+size.get(axis)*(i+1)/steps);
                result.add(com.omiyaplus.railx.platform.door.DoorModel.box(start,end,matrix));
            }
        }
        return result;
    }
}
