package com.omiyaplus.railx.lod;

import com.omiyaplus.railx.platform.PlatformBlockEntity;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Coarse centerline for DH's voxel palette. All geometry is resolved on the level tick. */
final class TrackDistantLod {
    private record Span(BlockPos start, BlockPos end) {}
    private record Geometry(Vec3 start, Vec3 end, Vec3 axis1, Vec3 axis2, Object slip) {}
    final PlatformLodIndex index=new PlatformLodIndex();
    private final java.util.Queue<LevelChunk> loaded=new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final Set<BlockPos> dirty=ConcurrentHashMap.newKeySet();
    private final Map<Long,Set<BlockPos>> anchors=new HashMap<>();
    private final Map<BlockPos,Map<Span,Geometry>> previous=new HashMap<>();

    void changed(BlockPos pos) { dirty.add(pos.immutable()); }
    void loadedChunk(LevelChunk chunk) { loaded.add(chunk); }
    private void discover(LevelChunk chunk) {
        var old=anchors.get(chunk.getPos().toLong());
        if(old!=null)dirty.addAll(old);
        for(var be:chunk.getBlockEntities().values())if(be instanceof TrackBlockEntity)changed(be.getBlockPos());
    }

    Set<Long> update(Level level) {
        for(LevelChunk chunk; (chunk=loaded.poll())!=null;) {
            if(level.getChunkSource().getChunkNow(chunk.getPos().x,chunk.getPos().z)==chunk)discover(chunk);
        }
        int budget=16;
        for(var it=dirty.iterator();it.hasNext() && budget-->0;) {
            var pos=it.next();
            it.remove();
            if(!level.hasChunkAt(pos))continue;
            var be=level.getBlockEntity(pos);
            var old=previous.getOrDefault(pos,Map.of());
            Map<Span,Geometry> next=new HashMap<>();
            if(be instanceof TrackBlockEntity track && !(be instanceof PlatformBlockEntity)) {
                for(var curve:track.getConnections().values()) {
                    if(!curve.isPrimary())continue;
                    var key=new Span(pos,curve.getKey().immutable());
                    var shape=new Geometry(curve.starts.getFirst(),curve.starts.getSecond(),curve.axes.getFirst(),
                        curve.axes.getSecond(),com.omiyaplus.railx.switches.SlipRegistry.curve(curve));
                    next.put(key,shape);
                    if(!shape.equals(old.get(key)))rasterize(key,curve,level);
                }
            }
            for(var key:old.keySet())if(!next.containsKey(key))index.remove(key);
            long chunkKey=ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4);
            if(next.isEmpty()){
                previous.remove(pos);
                var set=anchors.get(chunkKey);
                if(set!=null){set.remove(pos);if(set.isEmpty())anchors.remove(chunkKey);}
            }else{
                previous.put(pos,next);
                anchors.computeIfAbsent(chunkKey,k->new HashSet<>()).add(pos);
            }
        }
        return index.publish();
    }
    private void rasterize(Span key,BezierConnection curve,Level level) {
        var slip=com.omiyaplus.railx.switches.SlipRegistry.curve(curve);
        int samples=Math.clamp((int)Math.ceil(curve.getLength()*3),1,32768);
        Set<BlockPos> cells=new HashSet<>();
        for(int i=0;i<=samples;i++){
            double t=(double)i/samples;
            Vec3 p=slip==null?curve.getPosition(t):slip.position(t);
            if(Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z))cells.add(BlockPos.containing(p));
        }
        index.put(key,cells.stream().map(AABB::new).toList(),Blocks.POLISHED_ANDESITE.defaultBlockState(),
            level.getMinBuildHeight(),level.getMaxBuildHeight());
    }
}
