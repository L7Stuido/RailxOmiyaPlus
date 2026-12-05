package com.omiyaplus.railx.lod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Main-thread rasterization, immutable per-chunk publication for DH workers. */
public final class PlatformLodIndex {
    public record Snapshot(Map<Long,BlockState> cells,int minY,int maxY,Map<Integer,Integer> tops,Set<Long> nodes){
        public static final Snapshot EMPTY=new Snapshot(Map.of(),Integer.MAX_VALUE,Integer.MIN_VALUE,Map.of(),Set.of());
        public BlockState at(int x,int y,int z){return cells.get(BlockPos.asLong(x,y,z));}
        public int top(int x,int z){return tops.getOrDefault((x&15)*16+(z&15),Integer.MIN_VALUE);}
    }
    private final Map<Object,Set<Long>> owners=new HashMap<>();
    private final Map<Long,Map<Object,Map<Long,BlockState>>> chunks=new HashMap<>();
    private final Map<Long,Snapshot> published=new ConcurrentHashMap<>();
    private final Set<Long> dirty=new HashSet<>();
    public long builds;
    public Snapshot snapshot(long chunk){return published.getOrDefault(chunk,Snapshot.EMPTY);}
    public void remove(Object owner){
        var keys=owners.remove(owner);if(keys==null)return;
        for(long key:keys){var bucket=chunks.get(key);bucket.remove(owner);if(bucket.isEmpty())chunks.remove(key);dirty.add(key);}
    }
    public void put(Object owner,Collection<AABB> boxes,BlockState material,int minY,int maxY){
        Map<Long,Map<Long,BlockState>> next=new HashMap<>();
        // Sample voxel centres: the 1 cm anti-flicker lift must not add a whole LOD layer.
        for(var b:boxes)for(int x=(int)Math.ceil(b.minX-.5);x<b.maxX-.5;x++)
            for(int z=(int)Math.ceil(b.minZ-.5);z<b.maxZ-.5;z++)
                for(int y=Math.max(minY,(int)Math.ceil(b.minY-.5));y<Math.min(maxY,b.maxY-.5);y++)
                    next.computeIfAbsent(ChunkPos.asLong(x>>4,z>>4),k->new HashMap<>()).put(BlockPos.asLong(x,y,z),material);
        // Remember the original block even if its visual deck moved into another chunk.
        if(owner instanceof BlockPos p)next.computeIfAbsent(ChunkPos.asLong(p.getX()>>4,p.getZ()>>4),k->new HashMap<>());
        remove(owner);owners.put(owner,Set.copyOf(next.keySet()));
        next.forEach((key,cells)->{chunks.computeIfAbsent(key,k->new LinkedHashMap<>()).put(owner,Map.copyOf(cells));dirty.add(key);});builds++;
    }
    public Set<Long> publish(){
        var changed=Set.copyOf(dirty);dirty.clear();
        for(long key:changed){
            var bucket=chunks.get(key);if(bucket==null){published.remove(key);continue;}
            Map<Long,BlockState> cells=new HashMap<>();bucket.values().forEach(cells::putAll);
            int lo=Integer.MAX_VALUE,hi=Integer.MIN_VALUE;Map<Integer,Integer> tops=new HashMap<>();
            for(long pos:cells.keySet()){
                int y=BlockPos.getY(pos);lo=Math.min(lo,y);hi=Math.max(hi,y+1);
                tops.merge((BlockPos.getX(pos)&15)*16+(BlockPos.getZ(pos)&15),y,Math::max);
            }
            Set<Long> nodes=new HashSet<>();
            for(var owner:bucket.keySet())if(owner instanceof BlockPos p)nodes.add(p.asLong());
            published.put(key,new Snapshot(Map.copyOf(cells),lo,hi,Map.copyOf(tops),Set.copyOf(nodes)));
        }
        return changed;
    }
}
