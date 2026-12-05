package com.omiyaplus.railx.platform;

import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.*;

/** Section-local immutable collision pieces, retained independently of endpoint chunk residency. */
public final class PlatformIndex {
    private record Piece(AABB bounds,VoxelShape shape) {}
    private record Entry(PlatformGeometry geometry,Map<Long,List<Piece>> sections) {}
    private final Map<UUID,Entry> entries=new LinkedHashMap<>();
    private final Map<Long,Map<UUID,List<Piece>>> sections=new HashMap<>();
    public long builds;
    public PlatformIndex() {}
    public PlatformIndex(PlatformIndex source) {
        entries.putAll(source.entries);source.sections.forEach((key,value)->sections.put(key,new HashMap<>(value)));builds=source.builds;
    }
    public void put(PlatformCurve curve) {
        Entry old=entries.get(curve.id());
        if(old!=null && old.geometry.curve.equals(curve))return;
        PlatformGeometry geometry=new PlatformGeometry(curve);
        Map<Long,List<Piece>> slices=new HashMap<>();
        for(AABB b:geometry.boxes())for(int x=sec(b.minX);x<=sec(b.maxX-1e-8);x++)
            for(int y=sec(b.minY);y<=sec(b.maxY-1e-8);y++)for(int z=sec(b.minZ);z<=sec(b.maxZ-1e-8);z++) {
                AABB clipped=b.intersect(new AABB(x*16,y*16,z*16,x*16+16,y*16+16,z*16+16));
                slices.computeIfAbsent(SectionPos.asLong(x,y,z),k->new ArrayList<>()).add(new Piece(clipped,Shapes.create(clipped)));
            }
        remove(curve.id()); entries.put(curve.id(),new Entry(geometry,slices));
        slices.forEach((key,pieces)->sections.computeIfAbsent(key,k->new HashMap<>()).put(curve.id(),List.copyOf(pieces)));
        builds++;
    }
    public void remove(UUID id) {
        Entry old=entries.remove(id);if(old==null)return;
        for(long key:old.sections.keySet()) {var bucket=sections.get(key);bucket.remove(id);if(bucket.isEmpty())sections.remove(key);}
    }
    public Collection<PlatformGeometry> geometries() { return entries.values().stream().map(Entry::geometry).toList(); }
    public PlatformGeometry geometry(UUID id) { Entry e=entries.get(id);return e==null?null:e.geometry; }
    public boolean isEmpty() { return entries.isEmpty(); }
    public List<VoxelShape> collisions(AABB query) {
        List<VoxelShape> out=new ArrayList<>(); if(entries.isEmpty())return out;
        // Large mod queries use the sparse occupied sections instead of iterating a huge empty volume.
        long volume=(long)(sec(query.maxX)-sec(query.minX)+1)*(sec(query.maxY)-sec(query.minY)+1)*(sec(query.maxZ)-sec(query.minZ)+1);
        if(volume>4096) {
            for(var bucket:sections.values())collect(bucket,query,out);
        } else for(int x=sec(query.minX);x<=sec(query.maxX);x++)for(int y=sec(query.minY);y<=sec(query.maxY);y++)for(int z=sec(query.minZ);z<=sec(query.maxZ);z++)
            collect(sections.get(SectionPos.asLong(x,y,z)),query,out);
        return out;
    }
    private static void collect(Map<UUID,List<Piece>> bucket,AABB query,List<VoxelShape> out) {
        if(bucket!=null)for(var pieces:bucket.values())for(var piece:pieces)if(piece.bounds.intersects(query))out.add(piece.shape);
    }
    private static int sec(double value) { return Mth.floor(value)>>4; }
}
