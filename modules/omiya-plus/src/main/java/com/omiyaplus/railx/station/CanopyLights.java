package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.util.*;

/** Owned invisible light blocks survive save/reload. Unloaded chunks reconcile on their next load. */
@EventBusSubscriber(modid="railxomiyaplus")
public final class CanopyLights extends SavedData {
    private final Map<BlockPos,Set<BlockPos>> owners=new HashMap<>();
    private final Map<BlockPos,Integer> refs=new HashMap<>();
    private final Map<BlockPos,Set<BlockPos>> roofs=new HashMap<>();
    private final Map<BlockPos,Integer> roofRefs=new HashMap<>();
    private final Map<Long,Set<BlockPos>> pending=new HashMap<>();
    private final Set<Long> readyChunks=new LinkedHashSet<>();
    private final Map<BlockPos,StationSpan> applied=new HashMap<>();
    private boolean initialized;
    public static CanopyLights get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(new Factory<>(CanopyLights::new,CanopyLights::read),"railxomiyaplus_canopy_lights");
    }
    public Set<BlockPos> positions(BlockPos node){return Set.copyOf(owners.getOrDefault(node,Set.of()));}
    public static void sync(ServerLevel level){get(level).reconcile(level);}
    private void reconcile(ServerLevel level){
        var stations=PlatformData.get(level).stations;
        Set<BlockPos> known=new HashSet<>(owners.keySet());known.addAll(roofs.keySet());
        for(var node:known)if(stations.get(node)==null){
            replace(level,node,Set.of(),owners,refs);
            replace(level,node,Set.of(),roofs,roofRefs);
        }
        applied.keySet().removeIf(node->stations.get(node)==null);
        for(var span:stations.all()){
            if(span.kind()!=StationSpan.Kind.CANOPY||span.equals(applied.get(span.control())))continue;
            if(!span.model().isEmpty()&&DoorAssets.model(span.asset())==null){
                try{DoorAssets.load(DoorServer.assets(level),span.asset(),false);}catch(Exception missing){continue;}
            }
            var model=DoorAssets.model(span.asset());if(model==null)continue;
            Set<BlockPos> targets=new HashSet<>();int n=span.modules();
            for(int i=0;i<n;i++)for(var lamp:model.stationEmitters){
                var pos=BlockPos.containing(span.canopyPoint(i,n,lamp.x,lamp.y,lamp.z));
                if(!level.isOutsideBuildHeight(pos))targets.add(pos);
            }
            replace(level,span.control(),targets,owners,refs);
            var cover=CanopyRoof.cells(span,model);
            // When two model surfaces share a voxel, put its rain cap immediately above the tube.
            for(var lamp:targets)if(cover.remove(lamp))cover.add(lamp.above());
            cover.removeIf(level::isOutsideBuildHeight);
            replace(level,span.control(),cover,roofs,roofRefs);applied.put(span.control(),span);
        }
        if(!initialized)pending.keySet().forEach(key->{if(level.hasChunk(ChunkPos.getX(key),ChunkPos.getZ(key)))readyChunks.add(key);});
        initialized=true;
    }
    private void replace(ServerLevel level,BlockPos node,Set<BlockPos> targets,Map<BlockPos,Set<BlockPos>> owners,Map<BlockPos,Integer> refs){
        Set<BlockPos> old=owners.getOrDefault(node,Set.of());
        for(var pos:old)if(!targets.contains(pos)){if(refs.merge(pos,-1,Integer::sum)<=0)refs.remove(pos);queue(pos);}
        for(var pos:targets)if(!old.contains(pos)){refs.merge(pos,1,Integer::sum);queue(pos);}
        if(targets.isEmpty())owners.remove(node);else owners.put(node,Set.copyOf(targets));
        if(!old.equals(targets)){
            for(var group:List.of(old,targets))for(var pos:group)if(level.hasChunkAt(pos))readyChunks.add(new ChunkPos(pos).toLong());
            setDirty();
        }
    }
    private void queue(BlockPos pos){pending.computeIfAbsent(new ChunkPos(pos).toLong(),k->new HashSet<>()).add(pos);}
    private void apply(ServerLevel level,long chunk){
        var todo=pending.remove(chunk);if(todo==null)return;
        var light=PlatformContent.CANOPY_LIGHT.get();
        for(var pos:todo){
            var state=level.getBlockState(pos);
            var roof=PlatformContent.CANOPY_ROOF.get();
            if(!state.isAir()&&!state.is(light)&&!state.is(roof))continue;
            var target=refs.containsKey(pos)?light:roofRefs.containsKey(pos)?roof:Blocks.AIR;
            if(!state.is(target))level.setBlock(pos,target.defaultBlockState(),2);
        }
        setDirty();
    }
    @SubscribeEvent public static void broken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e){
        if(!(e.getLevel() instanceof ServerLevel level))return;
        var data=get(level);var pos=e.getPos().immutable();
        if(data.roofRefs.containsKey(pos)||data.refs.containsKey(pos)){
            data.queue(pos);data.readyChunks.add(new ChunkPos(pos).toLong());data.setDirty();
        }
    }
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){
        if(!(e.getLevel() instanceof ServerLevel level))return;
        var lights=get(level);if(!lights.initialized)lights.reconcile(level);
        int budget=4;var it=lights.readyChunks.iterator();while(budget-->0&&it.hasNext()){
            long key=it.next();it.remove();if(level.hasChunk(ChunkPos.getX(key),ChunkPos.getZ(key)))lights.apply(level,key);
        }
    }
    @SubscribeEvent public static void chunk(ChunkEvent.Load e){
        if(!(e.getLevel() instanceof ServerLevel level))return;
        var pos=e.getChunk().getPos();level.getServer().execute(()->{
            var lights=get(level);if(level.hasChunk(pos.x,pos.z))lights.apply(level,pos.toLong());
        });
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){
        var list=saveOwners(owners);tag.put("roofs",saveOwners(roofs));
        tag.put("owners",list);tag.putLongArray("pending",pending.values().stream().flatMap(Collection::stream).mapToLong(BlockPos::asLong).toArray());return tag;
    }
    private static ListTag saveOwners(Map<BlockPos,Set<BlockPos>> ownership){
        var list=new ListTag();ownership.forEach((node,set)->{var entry=new CompoundTag();entry.putLong("node",node.asLong());
            entry.putLongArray("lamps",set.stream().mapToLong(BlockPos::asLong).toArray());list.add(entry);});return list;
    }
    private static CanopyLights read(CompoundTag tag,HolderLookup.Provider registries){
        var state=new CanopyLights();
        for(var key:List.of("owners","roofs"))for(var value:tag.getList(key,Tag.TAG_COMPOUND)){var entry=(CompoundTag)value;Set<BlockPos> set=new HashSet<>();
            for(long p:entry.getLongArray("lamps"))set.add(BlockPos.of(p));(key.equals("roofs")?state.roofs:state.owners).put(BlockPos.of(entry.getLong("node")),set);
            set.forEach(p->(key.equals("roofs")?state.roofRefs:state.refs).merge(p,1,Integer::sum));}
        for(long p:tag.getLongArray("pending"))state.queue(BlockPos.of(p));return state;
    }
}
