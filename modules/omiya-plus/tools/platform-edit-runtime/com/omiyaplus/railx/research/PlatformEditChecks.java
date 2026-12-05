package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.placement.*;
import com.omiyaplus.railx.height.*;
import com.omiyaplus.railx.offset.*;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.*;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.*;

/** Opt-in official build14 server regression; never included in the published addon. */
@EventBusSubscriber(modid="railxomiyaplus")
public final class PlatformEditChecks {
    public static final BlockPos A=new BlockPos(512,220,0),B=new BlockPos(512,220,32);
    public static final BlockPos C=new BlockPos(520,220,0),D=new BlockPos(520,221,32);
    static int checks;
    static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    @SubscribeEvent public static void dedicated(ServerStartedEvent event){
        if(!event.getServer().isDedicatedServer())return;
        try{
            var level=event.getServer().overworld();
            var player=net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
            run(level,player);System.out.println("OMIYA_PLATFORM_EDIT_SERVER_PASS: "+checks+" checks");
        }catch(Throwable t){t.printStackTrace();System.out.println("OMIYA_PLATFORM_EDIT_SERVER_FAIL");}
        finally{event.getServer().halt(false);}
    }
    public static FlexiTrackRotateScrollBehaviors control(PlatformBlockEntity be){
        return be.getAllBehaviours().stream().filter(b->b instanceof FlexiTrackRotateScrollBehaviors)
            .map(b->(FlexiTrackRotateScrollBehaviors)b).findFirst().orElseThrow();
    }
    static PlatformBlockEntity node(ServerLevel level,BlockPos pos,FlexiDirection direction){
        level.setBlockAndUpdate(pos,PlatformContent.EDGE.get().defaultBlockState());
        var be=(PlatformBlockEntity)level.getBlockEntity(pos);
        be.updateState(new FlexiState(new FlexiShape.Single(direction),null));return be;
    }
    static FlexiPlacementInfo resolve(ServerLevel level,ServerPlayer player,BlockPos a,BlockPos b){
        player.setPos(b.getX()+4,b.getY()+3,b.getZ());player.setYRot(0);player.setXRot(0);
        var stack=new ItemStack(PlatformContent.ITEM.get(),64);player.setItemInHand(InteractionHand.MAIN_HAND,stack);
        TrackBlockItem.select(level,a,new Vec3(0,0,-1),stack);
        stack.set(com.lhwdev.minecraft.railx.registry.AllDataComponents.INSTANCE.getFlexiblePlacement(),true);
        var result=FlexiTrackPlacement.INSTANCE.resolveConnection(level,player,b,level.getBlockState(b),stack,new FlexiTrackPlacement.Parameter(true,true,false),null);
        require(result instanceof FlexiPlacementInfo&&result.getValid(),"native preview: "+result.getError());
        return (FlexiPlacementInfo)result;
    }
    static void commit(ServerLevel level,ServerPlayer player,FlexiPlacementInfo info){
        var result=FlexiTrackPlacement.INSTANCE.connect(info,level,player);
        require(result.getValid(),"native commit: "+result.getError());
    }
    static void aligned(ServerLevel level,PlatformBlockEntity be,BlockPos end){
        var curve=be.getConnections().get(end);var geometry=PlatformData.get(level).index.geometry(PlatformNative.id(be.getBlockPos(),end));
        require(curve!=null&&geometry!=null,"native and indexed connection retained");
        var snapshot=PlatformNative.snapshot(curve,geometry.curve.style());require(snapshot.equals(geometry.curve),"all updated controls/normals reach model and collision");
        var other=(PlatformBlockEntity)level.getBlockEntity(end);
        var reverse=other.getConnections().get(be.getBlockPos());
        require(curve.starts.getFirst().distanceTo(reverse.starts.getSecond())<1e-8&&curve.starts.getSecond().distanceTo(reverse.starts.getFirst())<1e-8,"reciprocal endpoints");
        require(curve.axes.getFirst().distanceTo(reverse.axes.getSecond())<1e-8&&curve.normals.getFirst().distanceTo(reverse.normals.getSecond())<1e-8,"reciprocal rotation");
        // Create's handle solver is slightly order-dependent; snapshots canonicalize
        // to the primary end, as production rendering/collision do.
        require(PlatformNative.snapshot(reverse,geometry.curve.style()).equals(snapshot),"both endpoints produce the same canonical deck");
        Vec3 top=geometry.point(geometry.length/2,0,PlatformGeometry.TOP);
        require(!PlatformData.get(level).index.collisions(new AABB(top.add(-.01,-.01,-.01),top.add(.01,.01,.01))).isEmpty(),"changed deck has midpoint collision");
        var tag=be.saveWithFullMetadata(level.registryAccess());var restored=new PlatformBlockEntity(be.getBlockPos(),be.getBlockState());
        restored.loadWithComponents(tag,level.registryAccess());
        require(restored.axis().distanceTo(be.axis())<1e-8&&restored.getShape().getNormal().distanceTo(be.getShape().getNormal())<1e-8,"rotation NBT");
        require(FlexiTrackOffset.visual(restored).distanceTo(FlexiTrackOffset.visual(be))<1e-8,"offset NBT");
        require(PlatformData.load(PlatformData.get(level).snapshot(),level.registryAccess()).index.geometry(geometry.curve.id()).curve.equals(geometry.curve),"saved deck reload");
    }
    public static void run(ServerLevel level,ServerPlayer player){
        for(int x=31;x<=33;x++)for(int z=-1;z<=3;z++)level.getChunk(x,z);
        player.setGameMode(GameType.CREATIVE);player.getAbilities().mayBuild=true;player.setShiftKeyDown(false);
        player.setPos(532,225,0);
        for(var pos:List.of(A,B,C,D))level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        var a=node(level,A,FinePlacement.direction(64));node(level,B,FinePlacement.direction(64));
        // Re-running this disposable fixture may leave refunded items at old nodes.
        for(var entity:level.getEntities((net.minecraft.world.entity.Entity)null,new AABB(500,210,-8,540,240,40),e->e instanceof net.minecraft.world.entity.item.ItemEntity||e instanceof net.minecraft.world.entity.decoration.ArmorStand))entity.discard();
        // Terrain and a block entity deliberately occupy the platform's actual volume.
        BlockPos stone=A.south(12),chest=A.south(20);level.setBlockAndUpdate(stone,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
        var chestBe=(net.minecraft.world.level.block.entity.ChestBlockEntity)level.getBlockEntity(chest);
        chestBe.setItem(0,new ItemStack(Items.DIAMOND,3));
        var info=resolve(level,player,A,B);
        var occupied=new PlatformGeometry(PlatformNative.snapshot(info.getCurve(),0));
        var point=occupied.point(2,0,PlatformGeometry.TOP-.1);
        var stand=new net.minecraft.world.entity.decoration.ArmorStand(level,point.x,point.y,point.z);
        require(level.addFreshEntity(stand),"real armor stand registered");
        var item=new net.minecraft.world.entity.item.ItemEntity(level,point.x,point.y,point.z,new ItemStack(Items.STICK));
        require(level.addFreshEntity(item),"real dropped item registered");
        var overlaps=level.getEntities((net.minecraft.world.entity.Entity)null,occupied.bounds,e->e.isAlive()&&!e.isSpectator()
            &&occupied.boxes().stream().anyMatch(box->box.intersects(e.getBoundingBox())));
        require(overlaps.contains(stand)&&overlaps.contains(item),"both entities trigger the former occupancy rejection: matches="+overlaps+", at="+point);
        String validation=PlatformPlacement.validate(info,level,player,true);
        require(validation==null,"overlapping stone/chest accepted on server: "+validation);
        player.getAbilities().mayBuild=false;
        require(PlatformPlacement.validate(info,level,player,true)!=null,"build permission still required");player.getAbilities().mayBuild=true;
        var border=level.getWorldBorder();double size=border.getSize(),cx=border.getCenterX(),cz=border.getCenterZ();
        border.setCenter(A.getX(),A.getZ());border.setSize(8);
        require(PlatformPlacement.validate(info,level,player,true)!=null,"world border still enforced");
        border.setCenter(cx,cz);border.setSize(size);
        commit(level,player,info);
        require(!stand.isRemoved()&&!item.isRemoved(),"placement preserves overlapping entities");
        require(level.getBlockState(stone).is(Blocks.STONE)&&level.getBlockEntity(chest)==chestBe&&chestBe.getItem(0).getCount()==3,"intersection preserves blocks and inventories");
        aligned(level,a,B);
        // Same rotation entry as ConfigureFlexiTrackRotatePacket; the official packet delegates here.
        player.setPos(A.getX()+4,A.getY()+3,A.getZ());player.setYRot(0);
        var control=control(a);require(control.isActive(),"station has native wrench controls");
        control.setServerKind(FlexiTrackRotateScrollBehaviors.Kind.Direction);
        control.setValueSettings(player,65,FlexiTrackRotateScrollBehavior.RotateStepMode.Normal);
        require(Math.abs(a.axis().dot(FineHeading.tangent(65)))>.9999999,"Direction K32.5 via native slider");aligned(level,a,B);
        control.setServerKind(FlexiTrackRotateScrollBehaviors.Kind.Gradient);
        control.setValueSettings(player,110,FlexiTrackRotateScrollBehavior.RotateStepMode.Normal);
        require(Math.abs(a.axis().y/a.axis().horizontalDistance())>.0399,"Gradient via native slider");aligned(level,a,B);
        control.setServerKind(FlexiTrackRotateScrollBehaviors.Kind.Cant);
        // Cant's range is server-configurable; use its own range when encoding the slider value.
        double maxCant=Math.min(50,com.lhwdev.minecraft.railx.RailXConfig.Server.Value.getFlexiTrak().getMaxCant().get());
        control.setValueSettings(player,(int)(7+maxCant),FlexiTrackRotateScrollBehavior.RotateStepMode.Normal);
        require(Math.abs(a.getShape().getNormal().x)>.05,"Cant via native slider");aligned(level,a,B);
        FlexiTrackHeight.setAndRebuild(a,.4);require(Math.abs(FlexiTrackHeight.get(a)-.4)<1e-8,"Height applies");aligned(level,a,B);
        FlexiTrackOffset.setXAndRebuild(a,.6);require(Math.abs(FlexiTrackOffset.getX(a)-.6)<1e-8,"Offset X applies");aligned(level,a,B);
        FlexiTrackOffset.setZAndRebuild(a,-.3);require(Math.abs(FlexiTrackOffset.getZ(a)+.3)<1e-8,"Offset Z applies");aligned(level,a,B);
        double slopeY=a.axis().y,normalY=a.getShape().getNormal().y;
        control.setServerKind(FlexiTrackRotateScrollBehaviors.Kind.Direction);
        control.setValueSettings(player,64,FlexiTrackRotateScrollBehavior.RotateStepMode.Normal);
        require(Math.abs(a.axis().y-slopeY)<1e-8&&Math.abs(a.getShape().getNormal().y-normalY)<1e-8,"exact K heading preserves gradient/cant");aligned(level,a,B);
        control.setValueSettings(player,65,FlexiTrackRotateScrollBehavior.RotateStepMode.Normal);
        require(Math.abs(a.axis().y-slopeY)<1e-8&&Math.abs(a.getShape().getNormal().y-normalY)<1e-8,"half K heading preserves gradient/cant and directed end");aligned(level,a,B);
        Vec3 tangent=new Vec3(0,1/32d,1).normalize(),normal=new Vec3(.12,1,-1/32d).normalize();
        var c=node(level,C,new FlexiDirection.Two(tangent,normal));node(level,D,new FlexiDirection.Two(tangent,normal));
        FlexiTrackHeight.setAndRebuild(c,.2);FlexiTrackOffset.setXAndRebuild(c,.25);
        var sloped=resolve(level,player,C,D);commit(level,player,sloped);aligned(level,c,D);
        var g=PlatformData.get(level).index.geometry(PlatformNative.id(C,D));
        require(Math.abs(g.curve.a().y-g.curve.b().y)>.5,"new connection accepts unequal elevations and pre-adjusted gradient/cant");
        PlatformServer.sync(level);
        System.out.println("OMIYA_PLATFORM_EDIT_FIXTURE_PASS: "+checks+" checks; terrain retained, six adjustments, sloped placement, NBT/collision");
    }
}
