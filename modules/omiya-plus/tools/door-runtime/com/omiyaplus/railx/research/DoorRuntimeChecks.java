package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus")
public final class DoorRuntimeChecks {
    static int tick,checks;static ServerLevel level;static DoorGroup group;static ArmorStand obstacle;
    static BlockPos A=new BlockPos(0,220,0),B=new BlockPos(0,220,24),C=new BlockPos(0,220,48);
    static void check(boolean test,String message){if(!test)throw new AssertionError(message);checks++;}
    static void power(boolean value){level.setBlockAndUpdate(A.east(),value?Blocks.REDSTONE_BLOCK.defaultBlockState():Blocks.AIR.defaultBlockState());DoorServer.signal(level);}
    @SubscribeEvent public static void start(ServerStartedEvent event){
        level=event.getServer().overworld();
        try{
            for(int x=-2;x<3;x++)for(int z=-2;z<5;z++)level.getChunk(x,z);
            placementChecks();
            level.setBlockAndUpdate(A.east(),Blocks.AIR.defaultBlockState());level.setBlockAndUpdate(C.east(),Blocks.AIR.defaultBlockState());
            for(var p:List.of(A,B,C)){level.setBlockAndUpdate(p.below(),Blocks.STONE.defaultBlockState());level.setBlockAndUpdate(p,PlatformContent.EDGE.get().defaultBlockState());}
            var pd=PlatformData.get(level);
            for(var id:new ArrayList<>(DoorData.get(level).groups.keySet()))DoorData.get(level).remove(id);
            try(var audio=com.simibubi.create.Create.class.getResourceAsStream("/assets/create/sounds/desk_bell.ogg")){DoorAssets.validateSound(audio.readAllBytes());checks++;}
            connect(A,B);connect(B,C);PlatformServer.sync(level);
            var player=net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
            player.setPos(2,221,0);player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(PlatformContent.SCREEN_DOOR_ITEM.get()));
            DoorServer.edit(player,new DoorPackets.Edit(A,0,-1,DoorConfig.DEFAULT.save()));
            group=DoorServer.find(DoorData.get(level),A);check(group!=null,"tool created a group");check(group.doors.size()==8,"8 units across two segments");
            check(group.inputs.size()==3,"all real platform nodes are inputs");
            player.setPos(40,221,0);check(!DoorServer.mayEdit(player,A),"no remote editor without opening nearby");
            DoorServer.edit(player,new DoorPackets.Edit(A,6,-1,new net.minecraft.nbt.CompoundTag()));
            check(!DoorServer.mayEdit(player,A),"remote session creation refused");player.setPos(2,221,0);
            DoorServer.edit(player,new DoorPackets.Edit(A,6,-1,new net.minecraft.nbt.CompoundTag()));
            player.setPos(40,221,0);check(DoorServer.mayEdit(player,A),"walking away keeps the opened editor usable");
            check(!DoorServer.mayEdit(player,C),"session does not authorize another node");
            player.setPos(160,221,0);check(!DoorServer.mayEdit(player,A),"editor has bounded inspection range");
            player.setPos(40,221,0);DoorServer.edit(player,new DoorPackets.Edit(A,7,-1,new net.minecraft.nbt.CompoundTag()));
            check(!DoorServer.mayEdit(player,A),"closing revokes editor session");player.setPos(2,221,0);
            var inside=BlockPos.containing(group.doors.getFirst().origin.add(0,1,0));
            level.setBlockAndUpdate(inside,Blocks.STONE.defaultBlockState());
            var packed=new DoorConfig(4.2,.72,0,3,0,false,2,"builtin:end","builtin:middle","","");
            var overlap=new DoorGroup(UUID.randomUUID(),A,packed);
            overlap.doors.addAll(DoorPaths.place(pd.curves(),A,packed));
            check(overlap.doors.size()>group.doors.size(),"spacing smaller than model width allowed");
            DoorServer.validatePlacement(level,DoorData.get(level),overlap,null,player);checks++;
            DoorServer.edit(player,new DoorPackets.Edit(A,0,group.revision,packed.save()));
            group=DoorServer.find(DoorData.get(level),A);
            check(group.config.spacing()==4.2,"actual server edit permits overlapping models and terrain");
            check(level.getBlockState(inside).is(Blocks.STONE),"overlap placement preserves existing block");
            DoorServer.edit(player,new DoorPackets.Edit(A,0,group.revision,DoorConfig.DEFAULT.save()));
            group=DoorServer.find(DoorData.get(level),A);check(group.doors.size()==8,"normal layout restored");
            level.setBlockAndUpdate(inside,Blocks.AIR.defaultBlockState());
            var d=group.doors.getFirst();var position=d.world(new Vec3(-1.8,.2,0));var query=new AABB(position.add(-.1,0,-.1),position.add(.1,.5,.1));
            check(level.getBlockCollisions(null,query).iterator().hasNext(),"cross-block door collision injected");
            power(true);
        }catch(Throwable e){fail(e);}
    }
    static void placementChecks(){
        var player=net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.getAbilities().instabuild=true;
        for(int i=0;i<8;i++){
            var pos=new BlockPos(16,220,i*4);level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
            var stack=new ItemStack(PlatformContent.ITEM.get());player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);
            player.setPos(19,221,i*4);player.setYRot(i*45);player.setXRot(0);
            var hit=new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0,.5,0),Direction.UP,pos.below(),false);
            var context=new net.minecraft.world.item.context.UseOnContext(player,net.minecraft.world.InteractionHand.MAIN_HAND,hit);
            check(PlatformContent.ITEM.get().useOn(context).consumesAction(),"actual item placement "+i);
            var be=(PlatformBlockEntity)level.getBlockEntity(pos);check(be!=null,"placed station node "+i);
            check(!(be.getShape().getAxis1() instanceof com.lhwdev.minecraft.railx.flexiTrack.FlexiDirection.KnownCreate),"persistable coarse heading "+i);
            check(be.getUpdatePacket()!=null,"client update serializes "+i);
            var saved=be.saveWithoutMetadata(level.registryAccess());
            var restored=new PlatformBlockEntity(pos,be.getBlockState());restored.loadWithComponents(saved,level.registryAccess());
            check(restored.getShape().getAxis1().getTangent().distanceToSqr(be.getShape().getAxis1().getTangent())<1e-12,"save roundtrip "+i);
            if(i==0){
                var bad=com.lhwdev.minecraft.railx.flexiTrack.FlexiDirection.KnownCreate.Companion.roundFrom(new Vec3(1,0,0));
                be.updateState(new com.lhwdev.minecraft.railx.flexiTrack.FlexiState(new com.lhwdev.minecraft.railx.flexiTrack.FlexiShape.Single(bad),null));
                boolean failed=false;try{be.getUpdatePacket();}catch(IllegalStateException expected){failed=expected.getMessage().contains("not meant to be written");}
                check(failed,"reproduced original KnownCreate serialization crash");
                be.updateState(new com.lhwdev.minecraft.railx.flexiTrack.FlexiState(new com.lhwdev.minecraft.railx.flexiTrack.FlexiShape.Single(bad.getKnown()),null));
            }
            level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
        }
        System.out.println("OMIYA_PLATFORM_PLACEMENT_V24_PASS: 8 headings, update packets, disk NBT, original crash reproduced");
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event){
        if(level==null||group==null)return;
        try{
            tick++;
            if(tick==32){System.out.println("DOOR_DIAGNOSTIC power="+group.powered+" suspended="+group.suspended+" inputs="+group.inputs+" phases="+group.doors.stream().map(d->d.motion.phase).toList());check(group.doors.stream().allMatch(d->d.motion.phase==1),"redstone opens entire station");
                var first=group.doors.getFirst();Vec3 p=first.world(new Vec3(-1.8,.03,0));
                obstacle=new ArmorStand(level,p.x,p.y,p.z);obstacle.setNoGravity(true);level.addFreshEntity(obstacle);power(false);
            }
            if(tick==65){
                check(group.doors.getFirst().motion.blocked,"obstructed door latched");check(group.doors.getFirst().motion.phase>0,"stops before closed");
                var parts=group.doors.getFirst().motion.parts().values();
                check(parts.stream().filter(m->m.blocked).count()==1,"only contacted leaf latches");
                check(parts.stream().filter(m->!m.blocked&&m.phase==0).count()==1,"opposite leaf closes fully");
                check(group.doors.stream().skip(1).allMatch(d->d.motion.phase==0),"other doors independently close");
                var saved=DoorData.get(level).save(new net.minecraft.nbt.CompoundTag(),level.registryAccess());
                var restored=DoorData.load(saved,level.registryAccess());check(restored.groups.get(group.id).doors.getFirst().motion.blocked,"blocked latch persisted");
                var loaded=restored.groups.get(group.id).doors.getFirst().motion;
                check(loaded.parts().values().stream().filter(m->m.blocked).count()==1,"single leaf latch persisted");
                check(loaded.parts().values().stream().filter(m->!m.blocked&&m.phase==0).count()==1,"closed sibling persisted");
                obstacle.discard();
            }
            if(tick==85){check(group.doors.getFirst().motion.blocked,"removing entity does not reset latch");power(true);}
            if(tick==115){check(group.doors.stream().allMatch(d->d.motion.phase==1),"new rising edge resets and reopens");power(false);}
            if(tick==145){
                check(group.doors.stream().allMatch(d->d.motion.phase==0&&!d.motion.blocked),"reclosing succeeds after reset");
                level.setBlockAndUpdate(C.east(),Blocks.REDSTONE_BLOCK.defaultBlockState());DoorServer.signal(level);
            }
            if(tick==175){
                check(group.doors.stream().allMatch(d->d.motion.phase==1),"remote platform node drives group");
                power(true);level.setBlockAndUpdate(C.east(),Blocks.AIR.defaultBlockState());DoorServer.signal(level);
            }
            if(tick==180)check(group.powered,"multiple inputs OR");
            if(tick==185){
                var config=new DoorConfig(6,.3,0,3,0,true,3,"builtin:end","builtin:middle","","");
                var player=net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);player.setPos(2,221,0);
                var ids=group.doors.stream().map(d->d.id).toList();
                DoorServer.edit(player,new DoorPackets.Edit(A,5,group.revision,config.save()));
                group=DoorServer.find(DoorData.get(level),A);
                check(ids.equals(group.doors.stream().map(d->d.id).toList()),"parameter edit preserves stable anchors");
                level.setBlockAndUpdate(A,Blocks.AIR.defaultBlockState());
            }
            if(tick==195){
                check(group.doors.size()==4,"removed platform segment clears its doors");
                check(!group.root.equals(A)&&group.inputs.containsKey(B),"surviving group remains editable");
                level.setBlockAndUpdate(B,Blocks.AIR.defaultBlockState());
            }
            if(tick==205){
                check(DoorData.get(level).groups.isEmpty(),"last removed segment clears group");
                check(DoorData.get(level).index.query(new AABB(-8,220,-8,8,225,56)).isEmpty(),"no ghost door collisions");
                System.out.println("OMIYA_DOOR_RUNTIME_PASS: "+checks+" checks; redstone, OR, clamp, latch, NBT, collision, stable edits, removal, OGG");
                event.getServer().halt(false);level=null;
            }
        }catch(Throwable e){fail(e);}
    }
    static void fail(Throwable e){e.printStackTrace();System.out.println("OMIYA_DOOR_RUNTIME_FAIL");if(level!=null)level.getServer().halt(false);level=null;}
    static void connect(BlockPos a,BlockPos b){
        var up=new Vec3(0,1,0);var ta=new Vec3(0,0,1);var tb=new Vec3(0,0,-1);
        var bc=new com.simibubi.create.content.trains.track.BezierConnection(net.createmod.catnip.data.Couple.create(a,b),
            net.createmod.catnip.data.Couple.create(Vec3.atBottomCenterOf(a).add(ta.scale(.5)),Vec3.atBottomCenterOf(b).add(tb.scale(.5))),
            net.createmod.catnip.data.Couple.create(ta,tb),net.createmod.catnip.data.Couple.create(up,up),true,false,PlatformContent.MATERIAL);
        ((PlatformBlockEntity)level.getBlockEntity(a)).addConnection(bc);((PlatformBlockEntity)level.getBlockEntity(b)).addConnection(bc.secondary());
    }
}

