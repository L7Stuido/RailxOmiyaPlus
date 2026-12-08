package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.station.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationRideCheck {
    private static int ticks;
    private static final BlockPos ROOT=new BlockPos(12,118,0);
    private static final BlockPos COVER=ROOT.offset(-10,0,0);
    private static final BlockPos UNDER=COVER.offset(0,1,4);
    private static StationSpan ride,roof;
    private static double stopped;
    private static final BlockPos GRID=new BlockPos(-2,118,0);
    private static final BlockPos FINE=GRID.south(2);
    private static void pick(Minecraft mc,BlockPos root,boolean fine,boolean subBlock){
        var previous=StationKeys.send;
        StationKeys.send=()->net.neoforged.neoforge.network.PacketDistributor.sendToServer(new StationKeys(fine,subBlock));
        try{
            mc.gameMode.useItemOn(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(
                new Vec3(root.getX()+.25,root.getY(),root.getZ()+.75),net.minecraft.core.Direction.UP,mc.level.getBlockState(root).is(PlatformContent.STATION_CONTROL.get())?root:root.below(),false));
        }finally{StationKeys.send=previous;}
    }
    private static void click(Minecraft mc,String name){
        for(var child:mc.screen.children())if(child instanceof net.minecraft.client.gui.components.Button b&&b.getMessage().getString().equals(name)){b.onPress();return;}
        throw new AssertionError("Missing button "+name);
    }
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("V46_CHECK "+label);}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(!Boolean.getBoolean("omiya.stationRide")||mc.player==null||server==null)return;
        int tick=++ticks;var id=mc.player.getUUID();mc.options.pauseOnLostFocus=false;
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        if(tick==495||tick==555||tick==615)Screenshot.grab(mc.gameDirectory,tick==495?"roof-night.png":tick==555?"stairs-side.png":"roof-under.png",mc.getMainRenderTarget(),c->{});
        try{
            if(tick==687)pick(mc,GRID,true,false);
            if(tick==706)pick(mc,GRID.south(3),false,false);
            if(tick==734)mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player,
                net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
            if(tick==755)mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(mc.player,
                net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.RELEASE_SHIFT_KEY));
            if(tick==735)pick(mc,FINE,true,true);
            if(tick==754)pick(mc,FINE.south(2),true,true);
            if(tick==768)pick(mc,FINE,true,false);
            if(tick==778)pick(mc,FINE.east(3),true,false);
            if(tick==843)pick(mc,FINE.south(2),false,false);
            if(tick==852)pick(mc,FINE.south(2).east(2),true,false);
            if(tick==863)pick(mc,FINE,false,false);
            if(tick==872)pick(mc,FINE.west(2),false,false);
            if(tick==789)mc.gameMode.useItemOn(mc.player,net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(FINE),net.minecraft.core.Direction.UP,FINE,false));
            if(tick==795)click(mc,"位置与角度");
            if(tick==800){
                int i=0;String[] values={"1","1","2",".25",".125","-.125"};
                for(var w:mc.screen.children())if(w instanceof net.minecraft.client.gui.components.EditBox b)b.setValue(values[i++]);
                check(i==6,"six wrench adjustments");
                click(mc,"应用");
            }
        }catch(Throwable ex){ex.printStackTrace();System.out.println("V46_RIDE_FAIL");mc.stop();return;}
        server.execute(()->{try{
            var p=server.getPlayerList().getPlayer(id);if(p==null)return;
            var level=p.serverLevel();var data=PlatformData.get(level);
            if(tick==1){
                mc.options.hideGui=true;
                server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL,true);
                level.setBlockAndUpdate(ROOT.west(),Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(ROOT.east(),Blocks.AIR.defaultBlockState());
                for(var placed:java.util.List.copyOf(data.stations.all())){
                    data.stations.remove(placed.control());
                    if(level.getBlockState(placed.control()).is(PlatformContent.STATION_CONTROL.get()))level.setBlockAndUpdate(placed.control(),Blocks.AIR.defaultBlockState());
                }
                Vec3 a=Vec3.atBottomCenterOf(ROOT),u=new Vec3(3,0,6).normalize();
                ride=StationSpan.place(StationSpan.Kind.ESCALATOR,ROOT,a,a.add(3,3,6),u,u);
                for(int x=-5;x<=18;x++)for(int z=-4;z<=15;z++)level.setBlockAndUpdate(new BlockPos(x,117,z),Blocks.SMOOTH_STONE.defaultBlockState());
                for(int x=14;x<=18;x++)for(int z=7;z<12;z++)level.setBlockAndUpdate(new BlockPos(x,120,z),Blocks.SMOOTH_STONE.defaultBlockState());
                level.setBlockAndUpdate(ROOT,PlatformContent.STATION_CONTROL.get().defaultBlockState());
                var c=Vec3.atBottomCenterOf(COVER);
                roof=StationSpan.place(StationSpan.Kind.CANOPY,COVER,c,c.add(1,0,10),new Vec3(0,0,1),new Vec3(.5,0,1));
                var sc=ROOT.offset(5,0,0);var st=Vec3.atBottomCenterOf(sc);
                data.stations.put(StationSpan.place(StationSpan.Kind.STAIRS,sc,st,st.add(0,6,12),u,u));
                data.stations.put(ride);data.stations.put(roof);data.stationChanged(level);
                level.setWeatherParameters(0,20000,true,false);
                p.setGameMode(GameType.SURVIVAL);p.getAbilities().flying=false;p.onUpdateAbilities();
            }
            if(tick==45){Vec3 start=ride.a().subtract(ride.along().scale(.45));p.teleportTo(level,start.x,start.y+.10,start.z,0,0);}
            double distance=ride==null?0:p.position().subtract(ride.a()).dot(ride.along());
            if(tick==90){
                System.out.println("V46_UP "+p.position()+" along="+distance);
                check(distance>.65&&distance<ride.run()-.5,"idle player moved uphill");
                level.setBlockAndUpdate(ROOT.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
            if(tick==101)stopped=distance;
            if(tick==120){
                check(Math.abs(stopped-distance)<.08,"redstone holds stationary passenger");
                level.setBlockAndUpdate(ROOT.west(),Blocks.AIR.defaultBlockState());
            }
            if(tick==255){
                System.out.println("V46_TOP "+p.position()+" along="+distance);
                check(distance>=ride.run()&&p.getY()>=ride.b().y-.1,"idle player reached upper landing");
                data.stations.put(ride.appearance("",true));data.stationChanged(level);
                var start=ride.b().add(ride.along().scale(.45));p.teleportTo(level,start.x,start.y+.08,start.z,0,0);
            }
            if(tick==440){
                System.out.println("V46_DOWN "+p.position()+" along="+distance);
                check(distance<0&&p.getY()<ride.a().y+.35,"idle player returned to lower landing");
                level.setRainLevel(1);
                check(!level.isRainingAt(UNDER)&&level.isRainingAt(UNDER.west(6)),"rain blocked under curve and falls outside edge");
                var other=new StationSpan(roof.kind(),COVER.east(),roof.a(),roof.b(),roof.handleA(),roof.handleB(),"",false);
                data.stations.put(other);data.stations.remove(COVER);data.stationChanged(level);
                check(!level.isRainingAt(UNDER),"overlap holds cover after first removal");
                level.setDayTime(18000);level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false,server);
                level.setWeatherParameters(6000,0,false,false);level.setRainLevel(0);
                p.setGameMode(GameType.SPECTATOR);p.teleportTo(level,-2,126,-6,-23,30);
            }
            if(tick==505){level.setDayTime(6000);p.teleportTo(level,8,121,5,-92,5);}
            if(tick==565){level.setDayTime(18000);p.teleportTo(level,2.5,118.20,-3,0,-5);}
            if(tick==625){data.stations.remove(COVER.east());data.stationChanged(level);level.setWeatherParameters(0,1000,true,false);}
            if(tick==650){level.setRainLevel(1);check(level.isRainingAt(UNDER),"rain restored after final removal");
                p.setGameMode(GameType.CREATIVE);p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(PlatformContent.CANOPY.get()));
                for(var node:new BlockPos[]{GRID,FINE}){level.setBlockAndUpdate(node,Blocks.AIR.defaultBlockState());data.stations.remove(node);}
                p.teleportTo(level,-1.5,118,-.5,0,0);p.getAbilities().flying=true;p.onUpdateAbilities();}
            if(tick==725){
                var span=data.stations.get(GRID);check(span!=null&&span.a().equals(Vec3.atBottomCenterOf(GRID))&&span.b().equals(Vec3.atBottomCenterOf(GRID.south(3))),"Ctrl-only start and default end snap to block centers");
                p.teleportTo(level,-1.5,118,1.5,0,0);
            }
            if(tick==774){var span=data.stations.get(FINE);
                check(span!=null&&Math.abs(span.a().x-FINE.getX()-.25)<.001&&Math.abs(span.b().z-FINE.getZ()-2.75)<.001,"Ctrl+Shift preserves both sub-block picks");
                }
            if(tick==785){
                check(data.stations.links(FINE).size()==2,"continued from first node and shared endpoint");
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,com.simibubi.create.AllItems.WRENCH.asStack());}
            if(tick==830){var span=data.stations.get(FINE);
                check(span!=null&&span.cant()==2&&Math.abs(span.a().y-FINE.getY()-.25)<.001&&Math.abs(span.a().x-FINE.getX()-.375)<.001,
                    "wrench screen saves adjusted endpoint on server");
                for(var linked:data.stations.links(FINE)){
                    check(linked.pointAt(FINE).distanceToSqr(span.a())<1e-9 && linked.cantB()==0,"shared point moved and opposite end kept its roll");
                }
                var high=ride.nodeB();
                var reversed=ride.withNodes(high,ride.nodeA(),high).save();
                reversed.remove("NodeA");reversed.remove("NodeB");reversed.remove("CantB");
                var legacy=StationSpan.read(reversed);
                check(legacy.nodeB().equals(high)&&legacy.nodeA().equals(ride.nodeA()),"legacy descending escalator recovers original upper node");
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(PlatformContent.CANOPY.get()));
                p.teleportTo(level,-1.5,118,3.5,0,0);
            }
            if(tick==885){
                check(data.stations.links(FINE.south(2)).size()==2,"continued from far endpoint");
                check(data.stations.links(FINE).size()==3,"three branches share edited node");
                var neighbor=FINE.south(2).east(2);
                level.removeBlock(FINE,false);
                check(data.stations.links(FINE).isEmpty()&&data.stations.links(FINE.south(2)).size()==1
                    &&level.getBlockState(neighbor).is(PlatformContent.STATION_CONTROL.get()),"remove shared node preserves onward branch");
                for(var placed:java.util.List.copyOf(data.stations.all())){
                    data.stations.remove(placed.control());
                    if(level.getBlockState(placed.control()).is(PlatformContent.STATION_CONTROL.get()))level.setBlockAndUpdate(placed.control(),Blocks.AIR.defaultBlockState());
                }
                data.stationChanged(level);
                System.out.println("V46_RIDE_PASS");mc.execute(mc::stop);}
        }catch(Throwable ex){ex.printStackTrace();System.out.println("V46_RIDE_FAIL");mc.execute(mc::stop);}});
    }
}
