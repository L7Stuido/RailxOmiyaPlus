package com.omiyaplus.railx.research;

import com.omiyaplus.railx.station.*;
import com.omiyaplus.railx.station.client.StationScreen;
import com.omiyaplus.railx.platform.PlatformClientState;
import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.platform.door.client.DoorClientAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.nio.file.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationNetworkClient {
    static int age,stage,wait;
    static String expected;
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        String role=System.getProperty("omiya.stationRole");var mc=Minecraft.getInstance();if(role==null||mc.player==null||mc.level==null)return;
        try{
            var root=StationNetworkCheck.ROOT;var link=PlatformClientState.stations.get(root);if(link==null||++age<30)return;
            if(age>950)throw new AssertionError("network timeout stage "+stage);
            if(role.equals("reader")){
                if(!link.model().isEmpty()&&DoorAssets.model(link.model())!=null&&Files.isRegularFile(DoorClientAssets.root().resolve(link.model()+".bin"))){
                    System.out.println("STATION_SYNC_COLD_PASS "+link.model());mc.stop();
                }return;
            }
            if(stage==0){
                mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(root),Direction.UP,root,false));
                if(!(mc.screen instanceof StationScreen))return;
                var path=mc.gameDirectory.toPath().resolve("station-test-import.bbmodel");
                try(var in=StationModels.class.getResourceAsStream("/assets/railxomiyaplus/station/jp_station_escalator.bbmodel")){Files.write(path,in.readAllBytes());}
                expected=DoorAssets.hash(StationModels.pack(Files.readAllBytes(path)));
                ((StationScreen)mc.screen).onFilesDrop(java.util.List.of(path));stage=1;
            }else if(stage==1 && mc.screen instanceof StationScreen ui){
                var f=StationScreen.class.getDeclaredField("draft");f.setAccessible(true);
                if(!expected.equals(f.get(ui))||++wait<35)return;
                net.minecraft.client.Screenshot.grab(mc.gameDirectory,"station-editor.png",mc.getMainRenderTarget(),c->{});
                for(var child:ui.children())if(child instanceof Button b&&b.getMessage().getString().equals("应用"))b.onPress();
                stage=2;
            }else if(stage==2&&link.model().equals(expected)){System.out.println("STATION_SYNC_EDITOR_PASS "+expected);mc.stop();}
        }catch(Throwable t){t.printStackTrace();System.out.println("STATION_SYNC_FAIL");mc.stop();}
    }
}
