package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.*;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.createmod.catnip.data.Couple;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;
import java.util.*;

@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class DoorClientChecks {
    static int ticks,startup;static boolean started,done;static long initialUploads;
    static String imported,audioHash;static boolean downloaded,downloadStarted,applied;static int receivedFragments;
    static long editorUploads;static net.minecraft.nbt.CompoundTag beforePreview;
    static BlockPos A=new BlockPos(100,220,0),B=new BlockPos(100,220,48),C=new BlockPos(112,220,0),D=new BlockPos(152,220,40);
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        if(Boolean.getBoolean("omiya.doorLightingCheck")||Boolean.getBoolean("omiya.doorLeafCheck")||Boolean.getBoolean("omiya.doorMaterialCheck")||Boolean.getBoolean("omiya.doorShadingCheck"))return;
        var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.player==null||mc.level==null||mc.getSingleplayerServer()==null){if(++startup>2000){System.out.println("OMIYA_DOOR_CLIENT_FAIL: startup timeout");mc.stop();}return;}
        if(done)return;
        try{
            if(!started){
                started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=false;mc.options.bobView().set(false);mc.options.renderDistance().set(10);
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                if(mc.options.mipmapLevels().get()!=4)throw new AssertionError("mipmap test needs level 4");
                mc.options.guiScale().set(3);mc.resizeDisplay();mc.setScreen(null);DoorClientAssets.initialize();
                mc.getSingleplayerServer().execute(()->setup(mc));
            }
            ticks++;mc.player.setDeltaMovement(Vec3.ZERO);
            if(ticks<200){mc.player.setPos(109,225,16);mc.player.setYRot(90);mc.player.setXRot(18);}
            else if(ticks<270){mc.player.setPos(128,234,15);mc.player.setYRot(-28);mc.player.setXRot(24);}
            else if(ticks<335){mc.player.setPos(103,222,6);mc.player.setYRot(10);mc.player.setXRot(18);}
            else if(!downloaded){mc.player.setPos(102,221,0);mc.player.setYRot(10);mc.player.setXRot(18);}
            else if(ticks<490){mc.player.setPos(109,225,16);mc.player.setYRot(90);mc.player.setXRot(18);}
            else if(ticks<505){mc.player.setPos(102,221,0);mc.player.setYRot(10);mc.player.setXRot(18);}
            else if(ticks<575){mc.player.setPos(106,225,14);mc.player.setYRot(90);mc.player.setXRot(28);}
            else {mc.player.setPos(108,224,28);mc.player.setYRot(125);mc.player.setXRot(20);}
            mc.player.yRotO=mc.player.getYRot();mc.player.xRotO=mc.player.getXRot();
            if(ticks==150){
                if(DoorClientState.GROUPS.size()<2)throw new AssertionError("door groups did not sync");
                if(DoorRenderer.uploads<2)throw new AssertionError("door VBOs missing");
                capture("closed");initialUploads=DoorRenderer.uploads;
                mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();l.setBlockAndUpdate(A.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());DoorServer.signal(l);});
            }
            if(ticks==190){capture("open");if(DoorRenderer.uploads!=initialUploads)throw new AssertionError("animation rebuilt geometry");}
            if(ticks==240)capture("curve");
            if(ticks==275){mc.getSingleplayerServer().execute(()->{
                var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(PlatformContent.ITEM.get()));});}
            if(ticks==310)capture("hand");
            if(ticks==315)mc.setScreen(new DoorScreen(A));
            if(ticks==330){capture("editor");mc.setScreen(null);}
            if(ticks==340)mc.getSingleplayerServer().execute(()->{
                var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();p.teleportTo(102,221,0);p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(PlatformContent.SCREEN_DOOR_ITEM.get()));});
            if(ticks==350){
                byte[] source=java.nio.file.Files.readAllBytes(java.nio.file.Path.of(System.getProperty("omiya.doorMeshFixture")));
                var model=com.google.gson.JsonParser.parseString(new String(source,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                model.addProperty("smoke_import",UUID.randomUUID().toString());var path=java.nio.file.Path.of("door-import-check.bbmodel");java.nio.file.Files.writeString(path,model.toString());
                DoorClientAssets.importFile(A,path,false,hash->{imported=hash;System.out.println("DOOR_MODEL_UPLOAD_ACK: "+hash);});
                try(var stream=com.simibubi.create.Create.class.getResourceAsStream("/assets/create/sounds/desk_bell.ogg")){
                    var sound=java.nio.file.Path.of("door-import-check.ogg");java.nio.file.Files.write(sound,stream.readAllBytes());
                    DoorClientAssets.importFile(A,sound,true,hash->{audioHash=hash;System.out.println("DOOR_AUDIO_UPLOAD_ACK: "+hash);});
                }
            }
            if(ticks>360&&!applied&&imported!=null&&audioHash!=null){
                var group=DoorClientState.GROUPS.values().stream().filter(g->g.root.equals(A)).findFirst().orElseThrow();
                var config=new DoorConfig(6,.72,0,3,0,false,2,"builtin:end",imported,audioHash,audioHash);
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new DoorPackets.Edit(A,5,group.revision,config.save()));applied=true;
            }
            if(ticks>380&&applied&&!downloadStarted&&DoorClientState.GROUPS.values().stream().anyMatch(g->g.config.middleModel().equals(imported))){
                var models=DoorAssets.class.getDeclaredField("MODELS");models.setAccessible(true);((Map<?,?>)models.get(null)).remove(imported);
                java.nio.file.Files.deleteIfExists(DoorClientAssets.root().resolve(imported+".bin"));
                // Force the real missing-resource packet path, including disk revalidation after download.
                var valid=DoorAssets.class.getDeclaredField("VALIDATED");valid.setAccessible(true);((Set<String>)valid.get(null)).removeIf(k->k.startsWith(DoorClientAssets.root().toAbsolutePath().normalize().toString())&&k.contains(imported));
                var receiver=DoorTransfer.clientReceiver;DoorTransfer.clientReceiver=p->{if(p.action()==1&&p.hash().equals(imported))receivedFragments++;receiver.accept(p);};
                var group=DoorClientState.GROUPS.values().stream().filter(g->g.root.equals(A)).findFirst().orElseThrow();
                DoorClientState.COLLISION_MODELS.put(imported,DoorModel.fromProxy(DoorAssets.model("builtin:middle").collisionProxy()));
                DoorRenderer.clear();capture("loading");DoorClientAssets.need(imported,false);downloadStarted=true;
                mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();l.setBlockAndUpdate(A.below(),Blocks.STONE.defaultBlockState());DoorServer.signal(l);});
            }
            if(ticks>430&&!downloaded&&downloadStarted&&receivedFragments>0&&DoorAssets.model(imported)!=null){
                if(!java.nio.file.Files.isRegularFile(DoorClientAssets.root().resolve(imported+".bin")))throw new AssertionError("download not cached");
                var serverRoot=DoorServer.assets(mc.getSingleplayerServer().overworld());
                if(!DoorAssets.validated(serverRoot,imported,false)||!DoorAssets.validated(serverRoot,audioHash,true))throw new AssertionError("server did not validate assets");
                if(DoorAssets.model(imported).meshes.size()!=26)throw new AssertionError("generic mesh import not retained");
                downloaded=true;capture("imported");
            }
            if(ticks==440&&downloaded){capture("mesh-closed");mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();l.setBlockAndUpdate(A.below(),Blocks.REDSTONE_BLOCK.defaultBlockState());DoorServer.signal(l);});}
            if(ticks==480&&downloaded){
                var cache=DoorRenderer.class.getDeclaredField("CACHE");cache.setAccessible(true);if(!((Map<?,?>)cache.get(null)).containsKey(imported))throw new AssertionError("mesh VBO not rendered");
                capture("mesh-open");
            }
            if(ticks==490)mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();p.teleportTo(102,221,0);});
            if(ticks==500){mc.setScreen(new DoorScreen(A));editorUploads=DoorRenderer.uploads;
                beforePreview=DoorClientState.GROUPS.values().stream().filter(g->g.root.equals(A)).findFirst().orElseThrow().save();}
            if(ticks==530){
                if(DoorPreview.instances().isEmpty())throw new AssertionError("automatic editor preview missing");
                capture("editor-loop");DoorPreview.playback(0);
            }
            if(ticks==550){capture("editor-closed");
                var screen=(DoorScreen)mc.screen;mc.setWindowActive(true);screen.setFocused(null);
                screen.keyPressed(GLFW.GLFW_KEY_W,0,0);var input=new net.minecraft.client.player.Input();
                DoorScreen.Open.movement(new MovementInputUpdateEvent(mc.player,input));
                if(input.forwardImpulse!=1)throw new AssertionError("editor WASD was blocked");screen.keyReleased(GLFW.GLFW_KEY_W,0,0);
                var field=(net.minecraft.client.gui.components.EditBox)screen.children().stream().filter(c->c instanceof net.minecraft.client.gui.components.EditBox).findFirst().orElseThrow();
                screen.setFocused(field);screen.keyPressed(GLFW.GLFW_KEY_W,0,0);DoorScreen.Open.movement(new MovementInputUpdateEvent(mc.player,input));
                if(input.forwardImpulse!=0)throw new AssertionError("typing moved player");screen.setFocused(null);
                float yaw=mc.player.getYRot();screen.mouseClicked(screen.width/2d,screen.height/2d,1);screen.mouseDragged(screen.width/2d+20,screen.height/2d,1,20,0);screen.mouseReleased(screen.width/2d+20,screen.height/2d,1);
                if(mc.player.getYRot()==yaw)throw new AssertionError("editor mouse look blocked");DoorPreview.playback(1);
                System.out.println("OMIYA_EDITOR_INPUT_PASS: movement, typing isolation, right-drag look");
            }
            if(ticks==570){capture("editor-open");
                if(!beforePreview.equals(DoorClientState.GROUPS.values().stream().filter(g->g.root.equals(A)).findFirst().orElseThrow().save()))throw new AssertionError("preview changed real doors");
                if(DoorRenderer.uploads!=editorUploads)throw new AssertionError("preview animation rebuilt VBOs");
            }
            if(ticks==610)capture("editor-second-view");
            if(ticks==620){
                var screen=(DoorScreen)mc.screen;
                var values=DoorScreen.class.getDeclaredField("values");values.setAccessible(true);
                ((List<net.minecraft.client.gui.components.EditBox>)values.get(screen)).get(1).setValue("0.350");
                var assets=DoorScreen.class.getDeclaredField("resourceIds");assets.setAccessible(true);((String[])assets.get(screen))[2]="f".repeat(64);
                var save=DoorScreen.class.getDeclaredMethod("save",int.class);save.setAccessible(true);save.invoke(screen,5);
            }
            if(ticks==645){
                if(!(mc.screen instanceof DoorScreen))throw new AssertionError("server rejection closed editor");
                var screen=(DoorScreen)mc.screen;var status=DoorScreen.class.getDeclaredField("status");status.setAccessible(true);
                if(!((String)status.get(screen)).contains("音频上传"))throw new AssertionError("server rejection not displayed: "+status.get(screen));
                var values=DoorScreen.class.getDeclaredField("values");values.setAccessible(true);
                if(!((List<net.minecraft.client.gui.components.EditBox>)values.get(screen)).get(1).getValue().equals("0.350"))throw new AssertionError("draft lost on rejection");
                capture("editor-rejected");
                var assets=DoorScreen.class.getDeclaredField("resourceIds");assets.setAccessible(true);((String[])assets.get(screen))[2]="";
                var save=DoorScreen.class.getDeclaredMethod("save",int.class);save.setAccessible(true);save.invoke(screen,5);
            }
            if(ticks==675){
                if(!(mc.screen instanceof DoorScreen))throw new AssertionError("successful save closed editor");
                var screen=(DoorScreen)mc.screen;var status=DoorScreen.class.getDeclaredField("status");status.setAccessible(true);
                if(!((String)status.get(screen)).startsWith("已完成："))throw new AssertionError("save acknowledgement missing: "+status.get(screen));
                var group=DoorClientState.GROUPS.values().stream().filter(g->g.root.equals(A)).findFirst().orElseThrow();
                if(Math.abs(group.config.lateral()-.35)>1e-6)throw new AssertionError("retry did not save preserved draft");
                capture("editor-saved");System.out.println("OMIYA_EDITOR_ACK_PASS: rejected upload preserves screen and draft, corrected retry saves, successful save retains editor");
            }
            if(ticks==685){mc.setScreen(null);if(!DoorPreview.instances().isEmpty())throw new AssertionError("preview survives editor close");done=true;
                System.out.println("OMIYA_DOOR_CLIENT_PASS: shared VBOs, closed/open, curves, hand, editor, mesh model/audio upload ACK, apply, missing asset download, animated mesh VBO, live preview, no world mutation, two camera angles, edit rejection and retry; fragments="+receivedFragments);mc.stop();}
            if(ticks>900)throw new AssertionError("asset test timed out model="+imported+" audio="+audioHash+" applied="+applied+" download="+downloadStarted+" fragments="+receivedFragments);
        }catch(Throwable failure){failure.printStackTrace();System.out.println("OMIYA_DOOR_CLIENT_FAIL");done=true;mc.stop();}
    }
    static void capture(String name)throws Exception{
        var mc=Minecraft.getInstance();try(var shot=Screenshot.takeScreenshot(mc.getMainRenderTarget())){shot.writeToFile(java.nio.file.Path.of("door-"+name+".png"));}
        System.out.println("OMIYA_DOOR_CAPTURE: "+name);
    }
    static void setup(Minecraft mc){
        try{
            var level=mc.getSingleplayerServer().overworld();level.setDayTime(6000);
            var doorData=DoorData.get(level);for(var id:new ArrayList<>(doorData.groups.keySet()))doorData.remove(id);
            level.setBlockAndUpdate(A.east(),Blocks.AIR.defaultBlockState());
            for(int x=5;x<=10;x++)for(int z=-1;z<=4;z++)level.getChunk(x,z);
            for(var pos:List.of(A,B,C,D)){level.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());level.setBlockAndUpdate(pos,PlatformContent.EDGE.get().defaultBlockState());}
            connect(level,A,B,new Vec3(0,0,1),new Vec3(0,0,-1));
            connect(level,C,D,new Vec3(0,0,1),new Vec3(-1,0,0));
            var player=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.getAbilities().flying=true;player.onUpdateAbilities();player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(PlatformContent.SCREEN_DOOR_ITEM.get()));
            player.teleportTo(102,221,0);DoorServer.edit(player,new DoorPackets.Edit(A,0,-1,DoorConfig.DEFAULT.save()));
            player.teleportTo(114,221,0);DoorServer.edit(player,new DoorPackets.Edit(C,0,-1,
                new DoorConfig(6.2,.72,0,3,0,false,2,"builtin:end","builtin:middle","","").save()));
            if(DoorData.get(level).groups.size()<2)throw new AssertionError("server placement failed");
            PlatformServer.sync(level);player.teleportTo(109,225,16);
        }catch(Throwable failure){failure.printStackTrace();System.out.println("OMIYA_DOOR_CLIENT_FAIL: server setup");}
    }
    static void connect(net.minecraft.server.level.ServerLevel level,BlockPos a,BlockPos b,Vec3 ta,Vec3 tb){
        var beA=(PlatformBlockEntity)level.getBlockEntity(a);var beB=(PlatformBlockEntity)level.getBlockEntity(b);var normal=new Vec3(0,1,0);
        beA.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(ta)),null));
        beB.updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(tb)),null));
        var curve=new BezierConnection(Couple.create(a,b),Couple.create(Vec3.atBottomCenterOf(a).add(ta.scale(.5)),Vec3.atBottomCenterOf(b).add(tb.scale(.5))),
            Couple.create(ta,tb),Couple.create(normal,normal),true,false,PlatformContent.MATERIAL);
        beA.addConnection(curve);beB.addConnection(curve.secondary());
    }
}

