package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import net.minecraft.core.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** Extra walkable deck on the station side of the existing edge and door line. */
public final class StationDecks {
    public static double side(PlatformGeometry g){return g.curve.style()==0?-1:1;}
    private record Tile(PlatformGeometry geometry,double from,double to,double width,AABB bounds){}
    private final Map<UUID,List<Tile>> tiles=new HashMap<>();
    private final Map<Long,Set<Tile>> buckets=new HashMap<>();
    private final Map<Tile,List<VoxelShape>> shapes=new HashMap<>();
    public void sync(PlatformIndex index,Map<UUID,Double> widths){
        for(var id:List.copyOf(tiles.keySet())){
            var first=tiles.get(id).getFirst();
            if(index.geometry(id)==first.geometry && Objects.equals(widths.get(id),first.width))continue;
            for(var tile:tiles.remove(id)){shapes.remove(tile);sections(tile.bounds,key->{var set=buckets.get(key);if(set!=null&&set.remove(tile)&&set.isEmpty())buckets.remove(key);});}
        }
        widths.forEach((id,width)->{
            if(tiles.containsKey(id))return;var g=index.geometry(id);if(g==null||!Double.isFinite(width)||width<.25||width>8)return;
            List<Tile> list=new ArrayList<>();
            for(double from=0;from<g.length;from+=1){double to=Math.min(from+1,g.length);
                Vec3 a=g.point(from,0,PlatformGeometry.TOP),b=g.point(to,0,PlatformGeometry.TOP);
                var tile=new Tile(g,from,to,width,new AABB(a,b).inflate(1+width+.5));list.add(tile);
                sections(tile.bounds,key->buckets.computeIfAbsent(key,k->new HashSet<>()).add(tile));
            }
            if(!list.isEmpty())tiles.put(id,list);
        });
    }
    private static void sections(AABB b,java.util.function.LongConsumer callback){
        for(int x=Mth.floor(b.minX)>>4;x<=(Mth.floor(b.maxX)>>4);x++)for(int y=Mth.floor(b.minY)>>4;y<=(Mth.floor(b.maxY)>>4);y++)
            for(int z=Mth.floor(b.minZ)>>4;z<=(Mth.floor(b.maxZ)>>4);z++)callback.accept(SectionPos.asLong(x,y,z));
    }
    private static List<VoxelShape> bake(Tile t){
        List<VoxelShape> out=new ArrayList<>();var g=t.geometry;double sign=side(g);
        for(double s=t.from;s<t.to;s+=.25)for(double x=0;x<t.width;x+=.25){
            AABB bounds=null;
            for(double d:new double[]{s,Math.min(s+.25,t.to)})for(double w:new double[]{x,Math.min(x+.25,t.width)})
                for(double y:new double[]{PlatformGeometry.TOP-.25,PlatformGeometry.TOP}){
                    Vec3 p=g.point(d,sign*(1+w),y);bounds=bounds==null?new AABB(p,p):bounds.minmax(new AABB(p,p));
                }
            out.add(Shapes.create(bounds));
        }
        return out;
    }
    public void collisions(AABB query,List<VoxelShape> out){
        if(buckets.isEmpty())return;
        Set<Tile> candidates=new HashSet<>();
        if(query.getXsize()>128||query.getYsize()>128||query.getZsize()>128)tiles.values().forEach(candidates::addAll);
        else sections(query,k->candidates.addAll(buckets.getOrDefault(k,Set.of())));
        for(var t:candidates)if(t.bounds.intersects(query))for(var shape:shapes.computeIfAbsent(t,StationDecks::bake))
            if(shape.bounds().intersects(query))out.add(shape);
    }
}
