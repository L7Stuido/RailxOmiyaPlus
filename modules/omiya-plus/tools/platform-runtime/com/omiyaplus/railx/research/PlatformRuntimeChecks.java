package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.placement.*;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.simibubi.create.content.trains.track.*;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus")
public final class PlatformRuntimeChecks {
    private static int checks;
    private static void require(boolean pass,String message){if(!pass)throw new AssertionError(message);checks++;}
    private static UseOnContext context(net.minecraft.server.level.ServerPlayer player,BlockPos pos) {
        return new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos).add(0,.5,0),Direction.UP,pos,false));
    }
    @SubscribeEvent public static void run(ServerStartedEvent event){
        try{
            var level=event.getServer().overworld();var block=PlatformContent.EDGE.get();var item=PlatformContent.ITEM.get();
            var a=new BlockPos(-32,220,-32);var b=new BlockPos(-32,220,0);
            for(int x=-3;x<=1;x++)for(int z=-3;z<=2;z++)level.getChunk(x,z);
            var player=net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
            var stack=new ItemStack(item,64);player.setItemInHand(InteractionHand.MAIN_HAND,stack);player.setShiftKeyDown(false);
            require(block instanceof ITrackBlock,"registered as ITrackBlock");require(item instanceof TrackBlockItem,"native TrackBlockItem");
            require(com.simibubi.create.AllTags.AllBlockTags.TRACKS.matches(stack),"Create block track tag recognized by RailX Ctrl/preview");
            require(TrackMaterial.fromItem(item)==PlatformContent.MATERIAL,"independent native track material");
            level.setBlockAndUpdate(a.below(),Blocks.STONE.defaultBlockState());
            player.setPos(a.getX()+3,a.getY()+2,a.getZ());player.setYRot(11.25f);player.setXRot(0);
            require(item.useOn(context(player,a.below())).consumesAction(),"normal item placement");
            var be=(PlatformBlockEntity)level.getBlockEntity(a);
            require(be!=null&&be.getType()==PlatformContent.BLOCK_ENTITY.get(),"own Flexi BE type");
            require(Math.abs(be.axis().dot(new Vec3(0,0,1)))>.999999,"without Ctrl snaps to 45 degrees");
            for(int i=0;i<128;i++) {
                be.updateState(new FlexiState(new FlexiShape.Single(FinePlacement.direction(i)),null));
                require(Math.abs(be.axis().dot(FineHeading.tangent(i)))>.999999999,"exact heading "+i);
                Vec3 seam=block.getCurveStart(level,a,be.getBlockState(),be.axis());
                require(Math.abs(seam.distanceTo(block.getTrackBase(level,a,be.getBlockState()))-.5)<1e-9,"node/curve seam at heading "+i);
                require(Math.abs(block.getTrackAxes(level,a,be.getBlockState()).getFirst().length()-1)<1e-9,"normalized native graph axis "+i);
                var saved=be.saveWithFullMetadata(level.registryAccess());
                var restored=new PlatformBlockEntity(a,be.getBlockState());restored.loadWithComponents(saved,level.registryAccess());
                require(restored.axis().distanceTo(be.axis())<1e-10,"NBT fine heading "+i);
            }
            be.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(new Vec3(0,0,1))),null));
            level.setBlockAndUpdate(b.below(),Blocks.STONE.defaultBlockState());
            player.setYRot(0);player.setPos(a.getX()+3,a.getY()+2,a.getZ());
            require(item.useOn(context(player,a)).consumesAction(),"native first point selection");
            stack=player.getMainHandItem();require(stack.has(com.simibubi.create.AllDataComponents.TRACK_CONNECTING_FROM),"preview uses native selection component");
            player.setPos(b.getX()+3,b.getY()+2,b.getZ());
            stack.set(com.lhwdev.minecraft.railx.registry.AllDataComponents.INSTANCE.getFlexiblePlacement(),true);
            var result=FlexiTrackPlacement.INSTANCE.resolveConnection(level,player,b,block.defaultBlockState(),stack,new FlexiTrackPlacement.Parameter(true,true,false),null);
            require(result instanceof FlexiPlacementInfo&&result.getValid(),"native preview resolver accepts platform: "+result.getError());
            var preview=(FlexiPlacementInfo)result;var expected=preview.getCurve();int required=preview.getRequiredTracks();int before=stack.getCount();
            require(item.useOn(context(player,b.below())).consumesAction(),"native second point placement");
            var other=(PlatformBlockEntity)level.getBlockEntity(b);
            require(other!=null&&be.getConnections().containsKey(b)&&other.getConnections().containsKey(a),"reciprocal native connections");
            var actual=be.getConnections().get(b);
            for(int i=0;i<=16;i++)require(actual.getPosition(i/16.0).distanceTo(expected.getPosition(i/16.0))<1e-9,"preview/placed curve "+i);
            require(before-player.getMainHandItem().getCount()==required,"native survival cost matches preview");
            var data=PlatformData.get(level);var geometry=data.index.geometry(PlatformNative.id(a,b));
            require(geometry!=null&&geometry.curve.nativeCurve(),"durable collision/model snapshot from actual track");
            for(int i=0;i<=16;i++)require(geometry.curve.position(i/16.0).distanceTo(actual.getPosition(i/16.0))<1e-9,"native mesh path "+i);
            require(!block.getConnected(level,a,be.getBlockState(),false,null).isEmpty(),"Create graph discovers platform node");
            var middle=geometry.point(geometry.length/2,0,PlatformGeometry.TOP);
            var stand=new ArmorStand(EntityType.ARMOR_STAND,level);stand.setPos(middle.x,middle.y+3,middle.z);stand.move(MoverType.SELF,new Vec3(0,-5,0));
            require(Math.abs(stand.getY()-middle.y)<1e-5&&stand.onGround(),"real entity supported at curve midpoint");
            var copied=PlatformData.load(data.snapshot(),level.registryAccess());require(copied.connected(a).contains(b),"native snapshot reload");
            long builds=data.index.builds;PlatformNative.refresh(level,be);require(builds==data.index.builds,"unchanged native connections reuse collision cache");
            int styleBefore=level.getBlockState(b).getValue(PlatformBlock.STYLE);
            player.setShiftKeyDown(true);block.onSneakWrenched(level.getBlockState(b),context(player,b));
            require(level.getBlockState(b).getValue(PlatformBlock.STYLE)==1-styleBefore,"style toggle remains available");player.setShiftKeyDown(false);
            int chosen=data.index.geometry(PlatformNative.id(a,b)).curve.style();PlatformNative.refresh(level,be);PlatformNative.refresh(level,other);
            require(data.index.geometry(PlatformNative.id(a,b)).curve.style()==chosen,"style chosen at secondary end survives native refresh");
            com.omiyaplus.railx.offset.FlexiTrackOffset.setXAndRebuild(be,.25);
            var moved=data.index.geometry(PlatformNative.id(a,b));
            require(moved.curve.position(0).distanceTo(be.getConnections().get(b).getPosition(0))<1e-8,"X/Z wrench edit updates deck controls");
            com.omiyaplus.railx.height.FlexiTrackHeight.setAndRebuild(be,.25);
            moved=data.index.geometry(PlatformNative.id(a,b));
            require(Math.abs(moved.curve.a().y-(a.getY()+.25))<1e-8,"height edit updates mesh and collision without crashing");
            var elevated=moved.point(moved.length/2,0,PlatformGeometry.TOP);
            require(!data.index.collisions(new AABB(elevated.x-.01,elevated.y-.01,elevated.z-.01,elevated.x+.01,elevated.y+.01,elevated.z+.01)).isEmpty(),"tilted deck collision follows updated elevation");
            level.setBlockAndUpdate(a,Blocks.AIR.defaultBlockState());
            require(data.index.geometry(PlatformNative.id(a,b))==null,"break removes saved native geometry");
            require(level.getBlockEntity(b)==other&&other.getConnections().isEmpty(),"last disconnection retains permanent endpoint BE");
            var c=new BlockPos(0,220,0);level.setBlockAndUpdate(c.below(),Blocks.STONE.defaultBlockState());
            player.setPos(3,222,0);player.setYRot(-12.65625f);player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(item,64));
            player.getMainHandItem().set(com.lhwdev.minecraft.railx.registry.AllDataComponents.INSTANCE.getFlexiblePlacement(),true);
            require(item.useOn(context(player,c.below())).consumesAction(),"Ctrl initial placement");
            var fine=(PlatformBlockEntity)level.getBlockEntity(c);
            require(fine.axis().distanceTo(FinePlacement.direction(player).getTangent())<1e-9,"Ctrl fine heading survives real item placement");
            require(Math.abs(fine.axis().dot(new Vec3(0,0,1)))<.999,"Ctrl is not rounded to cardinal axis");
            var legacy=new PlatformCurve(UUID.randomUUID(),new BlockPos(32,220,0),new BlockPos(32,220,32),Direction.SOUTH,Direction.SOUTH,1,31);
            data.put(legacy);var oldTag=data.snapshot();oldTag.putInt("Version",1);
            require(PlatformData.load(oldTag,level.registryAccess()).index.geometry(legacy.id()).curve.equals(legacy),"v21 geometry survives upgrade");
            var oldPos=new BlockPos(48,220,0);var oldState=block.defaultBlockState().setValue(PlatformBlock.FACING,Direction.WEST).setValue(PlatformBlock.STYLE,1);
            level.setBlockAndUpdate(oldPos,oldState);level.removeBlockEntity(oldPos);
            var migrated=(PlatformBlockEntity)level.getChunkAt(oldPos).getBlockEntity(oldPos,net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.IMMEDIATE);
            migrated.onLoad();
            require(migrated.axis().distanceTo(new Vec3(-1,0,0))<1e-9&&migrated.getBlockState().getValue(PlatformBlock.STYLE)==1,"v21 palette without BE gains exact facing and retained style");
            require(!migrated.getShape().getAxes().isEmpty(),"migrated node has a real RailX axis for selection");
            System.out.println("OMIYA_PLATFORM_V22_RUNTIME_CHECKS_PASS: "+checks+" checks");
        }catch(Throwable failure){failure.printStackTrace();System.out.println("OMIYA_PLATFORM_V22_RUNTIME_CHECKS_FAIL: after "+checks);}
        finally{event.getServer().halt(false);}
    }
}
