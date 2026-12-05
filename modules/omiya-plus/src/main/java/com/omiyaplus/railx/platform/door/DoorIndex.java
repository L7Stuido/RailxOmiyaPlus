package com.omiyaplus.railx.platform.door;

import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** Spatial lookup survives endpoint unload. Collision is built lazily only for queried doors. */
public final class DoorIndex {
    public static final class Entry {
        public final DoorInstance door;
        public final AABB bounds;
        private List<Double> phase=List.of();
        private DoorModel model;
        private List<VoxelShape> shapes=List.of();
        private final java.util.function.Function<String,DoorModel> models;
        private final java.util.function.BiFunction<DoorInstance,DoorModel,List<Double>> phases;
        Entry(DoorInstance d,java.util.function.Function<String,DoorModel> models,java.util.function.BiFunction<DoorInstance,DoorModel,List<Double>> phases){door=d;this.models=models;this.phases=phases;var m=models.apply(d.model);
            bounds=m==null?new AABB(d.origin.add(-.1,0,-.1),d.origin.add(.1,.2,.1)):DoorCollision.bounds(d,m);}
        List<VoxelShape> shapes(){
            var current=models.apply(door.model);
            if(current!=null)door.motion.prepare(current);
            var next=current==null?List.<Double>of():phases.apply(door,current);
            if(current!=model||!phase.equals(next)){
                model=current;phase=next;
                shapes=model==null?List.of():DoorCollision.boxes(door,model,phase).stream().map(Shapes::create).toList();
            }
            return shapes;
        }
    }
    private final Map<UUID,Entry> entries=new LinkedHashMap<>();
    private final java.util.function.Function<String,DoorModel> models;
    private final java.util.function.BiFunction<DoorInstance,DoorModel,List<Double>> phases;
    public DoorIndex(){this(DoorAssets::model);}
    public DoorIndex(java.util.function.Function<String,DoorModel> models){this(models,(d,m)->d.motion.phases(m,0));}
    public DoorIndex(java.util.function.Function<String,DoorModel> models,java.util.function.BiFunction<DoorInstance,DoorModel,List<Double>> phases){this.models=models;this.phases=phases;}
    private final Map<Long,Set<Entry>> sections=new HashMap<>();
    public void clear(){entries.clear();sections.clear();}
    public void put(DoorInstance d){
        remove(d.id);var e=new Entry(d,models,phases);entries.put(d.id,e);
        for(int x=sec(e.bounds.minX);x<=sec(e.bounds.maxX);x++)for(int y=sec(e.bounds.minY);y<=sec(e.bounds.maxY);y++)
            for(int z=sec(e.bounds.minZ);z<=sec(e.bounds.maxZ);z++)sections.computeIfAbsent(SectionPos.asLong(x,y,z),k->new HashSet<>()).add(e);
    }
    public void remove(UUID id){
        var e=entries.remove(id);if(e==null)return;
        for(int x=sec(e.bounds.minX);x<=sec(e.bounds.maxX);x++)for(int y=sec(e.bounds.minY);y<=sec(e.bounds.maxY);y++)for(int z=sec(e.bounds.minZ);z<=sec(e.bounds.maxZ);z++){
            long key=SectionPos.asLong(x,y,z);var bucket=sections.get(key);if(bucket!=null){bucket.remove(e);if(bucket.isEmpty())sections.remove(key);}
        }
    }
    public Set<Entry> query(AABB box){
        Set<Entry> result=new HashSet<>();
        long volume=(long)(sec(box.maxX)-sec(box.minX)+1)*(sec(box.maxY)-sec(box.minY)+1)*(sec(box.maxZ)-sec(box.minZ)+1);
        if(volume>4096){for(var e:entries.values())if(e.bounds.intersects(box))result.add(e);return result;}
        for(int x=sec(box.minX);x<=sec(box.maxX);x++)for(int y=sec(box.minY);y<=sec(box.maxY);y++)for(int z=sec(box.minZ);z<=sec(box.maxZ);z++){
            var bucket=sections.get(SectionPos.asLong(x,y,z));if(bucket!=null)for(var e:bucket)if(e.bounds.intersects(box))result.add(e);
        }return result;
    }
    public List<VoxelShape> collisions(AABB box){
        List<VoxelShape> result=new ArrayList<>();
        for(var e:query(box))for(var shape:e.shapes())if(shape.bounds().intersects(box))result.add(shape);return result;
    }
    private static int sec(double v){return ((int)Math.floor(v))>>4;}
}

