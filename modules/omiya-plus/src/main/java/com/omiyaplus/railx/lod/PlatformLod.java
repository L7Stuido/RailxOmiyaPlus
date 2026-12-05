package com.omiyaplus.railx.lod;

import com.omiyaplus.railx.platform.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.*;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** No DH/client classes or world access from DH sampling threads. */
@EventBusSubscriber(modid="railxomiyaplus")
public final class PlatformLod {
    private static final class World {
        final PlatformLodIndex lod=new PlatformLodIndex();
        final TrackDistantLod tracks=new TrackDistantLod();
        final Map<UUID,PlatformGeometry> curves=new HashMap<>();
        long revision=Long.MIN_VALUE;
        PlatformIndex source;
        final Map<BlockPos,Node> nodes=new HashMap<>();
        final Map<BlockPos,Node> pendingNodes=new LinkedHashMap<>();
    }
    private record Node(net.minecraft.world.phys.Vec3 axis,net.minecraft.world.phys.Vec3 normal,
                        net.minecraft.world.phys.Vec3 offset,BlockState material){}
    private static final Map<Level,World> WORLDS=new ConcurrentHashMap<>();
    public static boolean enabled(){return ModList.get().isLoaded("distanthorizons");}
    public static BlockState material(int style){return PlatformContent.LOD.get().defaultBlockState().setValue(PlatformBlock.STYLE,style);}
    public static void trackChanged(Level level, BlockPos pos) {
        if(enabled()) WORLDS.computeIfAbsent(level,k->new World()).tracks.changed(pos);
    }
    public static PlatformLodIndex.Snapshot trackSnapshot(ChunkAccess chunk) {
        if(chunk instanceof ImposterProtoChunk proto)chunk=proto.getWrapped();
        if(!(chunk instanceof LevelChunk loaded))return PlatformLodIndex.Snapshot.EMPTY;
        var w=WORLDS.get(loaded.getLevel());
        return w==null?PlatformLodIndex.Snapshot.EMPTY:w.tracks.index.snapshot(chunk.getPos().toLong());
    }
    public static PlatformLodIndex.Snapshot snapshot(ChunkAccess chunk){
        if(chunk instanceof ImposterProtoChunk proto)chunk=proto.getWrapped();
        if(!(chunk instanceof LevelChunk loaded))return PlatformLodIndex.Snapshot.EMPTY;
        var world=WORLDS.get(loaded.getLevel());
        return world==null?PlatformLodIndex.Snapshot.EMPTY:world.lod.snapshot(chunk.getPos().toLong());
    }
    public static void node(PlatformBlockEntity be){
        var level=be.getLevel();if(level==null||be.isRemoved()||!enabled())return;
        var pos=be.getBlockPos();var world=WORLDS.computeIfAbsent(level,k->new World());
        var node=new Node(be.axis(),be.getState().isEmpty()?new net.minecraft.world.phys.Vec3(0,1,0):be.getShape().getNormal(),
            com.omiyaplus.railx.offset.FlexiTrackOffset.visual(be),material(be.getBlockState().getValue(PlatformBlock.STYLE)));
        if(node.equals(world.nodes.get(pos))){world.pendingNodes.remove(pos);return;}
        world.pendingNodes.put(pos,node);
    }
    private static List<net.minecraft.world.phys.AABB> nodeBoxes(BlockPos pos,Node node){
        var frame=PlatformFrame.of(node.axis,node.normal);
        var center=net.minecraft.world.phys.Vec3.atBottomCenterOf(pos).add(node.offset);
        net.minecraft.world.phys.AABB bounds=null;
        for(double x:new double[]{-1,1})for(double z:new double[]{-.5,.5})for(double y:new double[]{PlatformGeometry.BOTTOM,PlatformGeometry.TOP}){
            var p=center.add(frame.transform(x,y,z));var point=new net.minecraft.world.phys.AABB(p,p);bounds=bounds==null?point:bounds.minmax(point);
        }
        var boxes=new ArrayList<net.minecraft.world.phys.AABB>();
        for(int x=(int)Math.ceil(bounds.minX-.5);x<bounds.maxX-.5;x++)
            for(int y=(int)Math.ceil(bounds.minY-.5);y<bounds.maxY-.5;y++)
                for(int z=(int)Math.ceil(bounds.minZ-.5);z<bounds.maxZ-.5;z++){
                    var delta=new net.minecraft.world.phys.Vec3(x+.5,y+.5,z+.5).subtract(center);
                    double side=delta.dot(frame.right()),up=delta.dot(frame.up()),along=delta.dot(frame.forward());
                    if(side>=-1&&side<1&&up>=PlatformGeometry.BOTTOM&&up<PlatformGeometry.TOP&&along>=-.5&&along<.5)
                        boxes.add(new net.minecraft.world.phys.AABB(x,y,z,x+1,y+1,z+1));
                }
        return boxes;
    }
    public static void remove(Level level,BlockPos pos){var w=WORLDS.get(level);if(w!=null){w.lod.remove(pos);w.nodes.remove(pos);w.pendingNodes.remove(pos);}}
    @SubscribeEvent public static void loaded(ChunkEvent.Load e){
        if(!enabled()||!(e.getChunk() instanceof LevelChunk chunk))return;
        var existing=WORLDS.computeIfAbsent(chunk.getLevel(), k->new World());
        existing.tracks.loadedChunk(chunk);
        if(existing!=null)for(var pos:new ArrayList<>(existing.nodes.keySet()))
            if((pos.getX()>>4)==chunk.getPos().x&&(pos.getZ()>>4)==chunk.getPos().z
                &&!(chunk.getBlockState(pos).getBlock() instanceof PlatformBlock))remove(chunk.getLevel(),pos);
        for(var be:chunk.getBlockEntities().values())if(be instanceof PlatformBlockEntity platform)node(platform);
        // Revisit cached remote spans when their endpoint-free chunks enter vanilla range.
        var w=WORLDS.get(chunk.getLevel());
        if(w!=null && (!w.lod.snapshot(chunk.getPos().toLong()).cells().isEmpty() || !w.tracks.index.snapshot(chunk.getPos().toLong()).cells().isEmpty())) CopycatLodRefresh.changed(chunk);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){WORLDS.remove(e.getLevel());}
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){if(enabled())refresh(e.getLevel());}
    public static void refresh(Level level){
        PlatformIndex index;long revision;
        if(level instanceof ServerLevel server){var data=PlatformData.get(server);index=data.index;revision=data.revision();}
        else{index=PlatformClientState.get(level.dimension().location().toString());revision=0;}
        var w=WORLDS.computeIfAbsent(level,k->new World());
        int budget=16;
        for(var it=w.pendingNodes.entrySet().iterator();it.hasNext()&&budget-->0;){
            var entry=it.next();var pos=entry.getKey();var node=entry.getValue();
            w.lod.put(pos,nodeBoxes(pos,node),node.material,level.getMinBuildHeight(),level.getMaxBuildHeight());
            w.nodes.put(pos,node);it.remove();
        }
        if(index!=w.source||revision!=w.revision){
            Set<UUID> keep=new HashSet<>();
            if(index!=null)for(var g:index.geometries()){
                keep.add(g.curve.id());
                if(w.curves.get(g.curve.id())!=g){
                    w.lod.put(g.curve.id(),g.boxes(),material(g.curve.style()),level.getMinBuildHeight(),level.getMaxBuildHeight());
                    w.curves.put(g.curve.id(),g);
                }
            }
            for(var id:new ArrayList<>(w.curves.keySet()))if(!keep.contains(id)){w.lod.remove(id);w.curves.remove(id);}
            w.source=index;w.revision=revision;
        }
        Set<Long> changed=new HashSet<>(w.lod.publish());
        changed.addAll(w.tracks.update(level));
        for(long key:changed){
            var chunk=level.getChunkSource().getChunkNow(ChunkPos.getX(key),ChunkPos.getZ(key));
            if(chunk!=null)CopycatLodRefresh.changed(chunk);
        }
    }
}
