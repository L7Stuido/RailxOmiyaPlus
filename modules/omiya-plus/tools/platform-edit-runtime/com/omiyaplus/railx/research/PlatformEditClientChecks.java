package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.placement.FineHeading;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.omiyaplus.railx.client.FlexiWrenchExtraMode;
import com.omiyaplus.railx.network.*;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.*;
import com.simibubi.create.foundation.blockEntity.behaviour.*;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.*;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import java.nio.file.Path;
import java.util.*;

/** Real client UI / packet / resync checks in a disposable local world. */
@EventBusSubscriber(modid="railxomiyaplus",value=Dist.CLIENT)
public final class PlatformEditClientChecks {
    static boolean started,done;static volatile boolean ready,failed,serverVerified;static int ticks,startup,checks,warmup;
    static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    static final BlockPos A=PlatformEditChecks.A,B=PlatformEditChecks.B;
    static PlatformBlockEntity node(){return (PlatformBlockEntity)Minecraft.getInstance().level.getBlockEntity(A);}
    static FlexiTrackRotateScrollBehaviors control(){return PlatformEditChecks.control(node());}
    static BlockHitResult hit(){return new BlockHitResult(Vec3.atLowerCornerOf(A).add(top(node())),Direction.UP,A,false);}
    static Vec3 top(PlatformBlockEntity be){return new Vec3(.5,0,.5).add(FlexiTrackOffset.visual(be)).add(PlatformFrame.of(be.axis(),be.getShape().getNormal()).up().scale(PlatformGeometry.TOP));}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        if(done)return;var mc=Minecraft.getInstance();
        if(!started&&mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().getWindow());
        if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null){if(++startup>1800)fail(new AssertionError("world startup timeout"));return;}
        if(!started&&++warmup<40)return; // Allow the saved player's entity sections to become accessible.
        try{
            if(failed)throw new AssertionError("server fixture failed");
            if(!started){
                started=true;mc.options.pauseOnLostFocus=false;mc.options.renderDistance().set(8);mc.options.bobView().set(false);mc.options.guiScale().set(2);mc.resizeDisplay();mc.setScreen(null);
                mc.getSingleplayerServer().execute(()->{try{
                    var server=mc.getSingleplayerServer();var level=server.overworld();var player=server.getPlayerList().getPlayers().getFirst();
                    PlatformEditChecks.run(level,player);level.setDayTime(6000);player.teleportTo(A.getX()+3,A.getY()+3,A.getZ()+1);
                    player.getAbilities().flying=true;player.onUpdateAbilities();ready=true;
                }catch(Throwable t){t.printStackTrace();failed=true;}});
            }
            if(!ready)return;
            mc.player.setPos(A.getX()+3,A.getY()+3,A.getZ()+1);mc.player.setDeltaMovement(Vec3.ZERO);mc.player.setYRot(90);mc.player.setXRot(34);
            mc.player.yRotO=90;mc.player.xRotO=34;mc.player.xo=mc.player.getX();mc.player.yo=mc.player.getY();mc.player.zo=mc.player.getZ();
            ticks++;
            if(ticks==80){
                require(node()!=null,"client received node");uiChecks();
                var normal=FlexiTrackRotateScrollBehavior.RotateStepMode.Normal;
                PacketDistributor.sendToServer(new ConfigureFlexiTrackRotatePacket(A,67,FlexiTrackRotateScrollBehaviors.Kind.Direction,normal));
                PacketDistributor.sendToServer(new ConfigureFlexiTrackRotatePacket(A,90,FlexiTrackRotateScrollBehaviors.Kind.Gradient,normal));
                int cant=(int)Math.min(50,com.lhwdev.minecraft.railx.RailXConfig.Server.Value.getFlexiTrak().getMaxCant().get())-4;
                PacketDistributor.sendToServer(new ConfigureFlexiTrackRotatePacket(A,cant,FlexiTrackRotateScrollBehaviors.Kind.Cant,normal));
                PacketDistributor.sendToServer(new HeightPayload(A,75));
                PacketDistributor.sendToServer(new OffsetPayload(A,OffsetPayload.AXIS_X,65));
                PacketDistributor.sendToServer(new OffsetPayload(A,OffsetPayload.AXIS_Z,85));
            }
            if(ticks==130){
                checkAdjusted(node());var index=PlatformClientState.get(mc.level.dimension().location().toString());
                require(index!=null&&index.geometry(PlatformNative.id(A,B))!=null,"updated platform snapshot received: "+(index==null?"null":index.geometries().stream().map(g->g.curve.id()).toList())+", native="+node().getConnections().keySet());
                require(PlatformNative.snapshot(node().getConnections().get(B),index.geometry(PlatformNative.id(A,B)).curve.style()).equals(index.geometry(PlatformNative.id(A,B)).curve),"client model/collision use new curve");
                mc.getSingleplayerServer().execute(()->{try{checkAdjusted((PlatformBlockEntity)mc.getSingleplayerServer().overworld().getBlockEntity(A));serverVerified=true;}catch(Throwable t){t.printStackTrace();failed=true;}});
                uiChecks();
            }
            if(ticks==150)show(FlexiWrenchExtraMode.HEIGHT);
            if(ticks==170)capture("platform-wrench-height");
            if(ticks==190)show(FlexiWrenchExtraMode.NONE);
            if(ticks==210)capture("platform-wrench-direction");
            if(ticks==230){
                require(serverVerified,"server received six actual network requests");
                System.out.println("OMIYA_PLATFORM_EDIT_CLIENT_PASS: "+checks+" checks; top-face hit, six boards/cycle, real C2S/S2C adjustment packets, screenshots");
                mc.getSingleplayerServer().execute(()->{
                    var p=mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
                    p.setItemInHand(InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(PlatformContent.SCREEN_DOOR_ITEM.get()));
                    var data=com.omiyaplus.railx.platform.door.DoorData.get(p.serverLevel());
                    for(var group:new ArrayList<>(data.groups.values()))data.remove(group.id);
                });
            }
            if(ticks==250){
                com.omiyaplus.railx.platform.door.client.DoorClientAssets.initialize();
                mc.setScreen(new com.omiyaplus.railx.platform.door.client.DoorScreen(A));
                ((net.minecraft.client.gui.components.Button)doorField("countToggle")).onPress();
                var slider=(net.minecraft.client.gui.components.AbstractSliderButton)doorField("countSlider");
                slider.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);slider.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);
                require((int)doorField("doorCount")==4,"slider arrows increment by exactly one");
                require(!((net.minecraft.client.gui.components.Button)doorField("arrange")).active,"fixed mode disables preserve");
                mc.resizeDisplay();require((int)doorField("doorCount")==4,"resize retains count draft");
            }
            if(ticks==275){
                var preview=com.omiyaplus.railx.platform.door.client.DoorPreview.instances();
                require(preview.size()==4,"fixed count preview has four doors");
                capture("platform-door-count");
                mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals("应用当前预览"))
                    .map(w->(net.minecraft.client.gui.components.Button)w).findFirst().orElseThrow().onPress();
            }
            if(ticks==310){
                var group=com.omiyaplus.railx.platform.door.DoorClientState.GROUPS.values().stream().filter(g->g.inputs.containsKey(A)).findFirst().orElseThrow();
                require(group.config.count()==4&&group.doors.size()==4,"server saved and synced exact count");
                require(mc.screen instanceof com.omiyaplus.railx.platform.door.client.DoorScreen,"successful edit keeps GUI");
                var expected=com.omiyaplus.railx.platform.door.client.DoorPreview.instances();
                for(int i=0;i<4;i++)require(expected.get(i).origin.distanceTo(group.doors.get(i).origin)<1e-6,"preview matches server placement");
                mc.setScreen(new com.omiyaplus.railx.platform.door.client.DoorScreen(A));
                require((boolean)doorField("fixedCount")&&(int)doorField("doorCount")==4,"reopened GUI restores fixed count");
                var slider=(net.minecraft.client.gui.components.AbstractSliderButton)doorField("countSlider");
                for(int i=0;i<40;i++)slider.keyPressed(GLFW.GLFW_KEY_RIGHT,0,0);
            }
            if(ticks==335){
                mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals("应用当前预览"))
                    .map(w->(net.minecraft.client.gui.components.Button)w).findFirst().orElseThrow().onPress();
                require(mc.screen instanceof com.omiyaplus.railx.platform.door.client.DoorScreen&&(int)doorField("doorCount")==44,"failed placement keeps GUI and count draft");
                System.out.println("OMIYA_PLATFORM_DOOR_COUNT_CLIENT_PASS: "+(checks-60)+" checks; slider, resize, preview, C2S/S2C save, reopen, invalid draft retained");
                if(net.neoforged.fml.ModList.get().isLoaded("distanthorizons"))Class.forName("com.omiyaplus.railx.research.PlatformDhClientChecks").getMethod("verify").invoke(null);
                done=true;mc.setScreen(null);mc.stop();
            }
        }catch(Throwable t){fail(t);}
    }
    static void checkAdjusted(PlatformBlockEntity be){
        require(Math.abs(new Vec3(be.axis().x,0,be.axis().z).normalize().dot(FineHeading.tangent(67)))>.9999999,"network Direction K33.5");
        require(Math.abs(Math.abs(be.axis().y/be.axis().horizontalDistance())-.02)<1e-7,"network Gradient");
        var state=be.getShape().getAxis1();require(Math.abs(Math.abs(RotationKt.getCant(state))-Math.toRadians(4))<1e-4,"network Cant");
        require(Math.abs(FlexiTrackHeight.get(be)-.5)<1e-8,"network Height");
        require(Math.abs(FlexiTrackOffset.getX(be)-.3)<1e-8,"network Offset X");
        require(Math.abs(FlexiTrackOffset.getZ(be)-.7)<1e-8,"network Offset Z");
    }
    static void uiChecks()throws Exception{
        var mc=Minecraft.getInstance();var be=node();var behavior=control();
        var field=ScrollValueBehaviour.class.getDeclaredField("slotPositioning");field.setAccessible(true);var slot=(ValueBoxTransform.Sided)field.get(behavior);
        slot.fromSide(Direction.UP);Vec3 expected=top(be),actual=slot.getLocalOffset(mc.level,A,be.getBlockState());
        require(actual.distanceTo(expected)<1e-8,"control sits on tilted/offset platform top");
        Vec3 world=Vec3.atLowerCornerOf(A).add(expected),up=PlatformFrame.of(be.axis(),be.getShape().getNormal()).up();
        var clipped=be.deckShape().clip(world.add(up.scale(3)),world.subtract(up.scale(2)),A);
        require(clipped!=null&&slot.testHit(mc.level,A,be.getBlockState(),clipped.getLocation().subtract(Vec3.atLowerCornerOf(A))),"visible platform surface hits wrench control");
        FlexiWrenchExtraMode.set(FlexiWrenchExtraMode.TURNOUT);behavior.isActive();require(FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.NONE,"track-only mode cleared on station");
        FlexiTrackRotateScrollBehaviors.Companion.setClientKind(FlexiTrackRotateScrollBehaviors.Kind.Direction);
        String[] names={"Direction","Gradient","Cant","Height","Offset X","Offset Z"};
        for(String name:names){
            require(behavior.isActive(),"active "+name);
            var board=behavior.createBoard(mc.player,hit());require(board.title().getString().endsWith(name)&&board.maxValue()>0,"board "+name+": "+board.title().getString());
            List<MutableComponent> tips=new ArrayList<>();behavior.addExtraTips(tips);String text=tips.getFirst().getString();
            require(text.endsWith("Offset Z."),"station tips contain only six modes");
            behavior.onShortInteract(mc.player,InteractionHand.MAIN_HAND,Direction.UP,hit());
        }
        require(FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.NONE&&FlexiTrackRotateScrollBehaviors.Companion.getClientKind()==FlexiTrackRotateScrollBehaviors.Kind.Direction,"Offset Z cycles back to Direction");
    }
    static void show(FlexiWrenchExtraMode mode){
        var mc=Minecraft.getInstance();mc.setScreen(null);FlexiWrenchExtraMode.set(mode);FlexiTrackRotateScrollBehaviors.Companion.setClientKind(FlexiTrackRotateScrollBehaviors.Kind.Direction);
        mc.hitResult=hit();var b=control();var board=b.createBoard(mc.player,hit());mc.setScreen(b.createBoardScreen(A,board,b.getValueSettings(),ignored->{},0));
    }
    static void capture(String name)throws Exception{try(var shot=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){shot.writeToFile(Path.of(name+".png"));}}
    static Object doorField(String name)throws Exception{var f=com.omiyaplus.railx.platform.door.client.DoorScreen.class.getDeclaredField(name);f.setAccessible(true);return f.get(Minecraft.getInstance().screen);}
    static void fail(Throwable t){t.printStackTrace();System.out.println("OMIYA_PLATFORM_EDIT_CLIENT_FAIL");done=true;Minecraft.getInstance().stop();}
}
