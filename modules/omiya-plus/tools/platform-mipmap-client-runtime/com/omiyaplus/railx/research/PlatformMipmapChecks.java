package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.data.Couple;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;

/** Fixed camera screenshots compare v24 and density-preserving sprites, using official RailX. */
@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class PlatformMipmapChecks {
    static int ticks,startup,shots;static boolean started,done;
    static final BlockPos A=new BlockPos(200,220,0),B=new BlockPos(200,220,64);
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null){if(++startup>2000){System.out.println("PLATFORM_MIPMAP_CLIENT_FAIL: startup");mc.stop();}return;}
        if(done)return;
        if(!started){
            started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.bobView().set(false);
            mc.options.renderDistance().set(10);mc.options.fov().set(70);mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);mc.setScreen(null);
            mc.getSingleplayerServer().execute(()->{
                var level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false,level.getServer());
                for(int x=11;x<=14;x++)for(int z=-1;z<=5;z++)level.getChunk(x,z);
                for(int x=195;x<=210;x++)for(int z=-6;z<=68;z++)level.setBlockAndUpdate(new BlockPos(x,218,z),Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
                connect(level,A,B,0);connect(level,A.east(7),B.east(7),1);PlatformServer.sync(level);
                var p=level.getServer().getPlayerList().getPlayers().getFirst();p.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);p.teleportTo(204,222,-3);
            });
        }
        ticks++;mc.player.setDeltaMovement(Vec3.ZERO);
        if(ticks<180){mc.player.setPos(204,222,-3);mc.player.setYRot(25);mc.player.setXRot(10);}
        else if(ticks<220){mc.player.setPos(204,222,20);mc.player.setYRot(75);mc.player.setXRot(8);}
        else {mc.player.setPos(212,239,0);mc.player.setYRot(25);mc.player.setXRot(48);}
        mc.player.yRotO=mc.player.getYRot();mc.player.xRotO=mc.player.getXRot();
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(done||e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL||ticks<160)return;
        if(shots==1&&ticks<200||shots==2&&ticks<240)return;
        var mc=Minecraft.getInstance();
        try{
            if(mc.options.mipmapLevels().get()!=4)throw new AssertionError("mipmap option must be 4");
            var model=mc.getBlockRenderer().getBlockModel(PlatformContent.EDGE.get().defaultBlockState());
            var quads=model.getQuads(null,null,net.minecraft.util.RandomSource.create(0));
            if(quads.isEmpty())throw new AssertionError("missing model");
            if(shots==0){
                var sprite=mc.getTextureAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS)
                    .apply(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("railxomiyaplus","block/platform_slice_01"));
                System.out.println("PLATFORM_MIPMAP_SPRITE: "+sprite.contents().width()+"x"+sprite.contents().height());
            }
            String filename="platform-mip-"+System.getProperty("omiya.mipmapCapture")+"-"+shots+".png";
            try(var shot=Screenshot.takeScreenshot(mc.getMainRenderTarget())){shot.writeToFile(java.nio.file.Path.of(filename));}
            System.out.println("PLATFORM_MIPMAP_CAPTURE: "+filename);shots++;
            if(shots==3){
                done=true;System.out.println("PLATFORM_MIPMAP_CLIENT_PASS: 3 fixed views, both platform styles, mipmaps enabled");
                mc.stop();
            }
        }catch(Throwable failure){failure.printStackTrace();done=true;System.out.println("PLATFORM_MIPMAP_CLIENT_FAIL");mc.stop();}
    }
    static void connect(net.minecraft.server.level.ServerLevel level,BlockPos a,BlockPos b,int style){
        for(var p:java.util.List.of(a,b))level.setBlockAndUpdate(p,PlatformContent.EDGE.get().defaultBlockState().setValue(PlatformBlock.STYLE,style));
        var beA=(PlatformBlockEntity)level.getBlockEntity(a);var beB=(PlatformBlockEntity)level.getBlockEntity(b);
        Vec3 ta=new Vec3(0,0,1),tb=new Vec3(0,0,-1),n=new Vec3(0,1,0);
        beA.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(ta)),null));
        beB.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(tb)),null));
        var curve=new BezierConnection(Couple.create(a,b),Couple.create(Vec3.atBottomCenterOf(a).add(ta.scale(.5)),Vec3.atBottomCenterOf(b).add(tb.scale(.5))),Couple.create(ta,tb),Couple.create(n,n),true,false,PlatformContent.MATERIAL);
        beA.addConnection(curve);beB.addConnection(curve.secondary());
    }
}
