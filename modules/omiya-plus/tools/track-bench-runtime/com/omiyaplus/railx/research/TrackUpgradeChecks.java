package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.omiyaplus.railx.lod.PlatformLod;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.*;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge;
import com.seibel.distanthorizons.common.util.ProxyUtil_neoforge;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import com.omiyaplus.railx.copycat.CopycatMaterialAccess;
import com.omiyaplus.railx.platform.door.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

@EventBusSubscriber(modid="omiyatrackchecks")
public final class TrackUpgradeChecks {
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    @SubscribeEvent public static void run(ServerStartedEvent event) {
        String stage=System.getProperty("omiya.trackUpgrade");
        if(stage==null)return;
        var server=event.getServer();
        try {
            var level=server.overworld();
            var a=new BlockPos(512,220,0);var b=a.south(32);
            for(var p:List.of(a,b))level.getChunkAt(p);
            var be=(PlatformBlockEntity)level.getBlockEntity(a);
            check(be!=null && be.getConnections().containsKey(b),"old connection");
            check(((PlatformBlockEntity)level.getBlockEntity(b)).getConnections().containsKey(a),"old reciprocal");
            check(Math.abs(FlexiTrackHeight.get(be)-.4)<1e-6 && Math.abs(FlexiTrackOffset.getX(be)-.6)<1e-6
                && Math.abs(FlexiTrackOffset.getZ(be)+.3)<1e-6,"old offsets");
            check(PlatformData.get(level).index.geometry(PlatformNative.id(a,b))!=null,"old cached platform");
            var chest=(net.minecraft.world.level.block.entity.ChestBlockEntity)level.getBlockEntity(a.south(20));
            check(chest.getItem(0).getCount()==3 && chest.getItem(0).is(net.minecraft.world.item.Items.DIAMOND),"old chest contents");
            boolean seed = stage.equals("seed");
            checkSavedObjects(level, a, seed);
            if (seed) {
                System.out.println("TRACK_UPGRADE_SEEDED: build14 long curve, roller and platform doors");
                return;
            }
            if (stage.equals("placement")) TrackPlacementChecks.run(level);
            if (stage.equals("roller")) RollerUpgradeChecks.run(level,a.east(36));
            var start=new BlockPos(-16,200,-32);var end=start.south(48);var mid=start.south(23);
            for(int z=-32;z<=16;z+=8)level.getChunkAt(new BlockPos(-16,200,z));
            var state=AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO).setValue(TrackBlock.HAS_BE,true);
            for(var p:List.of(start,end))level.setBlockAndUpdate(p,state);
            var curve=new BezierConnection(Couple.create(start,end),Couple.create(Vec3.atBottomCenterOf(start),Vec3.atBottomCenterOf(end)),
                Couple.create(new Vec3(0,0,1),new Vec3(0,0,-1)),Couple.create(new Vec3(0,1,0),new Vec3(0,1,0)),true,false,TrackMaterial.ANDESITE);
            var anchor=(TrackBlockEntity)level.getBlockEntity(start);
            anchor.addConnection(curve);
            ((TrackBlockEntity)level.getBlockEntity(end)).addConnection(curve.secondary());
            for(int i=0;i<12;i++)PlatformLod.refresh(level);
            var chunk=level.getChunkAt(mid);
            var dh=new ChunkWrapper_neoforge(chunk,ProxyUtil_neoforge.getLevelWrapper(level));
            var sampled=dh.getBlockState(mid.getX()&15,mid.getY(),mid.getZ()&15).getWrappedMcObject();
            var snapshot=PlatformLod.trackSnapshot(chunk);
            check(sampled==Blocks.POLISHED_ANDESITE.defaultBlockState(),"DH track sample "+sampled+" at "+mid
                +", real="+level.getBlockState(mid)+", index="+snapshot.at(mid.getX(),mid.getY(),mid.getZ())
                +", height="+snapshot.minY()+".."+snapshot.maxY()+", curve midpoint="+curve.getPosition(.5));
            check(dh.getMaxNonEmptyHeight()>=201,"DH span height");
            dh.createDhHeightMaps();
            com.seibel.distanthorizons.core.generation.DhLightingEngine.INSTANCE.lightChunk(dh,new java.util.ArrayList<>(List.of(dh)),15);
            var full=com.seibel.distanthorizons.core.dataObjects.fullData.sources.FullDataSourceV2.createFromChunk(
                ProxyUtil_neoforge.getLevelWrapper(level),dh);
            check(full!=null && !full.isEmpty,"DH full data conversion");
            boolean found=false;
            var column=full.getColumnAtRelPos(Math.floorMod(mid.getX(),64),Math.floorMod(mid.getZ(),64));
            for(long run:column) {
                int bottom=level.getMinBuildHeight()+com.seibel.distanthorizons.core.util.FullDataPointUtil.getBottomY(run);
                int height=com.seibel.distanthorizons.core.util.FullDataPointUtil.getHeight(run);
                int id=com.seibel.distanthorizons.core.util.FullDataPointUtil.getId(run);
                if(mid.getY()>=bottom && mid.getY()<bottom+height)
                    found |= full.mapping.getBlockStateWrapper(id).getWrappedMcObject()==Blocks.POLISHED_ANDESITE.defaultBlockState();
            }
            check(found,"DH full-data rail at exact column and height");
            check(level.getBlockState(mid).isAir() || level.getBlockState(mid).getBlock() instanceof FakeTrackBlock,"real world unchanged");
            anchor.removeConnection(end);
            for(int i=0;i<12;i++)PlatformLod.refresh(level);
            check(PlatformLod.trackSnapshot(chunk).at(mid.getX(),mid.getY(),mid.getZ())==null,"DH cleanup");
            System.out.println("TRACK_UPGRADE_PASS: old platform reciprocal, offsets, cache, chest, DH midpoint, height and removal");
        }catch(Throwable t){t.printStackTrace();System.out.println("TRACK_UPGRADE_FAIL");}
        finally {server.halt(false);}
    }

    private static void checkSavedObjects(ServerLevel level, BlockPos platform, boolean seed) throws Exception {
        var start = platform.east(32);
        var end = start.south(192);
        var roller = start.east(4);
        level.getChunkAt(start);
        level.getChunkAt(end);
        if (seed) {
            var flex = com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackMaterial.INSTANCE.toFlexible(AllBlocks.TRACK.get());
            for (var p : List.of(start,end)) {
                level.setBlockAndUpdate(p,flex.defaultBlockState());
                var node=(com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity)level.getBlockEntity(p);
                node.updateState(new com.lhwdev.minecraft.railx.flexiTrack.FlexiState(
                    new com.lhwdev.minecraft.railx.flexiTrack.FlexiShape.Single(com.omiyaplus.railx.placement.FinePlacement.direction(64)),null));
            }
            var curve = new BezierConnection(Couple.create(start,end),
                Couple.create(Vec3.atBottomCenterOf(start).add(0,.125,.5),Vec3.atBottomCenterOf(end).add(0,.125,-.5)),
                Couple.create(new Vec3(0,0,1),new Vec3(0,0,-1)),Couple.create(new Vec3(0,1,0),new Vec3(0,1,0)),true,false,TrackMaterial.ANDESITE);
            ((TrackBlockEntity)level.getBlockEntity(start)).addConnection(curve);
            ((TrackBlockEntity)level.getBlockEntity(end)).addConnection(curve.secondary());
            var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("railx:advanced_mechanical_roller"));
            level.setBlockAndUpdate(roller,block.defaultBlockState());
            var rollerEntity=level.getBlockEntity(roller);
            ((CopycatMaterialAccess)rollerEntity).railxOmiyaPlus$setCopycatMaterial(new ItemStack(Blocks.GOLD_BLOCK));
            rollerEntity.setChanged();
            var group=new DoorGroup(java.util.UUID.randomUUID(),platform,DoorConfig.DEFAULT);
            group.doors.addAll(DoorPaths.place(PlatformData.get(level).curves(),platform,group.config));
            group.inputs.put(platform,false);
            DoorData.get(level).put(group);
        }
        var primary=((TrackBlockEntity)level.getBlockEntity(start)).getConnections().get(end);
        var reverse=((TrackBlockEntity)level.getBlockEntity(end)).getConnections().get(start);
        check(primary!=null && reverse!=null && primary.getLength()>190,"192-block reciprocal legacy track");
        var material=((CopycatMaterialAccess)level.getBlockEntity(roller)).railxOmiyaPlus$getCopycatMaterial();
        check(material.is(Blocks.GOLD_BLOCK.asItem()) && material.getCount()==1,"legacy roller material");
        var group=DoorServer.find(DoorData.get(level),platform);
        check(group!=null && !group.doors.isEmpty(),"legacy door group");
        var records=new java.util.ArrayList<String>();
        records.add(group.id.toString());
        for(var d:group.doors) records.add(d.id+" "+d.curve+" "+d.parameter+" "+d.origin+" "+d.model+" "+d.mirrored);
        for(var c:List.of(primary,reverse)) records.add(c.starts+" "+c.axes+" "+c.normals+" "+c.isPrimary());
        var fingerprint=Path.of("build14-geometry.txt");
        if(seed) Files.write(fingerprint,records);
        else check(records.equals(Files.readAllLines(fingerprint)),"saved door IDs, models, poses and long track controls");
        System.out.println("TRACK_UPGRADE_OBJECTS doors="+group.doors.size()+" long="+primary.getLength()+" roller="+material);
    }
}
