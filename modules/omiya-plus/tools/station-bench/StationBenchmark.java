package com.omiyaplus.railx.research;

import com.omiyaplus.railx.station.*;
import com.omiyaplus.railx.station.client.StationRenderer;
import com.omiyaplus.railx.platform.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import java.util.*;

@net.neoforged.fml.common.Mod("omiyatrackchecks")
@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationBenchmark {
    static volatile boolean ready;
    static boolean started;
    static volatile BlockPos lampSample;
    static volatile boolean lightChecked;
    static int lifecycle;
    static long nextTick;
    static StationSpan overlapA,overlapB;
    static BlockPos lifecycleLight;
    static String darkAsset;
    static int stage;static long start,last,up,draws,verts;
    static final List<Double> entryTimes=new ArrayList<>();
    static final List<Double> times=new ArrayList<>();
    static final Set<BlockPos> nodes=new LinkedHashSet<>();
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("STATION_CHECK "+name);}
    static BlockHitResult hit(ServerLevel l,Vec3 v){var p=BlockPos.containing(v.add(0,-.01,0));l.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());return new BlockHitResult(v,Direction.UP,p,false);}
    static StationSpan place(ServerLevel l,ServerPlayer p,StationTool tool,Vec3 a,Vec3 b){
        ItemStack stack=new ItemStack(tool);p.setItemInHand(InteractionHand.MAIN_HAND,stack);
        for(Vec3 v:List.of(a,b)){
            var h=hit(l,v);var ctx=new UseOnContext(p,InteractionHand.MAIN_HAND,h);
            if(!tool.useOn(ctx).consumesAction())throw new AssertionError("Cannot place "+tool.kind+" at "+v);
        }
        var pos=BlockPos.containing(a.add(0,-.01,0)).above();nodes.add(pos);
        return Objects.requireNonNull(PlatformData.get(l).stations.get(pos),"Missing control "+pos);
    }
    static void yard(ServerPlayer player){
        var l=player.serverLevel();
        try{
            for(int x=-2;x<5;x++)for(int z=-3;z<5;z++)l.getChunk(x,z);
            var fake=FakePlayerFactory.getMinecraft(l);
            for(var k:StationSpan.Kind.values())check(StationModels.builtin("station:"+k.name().toLowerCase(Locale.ROOT)).cubes.size()>10,"embedded "+k);
            // A rerun can start from a saved, powered or interrupted fixture.
            var data=PlatformData.get(l);
            for(var old:List.copyOf(data.stations.all()))l.setBlockAndUpdate(old.control(),Blocks.AIR.defaultBlockState());
            l.setBlockAndUpdate(new BlockPos(2,116,1),Blocks.AIR.defaultBlockState());
            for(int heading=0;heading<128;heading++){
                Vec3 axis=com.omiyaplus.railx.placement.FineHeading.tangent(heading);
                Vec3 a=new Vec3(0,116,0),b=a.add(axis.scale(10)).add(0,4,0);
                for(var k:List.of(StationSpan.Kind.STAIRS,StationSpan.Kind.ESCALATOR)){
                    var plan=StationSpan.place(k,BlockPos.containing(a),a,b,axis,axis);
                    if(plan.along().dot(axis)<.999999)throw new AssertionError("wrong axis "+heading);
                }
            }
            check(true,"128 heading axes for both straight tools");
            var firstNode=new BlockPos(-10,115,-4);var lastNode=firstNode.offset(7,0,4);
            var up=new Vec3(0,1,0);Vec3 pa=Vec3.atBottomCenterOf(firstNode),pb=Vec3.atBottomCenterOf(lastNode);
            var curve=new PlatformCurve(UUID.randomUUID(),firstNode,lastNode,Direction.EAST,Direction.SOUTH,0,0,pa,pa.add(4,0,0),pb.add(0,0,-2),pb);
            data.put(curve);data.deckWidths.put(curve.id(),2d);data.deckModels.put(curve.id(),"test");data.stationChanged(l);
            var deck=data.index.geometry(curve.id());double mid=deck.length*.5;Vec3 walkAt=deck.point(mid,StationDecks.side(deck)*2,PlatformGeometry.TOP);
            fake.setPos(walkAt.x,walkAt.y+1,walkAt.z);fake.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(0,-2,0));
            check(Math.abs(fake.getY()-walkAt.y)<.03,"curved custom deck supports player behind original edge");
            data.remove(curve.id());
            var run=place(l,fake,PlatformContent.ESCALATOR.get(),new Vec3(1.5,116,1.5),new Vec3(3.625,120,9.5));
            var at=run.at(.35);fake.setPos(at.x,at.y+.13,at.z);fake.setOnGround(true);
            var before=fake.position();StationMotion.carry(fake);check(fake.position().subtract(before).dot(run.along())>.035,"player carried up diagonal");
            data.stations.put(run.appearance("",true));before=fake.position();StationMotion.carry(fake);
            check(fake.position().subtract(before).dot(run.along())<-.03,"player carried down diagonal");
            l.setBlockAndUpdate(run.control().east(),Blocks.REDSTONE_BLOCK.defaultBlockState());before=fake.position();StationMotion.carry(fake);check(fake.position().distanceTo(before)<.0001,"redstone stops belt");
            var walk=place(l,fake,PlatformContent.STAIRS.get(),new Vec3(5.5,116,1.5),new Vec3(10.5,120,10.5));
            at=walk.at(.5);fake.setPos(at.x,at.y+1.4,at.z);fake.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(0,-2.5,0));
            check(Math.abs(fake.getY()-at.y)<.55,"diagonal stair supports player");
            var saved=PlatformData.load(data.snapshot(),l.registryAccess());check(saved.stations.get(walk.control()).equals(walk),"saved facility geometry");
            l.setBlockAndUpdate(run.control(),Blocks.AIR.defaultBlockState());l.setBlockAndUpdate(walk.control(),Blocks.AIR.defaultBlockState());nodes.clear();
            for(int x=0;x<12;x++)for(int z=0;z<8;z++){
                double xx=(x-6)*6+.5,zz=z*12+.5;var kind=(x+z)%3;
                Vec3 a=new Vec3(xx,116,zz),b=a.add(kind==0?1:2,kind==0?0:4,9);
                place(l,fake,kind==0?PlatformContent.CANOPY.get():kind==1?PlatformContent.STAIRS.get():PlatformContent.ESCALATOR.get(),a,b);
            }
            data.stationChanged(l);l.setDayTime(18000);
            var canopy=data.stations.all().stream().filter(s->s.kind()==StationSpan.Kind.CANOPY).findFirst().orElseThrow();
            var emitters=StationModels.builtin("station:canopy").stationEmitters;
            check(emitters.size()==2,"two tagged tubes in canopy module");
            check(lampNamesMatch(),"lamp labels and flight group distinction");
            var light=emitters.getFirst();var expected=BlockPos.containing(canopy.canopyPoint(0,canopy.modules(),light.x,light.y,light.z));
            check(CanopyLights.get(l).positions(canopy.control()).contains(expected),"curve lamp position matches rendered tube");
            lampSample=expected;
            player.setGameMode(GameType.SPECTATOR);
            player.teleportTo(l,.5,124,-13,0,16);System.out.println("STATION_YARD "+nodes.size());ready=true;
        }catch(Throwable t){t.printStackTrace();System.out.println("STATION_BENCH_FAIL");Minecraft.getInstance().execute(()->Minecraft.getInstance().stop());}
    }
    static boolean lampNamesMatch(){
        return com.omiyaplus.railx.platform.door.DoorModel.stationLampName("灯管_01")
            &&com.omiyaplus.railx.platform.door.DoorModel.stationLampName("tube_light_01")
            &&!com.omiyaplus.railx.platform.door.DoorModel.stationLampName("flight");
    }
    @SubscribeEvent public static void lifecycle(net.neoforged.neoforge.event.tick.LevelTickEvent.Post e){
        if(lifecycle==0 || !(e.getLevel() instanceof ServerLevel l) || l!=l.getServer().overworld() || l.getGameTime()<nextTick)return;
        try{
            var data=PlatformData.get(l);var lights=CanopyLights.get(l);
            switch(lifecycle){
                case 1 -> {
                    check(lightChecked&&l.isEmptyBlock(lampSample)&&l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,lampSample)==0,"removed yard light returns to zero");
                    Vec3 a=new Vec3(.5,117,.5),b=a.add(0,0,9),u=new Vec3(0,0,1);
                    overlapA=StationSpan.place(StationSpan.Kind.CANOPY,BlockPos.containing(a),a,b,u,u);
                    overlapB=StationSpan.place(StationSpan.Kind.CANOPY,BlockPos.containing(a).east(),a,b,u,u);
                    data.stations.put(overlapA);data.stations.put(overlapB);data.stationChanged(l);
                    lifecycleLight=lights.positions(overlapA.control()).iterator().next();
                    try(var in=StationModels.class.getResourceAsStream("/assets/railxomiyaplus/station/jp_station_stairs.bbmodel")){
                        var bytes=StationModels.pack(in.readAllBytes());darkAsset=com.omiyaplus.railx.platform.door.DoorAssets.hash(bytes);
                        com.omiyaplus.railx.platform.door.DoorAssets.store(com.omiyaplus.railx.platform.door.DoorServer.assets(l),darkAsset,bytes,false);
                    }
                }
                case 2 -> {
                    check(l.getBlockState(lifecycleLight).is(PlatformContent.CANOPY_LIGHT.get()),"overlapping canopy light exists");
                    data.stations.remove(overlapA.control());data.stationChanged(l);
                }
                case 3 -> {
                    check(l.getBlockState(lifecycleLight).is(PlatformContent.CANOPY_LIGHT.get()),"overlap survives first removal");
                    data.stations.put(overlapB.appearance(darkAsset,false));data.stationChanged(l);
                }
                case 4 -> {
                    check(l.isEmptyBlock(lifecycleLight)&&l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,lifecycleLight)==0,"swap to unlit model clears old light");
                    l.setBlockAndUpdate(lifecycleLight,Blocks.IRON_BLOCK.defaultBlockState());
                    data.stations.put(overlapB);data.stationChanged(l);
                }
                case 5 -> {
                    data.stations.remove(overlapB.control());data.stationChanged(l);
                    check(l.getBlockState(lifecycleLight).is(Blocks.IRON_BLOCK),"occupied lamp cell preserved");
                    l.setBlockAndUpdate(lifecycleLight,Blocks.AIR.defaultBlockState());System.out.println("STATION_BENCH_PASS");lifecycle=0;
                    Minecraft.getInstance().execute(Minecraft.getInstance()::stop);return;
                }
            }
            lifecycle++;nextTick=l.getGameTime()+15;
        }catch(Throwable failure){failure.printStackTrace();System.out.println("STATION_BENCH_FAIL");lifecycle=0;Minecraft.getInstance().execute(Minecraft.getInstance()::stop);}
    }
    @SubscribeEvent public static void light(net.neoforged.neoforge.event.tick.LevelTickEvent.Post e){
        if(!ready || lightChecked || lampSample==null || !(e.getLevel() instanceof ServerLevel l) || l!=l.getServer().overworld())return;
        if(!l.getBlockState(lampSample).is(PlatformContent.CANOPY_LIGHT.get()))return;
        int source=l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,lampSample);
        int below=l.getBrightness(net.minecraft.world.level.LightLayer.BLOCK,lampSample.below(2));
        if(source==15 && below>=12){System.out.println("STATION_LIGHT_PASS source="+source+" below2="+below);lightChecked=true;}
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(Boolean.getBoolean("omiya.fixtureLoad")||Boolean.getBoolean("omiya.fixtureCheck")||Boolean.getBoolean("omiya.fenceLoad")||Boolean.getBoolean("omiya.fenceCheck")||Boolean.getBoolean("omiya.boards")||Boolean.getBoolean("omiya.stationShadow")||Boolean.getBoolean("omiya.lampView")||Boolean.getBoolean("omiya.stationRide")||started||mc.player==null||mc.getSingleplayerServer()==null)return;
        started=true;mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;mc.options.enableVsync().set(false);mc.options.framerateLimit().set(260);
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->yard(server.getPlayerList().getPlayer(id)));
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
        var mc=Minecraft.getInstance();if(!ready||mc.player==null||stage>=4)return;
        if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        if(mc.screen!=null)return;
        long now=System.nanoTime();
        if(start==0){start=now;last=0;up=StationRenderer.uploads;draws=StationRenderer.draws;verts=StationRenderer.verts;}
        if(now-start<(stage==0?9:4)*1_000_000_000L){
            if(last!=0&&entryTimes.size()<240)entryTimes.add((now-last)/1e6);
            last=now;return;
        }
        if(times.isEmpty() && !entryTimes.isEmpty()){
            Collections.sort(entryTimes);
            System.out.printf(Locale.ROOT,"STATION_ENTRY phase=%d p95=%.3f max=%.3f uploads=%d%n",stage,entryTimes.get((int)(.95*(entryTimes.size()-1))),entryTimes.getLast(),StationRenderer.uploads-up);
            entryTimes.clear();up=StationRenderer.uploads;draws=StationRenderer.draws;verts=StationRenderer.verts;last=now;return;
        }
        if(last!=0)times.add((now-last)/1e6);last=now;
        if(times.size()<240)return;
        Collections.sort(times);System.out.printf(Locale.ROOT,"STATION_FRAME phase=%d P50=%.3f P95=%.3f P99=%.3f max=%.3f draw/frame=%.1f verts/frame=%.0f uploads=%d%n",
            stage,times.get(120),times.get(227),times.get(237),times.get(239),(StationRenderer.draws-draws)/240d,(StationRenderer.verts-verts)/240d,StationRenderer.uploads-up);
        if(stage==0||stage==2)net.minecraft.client.Screenshot.grab(mc.gameDirectory,"station-"+stage+".png",mc.getMainRenderTarget(),c->{});
        var s=mc.getSingleplayerServer();var id=mc.player.getUUID();int next=++stage;
        if(next==4){
            s.execute(()->{lifecycle=1;nextTick=s.overworld().getGameTime()+2;});return;}
        s.execute(()->{var p=s.getPlayerList().getPlayer(id);var l=p.serverLevel();
            if(next==3){for(var pos:nodes)l.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());}
            p.teleportTo(l,.5,124,-13,next==1?180:0,16);
        });
        times.clear();start=0;
    }
}
