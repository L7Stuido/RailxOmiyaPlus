package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.simibubi.create.content.trains.track.*;
import net.createmod.catnip.data.Couple;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;

/** Opt-in isolated visual fixture. This package is excluded from the published jar. */
@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class PlatformClientChecks {
    private static int ticks,frames,startup;
    private static boolean started,complete;
    private static final BlockPos A=new BlockPos(0,220,0),B=new BlockPos(24,220,24),C=new BlockPos(0,220,24);
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null) {
            if(++startup%100==0)System.out.println("OMIYA_PLATFORM_CLIENT_WAIT: "+(mc.screen==null?"null":mc.screen.getClass().getName()));
            if(startup>2400){System.out.println("OMIYA_PLATFORM_CLIENT_FAIL: world not entered");mc.stop();}
            return;
        }
        if(!started) {
            started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);
            mc.options.renderDistance().set(8);mc.setScreen(null);
            mc.getSingleplayerServer().execute(()->{
                var level=mc.getSingleplayerServer().overworld();
                level.setDayTime(6000);
                for(int x=-2;x<3;x++)for(int z=-2;z<3;z++)level.getChunk(x,z);
                for(int x=-4;x<29;x++)for(int z=-4;z<29;z++)level.setBlockAndUpdate(new BlockPos(x,218,z),Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
                var block=PlatformContent.EDGE.get();level.setBlockAndUpdate(A,block.defaultBlockState());level.setBlockAndUpdate(B,block.defaultBlockState());
                var a=(PlatformBlockEntity)level.getBlockEntity(A);var b=(PlatformBlockEntity)level.getBlockEntity(B);
                Vec3 ta=new Vec3(0,0,1),tb=new Vec3(-1,0,0),normal=new Vec3(0,1,0);
                a.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(ta)),null));
                b.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(tb)),null));
                var bc=new BezierConnection(Couple.create(A,B),Couple.create(Vec3.atBottomCenterOf(A).add(ta.scale(.5)),Vec3.atBottomCenterOf(B).add(tb.scale(.5))),Couple.create(ta,tb),Couple.create(normal,normal),true,false,PlatformContent.MATERIAL);
                a.addConnection(bc);b.addConnection(bc.secondary());PlatformServer.sync(level);
                level.setBlockAndUpdate(C,block.defaultBlockState());
                ((PlatformBlockEntity)level.getBlockEntity(C)).updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(ta)),null));
                var player=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);player.teleportTo(37,244,-12);player.setYRot(46);player.setXRot(35);
            });
        }
        ticks++;mc.player.setDeltaMovement(Vec3.ZERO);
        if(ticks<180){mc.player.setPos(37,244,-12);mc.player.setYRot(46);mc.player.setXRot(35);}
        else {mc.player.setPos(32,240,-4);mc.player.setYRot(50);mc.player.setXRot(34);}
        mc.player.yRotO=mc.player.getYRot();mc.player.xRotO=mc.player.getXRot();
        if(ticks>=240) {
            var stack=new ItemStack(PlatformContent.ITEM.get(),64);mc.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);
            TrackBlockItem.select(mc.level,A,new Vec3(0,0,-1),stack);
            mc.hitResult=new BlockHitResult(Vec3.atCenterOf(C),Direction.UP,C,false);
            FlexiTrackPlacementClient.INSTANCE.clientTick(new org.spongepowered.asm.mixin.injection.callback.CallbackInfo("fixture",true));
        }
        if(ticks>300&&!complete){System.out.println("OMIYA_PLATFORM_CLIENT_FAIL: timed out");complete=true;mc.stop();}
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(complete||event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL||ticks<140)return;
        var mc=Minecraft.getInstance();
        if(frames==0||(frames==1&&ticks>=220)||(frames==2&&ticks>=270)) {
            try {
                var state=PlatformContent.EDGE.get().defaultBlockState();
                var model=mc.getBlockRenderer().getBlockModel(state);
                if(model==mc.getModelManager().getMissingModel())throw new AssertionError("missing node model");
                if(net.createmod.catnip.render.CachedBuffers.block(state).isEmpty())throw new AssertionError("empty cached node mesh");
                var index=PlatformClientState.get(mc.level.dimension().location().toString());
                if(index==null||index.geometry(PlatformNative.id(A,B))==null)throw new AssertionError("missing curve snapshot");
                var field=com.omiyaplus.railx.platform.client.PlatformRenderer.class.getDeclaredField("meshes");field.setAccessible(true);
                if(!((java.util.Map<?,?>)field.get(null)).containsKey(PlatformNative.id(A,B)))throw new AssertionError("curve VBO not uploaded");
                if(frames==2) {
                    var preview=FlexiTrackPlacementClient.INSTANCE.getLastOverlay();
                    if(preview==null||!preview.getValid()||preview.getMaterial()!=PlatformContent.MATERIAL)throw new AssertionError("native platform preview not valid");
                    if(FlexiTrackPlacementClient.INSTANCE.getHints()==null)throw new AssertionError("missing native grid hints");
                    System.out.println("OMIYA_PLATFORM_PREVIEW_PASS: native overlay and grid");
                }
                try(var shot=Screenshot.takeScreenshot(mc.getMainRenderTarget())){shot.writeToFile(java.nio.file.Path.of("platform-view-"+frames+".png"));}
                System.out.println("OMIYA_PLATFORM_CLIENT_CAPTURE: "+frames);frames++;
                if(frames==3){complete=true;System.out.println("OMIYA_PLATFORM_CLIENT_PASS: models, VBO, two camera views, native preview");mc.stop();}
            }catch(Throwable failure){failure.printStackTrace();System.out.println("OMIYA_PLATFORM_CLIENT_FAIL");complete=true;mc.stop();}
        }
    }
}
