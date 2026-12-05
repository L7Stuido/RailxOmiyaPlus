package com.omiyaplus.railx.platform.door;

import com.google.gson.*;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

/** Blockbench Generic Model meshes: local vertices, per-vertex UVs and ordered polygons. */
public record DoorMesh(int bone,Matrix4f local,List<Triangle> triangles,boolean glow,boolean collision,AABB bounds) {
    public record Vertex(Vector3f position,float u,float v) {}
    public record Triangle(int texture,Vertex a,Vertex b,Vertex c) {}
    static DoorMesh parse(JsonObject json,int bone,List<DoorModel.Texture> textures,boolean glow,boolean collision){
        var vertices=new LinkedHashMap<String,Vector3f>();var source=json.getAsJsonObject("vertices");
        if(source==null||source.size()>8192)throw new IllegalArgumentException("mesh 顶点缺失或超过 8192");
        for(var e:source.entrySet())vertices.put(e.getKey(),DoorModel.vec(e.getValue().getAsJsonArray(),1f/16));
        Vector3f origin=json.has("origin")?DoorModel.vec(json.getAsJsonArray("origin"),1f/16):new Vector3f();
        Vector3f rotation=json.has("rotation")?DoorModel.vec(json.getAsJsonArray("rotation"),1):new Vector3f();
        // Mesh vertices are local to origin, unlike cube from/to coordinates.
        Matrix4f local=new Matrix4f().translate(origin).rotateZYX((float)Math.toRadians(rotation.z),(float)Math.toRadians(rotation.y),(float)Math.toRadians(rotation.x));
        List<Triangle> triangles=new ArrayList<>();var faces=json.getAsJsonObject("faces");
        if(faces==null||faces.size()>8192)throw new IllegalArgumentException("mesh 面缺失或超过 8192");
        for(var entry:faces.entrySet()){
            var face=entry.getValue().getAsJsonObject();var keys=DoorModel.array(face,"vertices");
            if(keys.size()<3)continue; // Blockbench permits editor-only edges.
            if(keys.size()>64)throw new IllegalArgumentException("单面最多 64 顶点");
            List<String> ids=new ArrayList<>();Set<String> unique=new HashSet<>();
            for(var key:keys){String id=key.getAsString();if(!vertices.containsKey(id)||!unique.add(id))throw new IllegalArgumentException("mesh 引用缺失/重复顶点");ids.add(id);}
            if(ids.size()==4)ids=sortQuad(vertices,ids);
            int texture=DoorModel.texture(face,textures);var uv=face.has("uv")?face.getAsJsonObject("uv"):new JsonObject();
            List<Vertex> polygon=new ArrayList<>();
            for(String id:ids){
                float u=0,v=0;
                if(texture>=0){
                    if(!uv.has(id)||!uv.get(id).isJsonArray()||uv.getAsJsonArray(id).size()!=2)throw new IllegalArgumentException("mesh 缺少顶点 UV: "+id);
                    u=DoorModel.finite(uv.getAsJsonArray(id).get(0))/textures.get(texture).uvWidth();
                    v=DoorModel.finite(uv.getAsJsonArray(id).get(1))/textures.get(texture).uvHeight();
                }
                polygon.add(new Vertex(vertices.get(id),u,v));
            }
            for(int[] indices:triangulate(polygon))triangles.add(new Triangle(texture,polygon.get(indices[0]),polygon.get(indices[1]),polygon.get(indices[2])));
            if(triangles.size()>16384)throw new IllegalArgumentException("mesh 三角面超过 16384");
        }
        if(triangles.isEmpty())throw new IllegalArgumentException("mesh 没有有效面");
        Vector3f min=new Vector3f(Float.POSITIVE_INFINITY),max=new Vector3f(Float.NEGATIVE_INFINITY);
        for(var t:triangles)for(var v:List.of(t.a,t.b,t.c)){min.min(v.position);max.max(v.position);}
        // Single-sided glass still needs finite collision thickness.
        for(int axis=0;axis<3;axis++)if(max.get(axis)-min.get(axis)<1e-5){min.setComponent(axis,min.get(axis)-1f/64);max.setComponent(axis,max.get(axis)+1f/64);}
        return new DoorMesh(bone,local,List.copyOf(triangles),glow,collision,new AABB(min.x,min.y,min.z,max.x,max.y,max.z));
    }
    private static List<String> sortQuad(Map<String,Vector3f> points,List<String> keys){
        var a=points.get(keys.get(0));var b=points.get(keys.get(1));var c=points.get(keys.get(2));var d=points.get(keys.get(3));
        if(opposite(b,c,a,d))return List.of(keys.get(2),keys.get(0),keys.get(1),keys.get(3));
        if(opposite(a,b,c,d))return List.of(keys.get(0),keys.get(2),keys.get(1),keys.get(3));return keys;
    }
    private static boolean opposite(Vector3f a,Vector3f b,Vector3f c,Vector3f d){
        var edge=new Vector3f(b).sub(a);if(edge.lengthSquared()<1e-12)return false;
        float f=new Vector3f(c).sub(a).dot(edge)/edge.lengthSquared();
        return new Vector3f(a).fma(f,edge).sub(c).dot(new Vector3f(d).sub(b))>1e-10;
    }
    /** Ear clipping keeps concave faces and their original UV correspondence. */
    static List<int[]> triangulate(List<Vertex> polygon){
        int n=polygon.size();var normal=new Vector3f();
        for(int i=1;i<n-1;i++){
            var candidate=new Vector3f(polygon.get(i).position).sub(polygon.get(0).position)
                .cross(new Vector3f(polygon.get(i+1).position).sub(polygon.get(0).position));
            if(candidate.lengthSquared()>normal.lengthSquared())normal.set(candidate);
        }
        if(normal.lengthSquared()<1e-14)return List.of();
        int drop=Math.abs(normal.x)>=Math.abs(normal.y)&&Math.abs(normal.x)>=Math.abs(normal.z)?0:Math.abs(normal.y)>=Math.abs(normal.z)?1:2;
        double[] x=new double[n],y=new double[n];List<Integer> remaining=new ArrayList<>();double area=0;
        for(int i=0;i<n;i++){var p=polygon.get(i).position;x[i]=drop==0?p.y:p.x;y[i]=drop==2?p.y:p.z;remaining.add(i);}
        for(int i=0;i<n;i++)area+=x[i]*y[(i+1)%n]-x[(i+1)%n]*y[i];
        if(Math.abs(area)<1e-12)throw new IllegalArgumentException("mesh 面自交/面积为零");
        double sign=Math.signum(area);List<int[]> result=new ArrayList<>();
        while(remaining.size()>3){
            boolean found=false;
            for(int j=0;j<remaining.size();j++){
                int a=remaining.get(Math.floorMod(j-1,remaining.size())),b=remaining.get(j),c=remaining.get((j+1)%remaining.size());
                if(cross(x,y,a,b,c)*sign<=1e-12)continue;
                boolean inside=false;for(int p:remaining)if(p!=a&&p!=b&&p!=c&&cross(x,y,a,b,p)*sign>=-1e-12&&cross(x,y,b,c,p)*sign>=-1e-12&&cross(x,y,c,a,p)*sign>=-1e-12){inside=true;break;}
                if(inside)continue;result.add(new int[]{a,b,c});remaining.remove(j);found=true;break;
            }
            if(!found)throw new IllegalArgumentException("mesh 面无法三角化，请清理自交或重复边");
        }
        result.add(new int[]{remaining.get(0),remaining.get(1),remaining.get(2)});return result;
    }
    private static double cross(double[] x,double[] y,int a,int b,int c){return (x[b]-x[a])*(y[c]-y[a])-(y[b]-y[a])*(x[c]-x[a]);}
}
