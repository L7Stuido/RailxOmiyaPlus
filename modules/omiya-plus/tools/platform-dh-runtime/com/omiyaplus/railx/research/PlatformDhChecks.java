package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.lod.*;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.seibel.distanthorizons.common.util.ProxyUtil_neoforge;
import com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge;
import com.seibel.distanthorizons.common.wrappers.misc.MutableBlockPosWrapper_neoforge;
import com.seibel.distanthorizons.core.dataObjects.fullData.FullDataPointIdMap;
import com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2;
import com.seibel.distanthorizons.core.util.objects.dataStreams.*;
import com.seibel.distanthorizons.api.enums.config.EDhApiDataCompressionMode;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@EventBusSubscriber(modid="railxomiyaplus")
public final class PlatformDhChecks {
    static int checks;
    static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    @SubscribeEvent public static void run(ServerStartedEvent event){
        if(!event.getServer().isDedicatedServer())return;
        try{
            var level=event.getServer().overworld();var data=PlatformData.get(level);
            for(var c:new ArrayList<>(data.curves()))data.remove(c.id());
            var chunk=level.getChunk(-2,-1);var wrappedLevel=ProxyUtil_neoforge.getLevelWrapper(level);
            var curve=new PlatformCurve(UUID.randomUUID(),new BlockPos(-31,220,-32),new BlockPos(-31,220,32),Direction.SOUTH,Direction.SOUTH,0,0);
            var point=new BlockPos(-31,220,-1);level.setBlockAndUpdate(point,Blocks.AIR.defaultBlockState());
            data.put(curve);PlatformLod.refresh(level);
            var wrapper=new ChunkWrapper_neoforge(chunk,wrappedLevel);var mutable=new MutableBlockPosWrapper_neoforge();
            var mat=PlatformLod.material(0);var block=wrapper.getBlockState(1,220,15);
            require(block.getWrappedMcObject()==mat,"negative chunk endpoint-free curve sampled as platform");
            require(wrapper.getBlockState(1,220,15,mutable,BlockStateWrapper_neoforge.AIR).getWrappedMcObject()==mat,"guess overload returns platform");
            require(wrapper.getBlockState(1,221,15).isAir(),"1 cm lift does not add a third LOD layer");
            require(wrapper.getBlockState(1,219,15).getWrappedMcObject()==mat,"lower deck wall is represented");
            require(wrapper.getBlockState(5,220,15).isAir(),"nearby empty space preserved");
            require(wrapper.getMaxNonEmptyHeight()>=221,"span above vanilla height included");
            require(wrapper.getSolidHeightMapValue(1,15)>=220&&wrapper.getLightBlockingHeightMapValue(1,15)>=220,"both height maps include virtual deck");
            require(new ChunkWrapper_neoforge(new ImposterProtoChunk(chunk,false),wrappedLevel).getBlockState(1,220,15).getWrappedMcObject()==mat,"imposter chunk uses platform snapshot");
            require(block.isSolid()&&!block.isAir()&&block.getOpacity()>0,"DH material is opaque and solid");
            require(BlockStateWrapper_neoforge.deserialize(block.getSerialString(),wrappedLevel).getWrappedMcObject()==mat,"platform palette round trip");
            require(CompletableFuture.supplyAsync(()->{
                for(int i=0;i<20000;i++)if(wrapper.getBlockState(1,220,15).getWrappedMcObject()!=mat)return false;return true;
            }).join(),"background worker uses immutable snapshot");
            require(level.getBlockState(point).isAir(),"no fake blocks written into world");
            wrapper.createDhHeightMaps();
            com.seibel.distanthorizons.core.generation.DhLightingEngine.INSTANCE.lightChunk(wrapper,new ArrayList<>(List.of(wrapper)),15);
            var full=FullDataSourceV2.createFromChunk(wrappedLevel,wrapper);
            require(full!=null&&!full.isEmpty,"real DH lighting and full data conversion");
            var bytes=new ByteArrayList();
            try(var out=DhDataOutputStream.create(EDhApiDataCompressionMode.UNCOMPRESSED,bytes)){full.mapping.serialize(out);}
            var restored=new FullDataPointIdMap(full.getPos());
            try(var in=DhDataInputStream.create(bytes,EDhApiDataCompressionMode.UNCOMPRESSED,null)){FullDataPointIdMap.deserialize(restored,in,full.getPos(),wrappedLevel);}
            boolean found=false;for(int i=0;i<restored.size();i++)found|=restored.getBlockStateWrapper(i).getWrappedMcObject()==mat;
            require(found,"platform material persists in DH full-data palette");
            data.put(curve.withStyle(1));PlatformLod.refresh(level);
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(1,220,15).getWrappedMcObject()==PlatformLod.material(1),"style edit changes fresh LOD snapshot");
            require(wrapper.getBlockState(1,220,15).getWrappedMcObject()==mat,"in-flight snapshot remains consistent after edit");
            data.remove(curve.id());PlatformLod.refresh(level);
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(1,220,15).isAir(),"removed curve leaves no ghost LOD");
            var pos=new BlockPos(-27,220,-8);level.setBlockAndUpdate(pos,PlatformContent.EDGE.get().defaultBlockState());
            var be=(PlatformBlockEntity)level.getBlockEntity(pos);PlatformLod.node(be);PlatformLod.refresh(level);
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(5,220,8).getWrappedMcObject()==mat,"isolated node sampled");
            FlexiTrackHeight.setAndRebuild(be,.7);PlatformLod.refresh(level);
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(5,221,8).getWrappedMcObject()==mat,"node height adjustment moves LOD");
            com.omiyaplus.railx.offset.FlexiTrackOffset.setZAndRebuild(be,1);PlatformLod.refresh(level);
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(5,221,9).getWrappedMcObject()==mat,"node Z offset moves LOD");
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(5,220,8).isAir(),"offset does not retain phantom at source block");
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());PlatformLod.refresh(level);
            require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(5,221,8).isAir(),"removed node clears displaced cells");
            var index=new PlatformLodIndex();var box=new AABB(-32,219,-2,-30,221.01,0);
            index.put("one",List.of(box),mat,-64,320);index.put("two",List.of(box),mat,-64,320);index.publish();
            index.remove("one");index.publish();require(index.snapshot(chunk.getPos().toLong()).at(-31,220,-1)==mat,"overlapping decks survive single-owner removal");
            index.remove("two");index.publish();require(index.snapshot(chunk.getPos().toLong()).cells().isEmpty(),"last owner removal clears chunk snapshot");
            if(net.neoforged.fml.ModList.get().isLoaded("copycats")){
                var panel=pos.west();level.setBlockAndUpdate(panel,com.simibubi.create.AllBlocks.COPYCAT_PANEL.getDefaultState());
                ((com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity)level.getBlockEntity(panel)).setMaterial(Blocks.GOLD_BLOCK.defaultBlockState());
                require(new ChunkWrapper_neoforge(chunk,wrappedLevel).getBlockState(4,220,8).getWrappedMcObject()==Blocks.GOLD_BLOCK.defaultBlockState(),"platform and Copycat sampling mixins compose");
                level.setBlockAndUpdate(panel,Blocks.AIR.defaultBlockState());
            }
            var bridge=Class.forName("com.omiyaplus.railx.lod.CopycatLodRefresh$Bridge");
            var refresh=bridge.getDeclaredMethod("refresh",net.minecraft.world.level.Level.class,net.minecraft.world.level.chunk.LevelChunk.class);refresh.setAccessible(true);refresh.invoke(null,level,chunk);
            var failed=bridge.getDeclaredField("failed");failed.setAccessible(true);require(!failed.getBoolean(null),"DH refresh bridge available without Copycats");
            System.out.println("OMIYA_PLATFORM_DH_PASS: "+checks+" checks; nodes, spans, heightmaps, background sampling, persistence, updates and removal");
        }catch(Throwable failure){failure.printStackTrace();System.out.println("OMIYA_PLATFORM_DH_FAIL");}
        finally{event.getServer().halt(false);}
    }
}
