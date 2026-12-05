package com.omiyaplus.railx.platform.door;

import net.minecraft.world.phys.AABB;
import java.util.*;

/** One-time 1/32 m mesh voxelization. Flood fill preserves door openings; merged boxes follow bones. */
final class DoorMeshCollision {
    private static final double SCALE=32;
    private record Axis(double x,double y,double z,double min,double max,double radius) {}
    static List<AABB> boxes(DoorMesh mesh,long[] budget){
        AABB bound=mesh.bounds();
        int ox=(int)Math.floor(bound.minX*SCALE),oy=(int)Math.floor(bound.minY*SCALE),oz=(int)Math.floor(bound.minZ*SCALE);
        int nx=Math.max(1,(int)Math.ceil(bound.maxX*SCALE)-ox),ny=Math.max(1,(int)Math.ceil(bound.maxY*SCALE)-oy),nz=Math.max(1,(int)Math.ceil(bound.maxZ*SCALE)-oz);
        long volume=(long)nx*ny*nz;
        if(volume>1048576||(budget[1]+=volume)>2097152)throw new IllegalArgumentException("mesh 碰撞体积过大，请拆分或使用简化碰撞部件");
        int size=(int)volume;BitSet solid=new BitSet(size);
        for(var t:mesh.triangles()){
            double[][] p={point(t.a()),point(t.b()),point(t.c())};List<Axis> axes=new ArrayList<>();
            double[][] edges={sub(p[1],p[0]),sub(p[2],p[1]),sub(p[0],p[2])};
            axis(axes,cross(edges[0],edges[1]),p);
            for(var edge:edges)for(var unit:new double[][]{{1,0,0},{0,1,0},{0,0,1}})axis(axes,cross(edge,unit),p);
            int[] low=new int[3],high=new int[3],origin={ox,oy,oz},length={nx,ny,nz};
            for(int a=0;a<3;a++){
                low[a]=Math.max(0,Math.min(length[a]-1,(int)Math.floor(Math.min(p[0][a],Math.min(p[1][a],p[2][a])))-origin[a]));
                high[a]=Math.min(length[a]-1,(int)Math.floor(Math.max(p[0][a],Math.max(p[1][a],p[2][a])))-origin[a]);
            }
            long work=(long)(high[0]-low[0]+1)*(high[1]-low[1]+1)*(high[2]-low[2]+1);
            if((budget[0]+=work)>8000000)throw new IllegalArgumentException("mesh 碰撞计算量过大，请简化碰撞网格");
            for(int y=low[1];y<=high[1];y++)for(int z=low[2];z<=high[2];z++)for(int x=low[0];x<=high[0];x++){
                int i=index(x,y,z,nx,nz);if(solid.get(i))continue;boolean hit=true;
                for(var a:axes){double center=a.x*(x+ox+.5)+a.y*(y+oy+.5)+a.z*(z+oz+.5);
                    if(center+a.radius<a.min-1e-7||center-a.radius>a.max+1e-7){hit=false;break;}}
                if(hit)solid.set(i);
            }
        }
        // Fill volumes enclosed by mesh surfaces. Open doorways remain connected to the outside.
        BitSet outside=new BitSet(size);int[] queue=new int[size];int tail=0,head=0;
        for(int y=0;y<ny;y++)for(int z=0;z<nz;z++)for(int x=0;x<nx;x++)if(x==0||x==nx-1||y==0||y==ny-1||z==0||z==nz-1){
            int i=index(x,y,z,nx,nz);if(!solid.get(i)&&!outside.get(i)){outside.set(i);queue[tail++]=i;}}
        while(head<tail){
            int i=queue[head++],x=i%nx,z=i/nx%nz,y=i/(nx*nz);
            int[] neighbors={x>0?i-1:-1,x+1<nx?i+1:-1,z>0?i-nx:-1,z+1<nz?i+nx:-1,y>0?i-nx*nz:-1,y+1<ny?i+nx*nz:-1};
            for(int next:neighbors)if(next>=0&&!solid.get(next)&&!outside.get(next)){outside.set(next);queue[tail++]=next;}
        }
        solid.set(0,size);solid.andNot(outside);
        List<AABB> result=new ArrayList<>();
        for(int i=solid.nextSetBit(0);i>=0;i=solid.nextSetBit(i)){
            int x=i%nx,z=i/nx%nz,y=i/(nx*nz),ex=x+1,ez=z+1,ey=y+1;
            while(ex<nx&&solid.get(index(ex,y,z,nx,nz)))ex++;
            while(ez<nz&&filled(solid,x,ex,y,y+1,ez,ez+1,nx,nz))ez++;
            while(ey<ny&&filled(solid,x,ex,ey,ey+1,z,ez,nx,nz))ey++;
            for(int yy=y;yy<ey;yy++)for(int zz=z;zz<ez;zz++)solid.clear(index(x,yy,zz,nx,nz),index(ex,yy,zz,nx,nz));
            var b=new AABB(Math.max(bound.minX,(x+ox)/SCALE),Math.max(bound.minY,(y+oy)/SCALE),Math.max(bound.minZ,(z+oz)/SCALE),
                Math.min(bound.maxX,(ex+ox)/SCALE),Math.min(bound.maxY,(ey+oy)/SCALE),Math.min(bound.maxZ,(ez+oz)/SCALE));
            if(b.getXsize()>1e-7&&b.getYsize()>1e-7&&b.getZsize()>1e-7)result.add(b);
            if(result.size()>2048)throw new IllegalArgumentException("mesh 碰撞碎片超过 2048，请简化网格");
        }
        return result;
    }
    private static boolean filled(BitSet bits,int x,int ex,int y,int ey,int z,int ez,int nx,int nz){
        for(int yy=y;yy<ey;yy++)for(int zz=z;zz<ez;zz++){int first=index(x,yy,zz,nx,nz);if(bits.nextClearBit(first)<first+ex-x)return false;}return true;
    }
    private static int index(int x,int y,int z,int nx,int nz){return (y*nz+z)*nx+x;}
    private static double[] point(DoorMesh.Vertex v){return new double[]{v.position().x*SCALE,v.position().y*SCALE,v.position().z*SCALE};}
    private static double[] sub(double[] a,double[] b){return new double[]{a[0]-b[0],a[1]-b[1],a[2]-b[2]};}
    private static double[] cross(double[] a,double[] b){return new double[]{a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]};}
    private static void axis(List<Axis> axes,double[] a,double[][] p){
        if(a[0]*a[0]+a[1]*a[1]+a[2]*a[2]<1e-15)return;
        double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
        for(var v:p){double value=a[0]*v[0]+a[1]*v[1]+a[2]*v[2];min=Math.min(min,value);max=Math.max(max,value);}
        axes.add(new Axis(a[0],a[1],a[2],min,max,(Math.abs(a[0])+Math.abs(a[1])+Math.abs(a[2]))*.5));
    }
}
