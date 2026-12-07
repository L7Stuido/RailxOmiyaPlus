package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.station.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.nio.charset.StandardCharsets;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationLampView {
    static int tick;
    static final BlockPos ROOT=new BlockPos(0,116,0);
    static String dark;
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();if(!Boolean.getBoolean("omiya.lampView")||mc.player==null||mc.getSingleplayerServer()==null)return;
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();tick++;
        if(tick==1){mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);var l=p.serverLevel();
            l.setWeatherParameters(60000,0,false,false);l.setRainLevel(0);l.setThunderLevel(0);
            l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE).set(false,server);
            l.setDayTime(18000);l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false,server);
            for(int x=-5;x<=5;x++)for(int z=-5;z<15;z++)l.setBlockAndUpdate(new BlockPos(x,115,z),Blocks.SMOOTH_STONE.defaultBlockState());
            var a=Vec3.atBottomCenterOf(ROOT);var axis=new Vec3(0,0,1);var data=PlatformData.get(l);
            data.stations.put(StationSpan.place(StationSpan.Kind.CANOPY,ROOT,a,a.add(0,0,12),axis,axis));data.stationChanged(l);
            try(var in=StationModels.class.getResourceAsStream("/assets/railxomiyaplus/station/jp_station_canopy.bbmodel")){
                var bytes=StationModels.pack(new String(in.readAllBytes(),StandardCharsets.UTF_8).replace("灯管_fluorescent_diffuser","diffuser").getBytes(StandardCharsets.UTF_8));
                dark=DoorAssets.hash(bytes);DoorAssets.store(DoorServer.assets(l),dark,bytes,false);
            }catch(Exception ex){throw new IllegalStateException(ex);}
            p.setGameMode(GameType.SPECTATOR);p.teleportTo(l,1.5,116.3,-3,4,-4);
        });}
        if(tick==140||tick==280){
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,tick==140?"canopy-on.png":"canopy-off.png",mc.getMainRenderTarget(),c->{});
            if(tick==140)server.execute(()->{var l=server.overworld();var data=PlatformData.get(l);
                data.stations.put(data.stations.get(ROOT).appearance(dark,false));data.stationChanged(l);});
        }
        if(tick==300)server.execute(()->{var l=server.overworld();var data=PlatformData.get(l);
            data.stations.put(data.stations.get(ROOT).appearance("",false));data.stationChanged(l);
            server.getPlayerList().getPlayer(id).teleportTo(l,-3,124,-6,-18,28);
        });
        if(tick==450)net.minecraft.client.Screenshot.grab(mc.gameDirectory,"canopy-exterior.png",mc.getMainRenderTarget(),c->{});
        if(tick==465){System.out.println("STATION_LAMP_VIEW_PASS");mc.stop();}
    }
}
