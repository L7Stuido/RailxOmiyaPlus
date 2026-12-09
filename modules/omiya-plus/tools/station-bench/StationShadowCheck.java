package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import com.omiyaplus.railx.station.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationShadowCheck {
    private static int tick;
    private static final int Y=150;
    private static final double[][] CAMERAS={{-12,159,-21},{-6,154,-9},{-.5,151,1}};
    private static final boolean HANDRAILS=Boolean.getBoolean("omiya.stationHandrails");
    private static final double[] GRADES={.1,.5,.8};
    private static final boolean MATERIALS=Boolean.getBoolean("omiya.stationMaterials");
    private static final UUID DOORS=UUID.fromString("00000000-1234-4256-8000-000000000047");
    private static List<ItemStack> items(){
        return List.of(PlatformContent.ITEM.toStack(),PlatformContent.CANOPY.toStack(),PlatformContent.STAIRS.toStack(),
            PlatformContent.ESCALATOR.toStack(),PlatformContent.SCREEN_DOOR_ITEM.toStack());
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(!Boolean.getBoolean("omiya.stationShadow")||mc.player==null||mc.getSingleplayerServer()==null)return;
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();int at=++tick;
        mc.options.hideGui=true;mc.options.pauseOnLostFocus=false;
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        if(Boolean.getBoolean("omiya.stationMigration")){
            if(at==80)server.execute(()->{
                try{
                    var l=server.getPlayerList().getPlayer(id).serverLevel();var data=PlatformData.get(l);
                    for(var kind:StationSpan.Kind.values()){
                        var first=new BlockPos(1+5*kind.ordinal(),Y,0);
                        var last=first.offset(0,kind==StationSpan.Kind.CANOPY?0:5,12);
                        var span=Objects.requireNonNull(data.stations.get(first));
                        if(!span.nodeA().equals(first)||!span.nodeB().equals(last)||
                                !l.getBlockState(first).is(PlatformContent.STATION_CONTROL.get())||
                                !l.getBlockState(last).is(PlatformContent.STATION_CONTROL.get())||!data.stations.hasNode(last))
                            throw new AssertionError("Missing migrated endpoint for "+kind);
                    }
                    System.out.println("STATION_MIGRATION_PASS");
                }catch(Throwable ex){ex.printStackTrace();}finally{mc.execute(mc::stop);}
            });
            return;
        }
        if(at==1)server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);var l=p.serverLevel();var data=PlatformData.get(l);
            p.setGameMode(GameType.SPECTATOR);
            l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
            l.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,server);
            l.setDayTime(3500);l.setWeatherParameters(99999,0,false,false);l.setRainLevel(0);l.setThunderLevel(0);
            for(int x=-28;x<=28;x++)for(int z=-26;z<=31;z++)
                l.setBlockAndUpdate(new BlockPos(x,Y-1,z),Blocks.WHITE_CONCRETE.defaultBlockState());
            var u=new Vec3(0,0,1);
            if(HANDRAILS)return;
            for(var kind:StationSpan.Kind.values()){
                var a=new Vec3(1.5+5*kind.ordinal(),Y,.5);
                var b=a.add(0,kind==StationSpan.Kind.CANOPY?0:5,12);
                data.stations.put(StationSpan.place(kind,BlockPos.containing(a),a,b,u,u));
            }
            var pa=new Vec3(-4.5,Y+2,.5);var pb=pa.add(0,0,12);
            data.put(new PlatformCurve(UUID.fromString("00000000-1234-4256-8000-000000000001"),BlockPos.containing(pa),BlockPos.containing(pb),
                Direction.SOUTH,Direction.SOUTH,0,0,pa,pa.add(0,0,4),pb.add(0,0,-4),pb));
            if(MATERIALS){
                var start=new BlockPos(-16,Y,0);var end=start.south(20);
                var curve=new PlatformCurve(DOORS,start,end,Direction.SOUTH,Direction.SOUTH,0,0);
                data.put(curve);
                var group=new DoorGroup(DOORS,start,DoorConfig.DEFAULT);
                group.doors.addAll(DoorPaths.place(List.of(curve),start,DoorConfig.DEFAULT));
                DoorData.get(l).put(group);
            }
            data.stationChanged(l);
        });
        for(int i=0;i<CAMERAS.length;i++){
            var c=MATERIALS?(i==0?new double[]{18,153,-2}:new double[]{-29,152,8}):CAMERAS[i];
            int flight=i;
            if(HANDRAILS)c=new double[]{15.3,Y+3+7.5*GRADES[i],-2.0};
            final double[] camera=c;
            boolean escalator=i==0;
            if(at==30+90*i)server.execute(()->{
                var p=server.getPlayerList().getPlayer(id);
                double dx=1.5-camera[0],dy=150.1-(camera[1]+p.getEyeHeight()),dz=5.5-camera[2];
                if(HANDRAILS){
                    var level=p.serverLevel();var data=PlatformData.get(level);
                    var start=new Vec3(.5,Y,.5);var end=start.add(9,15*GRADES[flight],12);
                    data.stations.put(StationSpan.place(StationSpan.Kind.ESCALATOR,BlockPos.containing(start),start,end,new Vec3(0,0,1),new Vec3(0,0,1),true));
                    data.stationChanged(level);
                    dx=5-camera[0];
                    dy=Y+7.5*GRADES[flight]+.85-camera[1]-p.getEyeHeight();
                    dz=6.5-camera[2];
                }
                if(MATERIALS){
                    dx=(escalator?11.5:-15.5)-camera[0];
                    dy=(escalator?153:152)-camera[1]-p.getEyeHeight();
                    dz=(escalator?5.5:10.5)-camera[2];
                    var doors=DoorData.get(p.serverLevel());
                    var group=doors.groups.get(DOORS);group.manual=at>=210?1:0;doors.signalsDirty=true;
                    if(at>=210){group.doors.forEach(d->d.motion.command(true));doors.motionChanged(group);}
                }
                p.teleportTo(p.serverLevel(),camera[0],camera[1],camera[2],(float)-Math.toDegrees(Math.atan2(dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))));
            });
            if(at==115+90*i)Screenshot.grab(mc.gameDirectory,"station-shadow-"+i+".png",mc.getMainRenderTarget(),m->{});
        }
        if(MATERIALS&&at==300)server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);var group=DoorData.get(p.serverLevel()).groups.get(DOORS);
            boolean open=group.doors.stream().allMatch(d->d.motion.phase>.99);
            System.out.println("STATION_SS43_OPEN "+open+" models="+group.doors.stream().map(d->d.model).toList());
        });
        if(MATERIALS&&at==305){
            var group=DoorClientState.GROUPS.get(DOORS);
            if(group==null||group.doors.size()!=4||group.doors.stream().anyMatch(d->d.motion.phase<.99)){
                System.out.println("STATION_DOOR_SYNC_FAIL");mc.stop();return;
            }
            System.out.println("STATION_DOOR_SYNC_PASS");
        }
        if(at==310) {
            for(var stack:items()){
                var model=mc.getItemRenderer().getModel(stack,mc.level,null,0);
                var quads=model.getQuads(null,null,net.minecraft.util.RandomSource.create(0));
                System.out.println("ITEM_MODEL "+stack.getItem()+" quads="+quads.size()+" gui3d="+model.isGui3d());
                if(!Boolean.getBoolean("omiya.baseline")&&(model==mc.getModelManager().getMissingModel()||!model.isGui3d()||quads.isEmpty())){
                    System.out.println("STATION_ITEM_FAIL");mc.stop();return;
                }
            }
            mc.setScreen(new Screen(Component.literal("Station items")){
                @Override public boolean isPauseScreen(){return false;}
                @Override public void render(GuiGraphics g,int mx,int my,float partial){
                    g.fill(0,0,width,height,0xff55585a);g.pose().pushPose();
                    g.pose().translate((width-5*72)/2f,(height-64)/2f,0);g.pose().scale(4,4,1);
                    int x=0;for(var stack:items()){g.renderItem(stack,x,0);x+=18;}g.pose().popPose();
                }
            });
        }
        if(at==326)Screenshot.grab(mc.gameDirectory,"station-items.png",mc.getMainRenderTarget(),m->{});
        if(at==340){System.out.println("STATION_SHADOW_CAPTURE_PASS");mc.stop();}
    }
}
