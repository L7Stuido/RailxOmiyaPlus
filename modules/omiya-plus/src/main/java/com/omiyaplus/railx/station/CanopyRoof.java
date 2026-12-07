package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.door.DoorModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

/** Rasterize upper panels at block-column centers once per change of geometry. */
final class CanopyRoof {
    private record Triangle(Vec3 a, Vec3 b, Vec3 c) {}
    private static final Map<DoorModel,List<Triangle>> templates = Collections.synchronizedMap(new WeakHashMap<>());
    private static final int[][] CORNERS={{1,0,2,3},{5,1,3,7},{4,5,7,6},{0,4,6,2},{2,6,7,3},{0,1,5,4}};

    static Set<BlockPos> cells(StationSpan span, DoorModel model) {
        var panels=templates.computeIfAbsent(model,CanopyRoof::panels);
        Map<Long,Integer> heights=new HashMap<>();
        int modules=span.modules();
        for(int i=0;i<modules;i++) for(var tri:panels) {
            project(heights,point(span,i,modules,tri.a),point(span,i,modules,tri.b),point(span,i,modules,tri.c));
        }
        Set<BlockPos> cells=new HashSet<>();
        heights.forEach((xz,y)->cells.add(new BlockPos((int)(xz>>32),y,xz.intValue())));
        return cells;
    }
    private static Vec3 point(StationSpan span,int i,int count,Vec3 p){
        return span.canopyPoint(i,count,p.x,p.y,p.z);
    }
    private static List<Triangle> panels(DoorModel model){
        var pose=model.pose(0);
        double threshold=model.closedBounds.minY+model.closedBounds.getYsize()*.55;
        List<Triangle> result=new ArrayList<>();
        for(var cube:model.cubes){
            if(cube.glow()||cube.faces().isEmpty())continue;
            var matrix=new Matrix4f(pose[cube.bone()]).mul(cube.local());
            for(var face:cube.faces()){
                Vec3[] v=new Vec3[4];int i=0;
                for(int corner:CORNERS[face.side()]){
                    var p=new Vector3f((corner&1)==0?cube.from().x:cube.to().x,(corner&2)==0?cube.from().y:cube.to().y,
                        (corner&4)==0?cube.from().z:cube.to().z);
                    v[i++]=new Vec3(matrix.transformPosition(p));
                }
                panel(result,threshold,v[0],v[1],v[2]);panel(result,threshold,v[0],v[2],v[3]);
            }
        }
        for(var mesh:model.meshes){
            if(mesh.glow())continue;
            var matrix=new Matrix4f(pose[mesh.bone()]).mul(mesh.local());
            for(var t:mesh.triangles())if(t.texture()>=0)panel(result,threshold,
                new Vec3(matrix.transformPosition(new Vector3f(t.a().position()))),
                new Vec3(matrix.transformPosition(new Vector3f(t.b().position()))),
                new Vec3(matrix.transformPosition(new Vector3f(t.c().position()))));
        }
        return List.copyOf(result);
    }
    private static void panel(List<Triangle> list,double threshold,Vec3 a,Vec3 b,Vec3 c){
        if((a.y+b.y+c.y)/3>=threshold && Math.abs(b.subtract(a).cross(c.subtract(a)).y)>1e-6)
            list.add(new Triangle(a,b,c));
    }
    private static void project(Map<Long,Integer> heights,Vec3 a,Vec3 b,Vec3 c){
        double x1=b.x-a.x,z1=b.z-a.z,x2=c.x-a.x,z2=c.z-a.z,det=x1*z2-x2*z1;
        if(Math.abs(det)<1e-9)return;
        int x0=(int)Math.ceil(Math.min(a.x,Math.min(b.x,c.x))-.5),xEnd=(int)Math.floor(Math.max(a.x,Math.max(b.x,c.x))-.5);
        int z0=(int)Math.ceil(Math.min(a.z,Math.min(b.z,c.z))-.5),zEnd=(int)Math.floor(Math.max(a.z,Math.max(b.z,c.z))-.5);
        for(int x=x0;x<=xEnd;x++)for(int z=z0;z<=zEnd;z++){
            double dx=x+.5-a.x,dz=z+.5-a.z,u=(dx*z2-dz*x2)/det,v=(x1*dz-z1*dx)/det;
            if(u< -1e-7||v< -1e-7||u+v>1.0000001)continue;
            int y=(int)Math.ceil(a.y+u*(b.y-a.y)+v*(c.y-a.y)-1e-6);
            heights.merge(((long)x<<32)|(z&0xffffffffL),y,Math::max);
        }
    }
}
