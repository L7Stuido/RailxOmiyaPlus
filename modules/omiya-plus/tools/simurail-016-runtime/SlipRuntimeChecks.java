package com.omiyaplus.railx.research;

import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.*;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.*;

/** Included only by -PturnoutSlipChecks in the isolated loader run. Never shipped. */
@EventBusSubscriber(modid="omiyatrackchecks")
public final class SlipRuntimeChecks {
    @SubscribeEvent public static void drive(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        String mode=System.getProperty("omiya.drive");
        if(mode==null)return;
        try{BogeyDrive.tick(event.getServer().overworld(),mode);}
        catch(Throwable e){e.printStackTrace();System.out.println("BOGEY_DRIVE_FAIL");event.getServer().halt(false);}
    }
    static void require(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    @SubscribeEvent public static void check(ServerStartedEvent event){
        if (System.getProperty("omiya.drive")!=null) return;
        try{
            checkCurvedApproaches();
            String dimension="minecraft:overworld";var up=new Vec3(0,1,0);
            var a=new Vec3(-24,64,-4);var b=new Vec3(-24,64,4);var c=new Vec3(24,64,-4);var d=new Vec3(24,64,4);
            var in=d.subtract(a).normalize();var out=c.subtract(b).normalize();
            var curve=new BezierConnection(Couple.create(BlockPos.containing(a),BlockPos.containing(c)),Couple.create(a,c),Couple.create(in,out.scale(-1)),Couple.create(up,up),true,false,TrackMaterial.ANDESITE);
            double original=curve.getLength();var originalMiddle=curve.getPosition(.5);
            var slip=DoubleSlipGeometry.solve(a,b,c,d,up,.965).routes().get(3);
            var n1=new TrackNode(new TrackNodeLocation(a).in(Level.OVERWORLD),501,up);var n2=new TrackNode(new TrackNodeLocation(c).in(Level.OVERWORLD),502,up);var edge=new TrackEdge(n1,n2,curve,TrackMaterial.ANDESITE);
            SlipRegistry.install(dimension,List.of(new TurnoutLayouts.Component(Map.of("a",1d,"b",1d,"c",1d,"d",1d),Map.of(SlipRegistry.signature(curve),slip),Set.of(TurnoutIds.edge(edge)))),false);
            require(Math.abs(edge.getLength()-slip.length)<1e-8,"graph length");require(edge.getPosition(null,.5).distanceTo(slip.position(.5))<1e-8,"graph position");
            require(Math.abs(edge.incrementT(0,1)-1/slip.length)<1e-8,"arc length advance");
            var reverse=curve.secondary();require(reverse.getPosition(.31).distanceTo(curve.getPosition(.69))<1e-7,"secondary reverse");
            int count=0;var origin=Vec3.atLowerCornerOf(curve.bePositions.getFirst()).add(0,-3/16d,0);
            for(var segment:curve){require(segment.position.add(origin).distanceTo(slip.position((double)count/curve.getSegmentCount()))<1e-7,"iterator position");count++;}
            require(count==curve.getSegmentCount()+1,"iterator count");
            require(com.lhwdev.minecraft.railx.common.BezierConnectionUtils.derivative(curve,.5).normalize().dot(slip.tangent(.5))>.9999,"RailX derivative");
            var fake=com.lhwdev.minecraft.railx.common.fakeTracks.FakeTracks.INSTANCE.createFakeTrackState(curve);require(fake.getBlocksCount()>0,"effective fake tracks");
            var container=(com.lhwdev.minecraft.railx.common.fakeTracks.IFakeTrackContainer)curve;require(container.getRalix$fakeTrackState().getBlocksCount()==fake.getBlocksCount(),"cached fake state hook");
            if(net.neoforged.fml.ModList.get().isLoaded("simurail")){
                var math=Class.forName("com.crystaelix.simurail.api.math.SimurailMath");
                var p=(org.joml.Vector3d)math.getMethod("position",BezierConnection.class,double.class,org.joml.Vector3d.class).invoke(null,curve,.5,new org.joml.Vector3d());
                require(new Vec3(p.x,p.y,p.z).distanceTo(slip.position(.5))<1e-7,"SimuRail position");
                require(Math.abs((double)math.getMethod("length",BezierConnection.class,double.class,double.class).invoke(null,curve,0d,1d)-slip.length)<1e-7,"SimuRail length");
                require(Math.abs((double)curve.getClass().getMethod("simurail$quadratureLength").invoke(curve)-slip.length)<1e-7,"SimuRail cached length");
                var cache=Class.forName("com.crystaelix.simurail.content.track.CurvedTrackSegmentCache");var instance=cache.getMethod("getOrCreateCache",net.minecraft.resources.ResourceKey.class).invoke(null,Level.OVERWORLD);
                require((boolean)cache.getMethod("addCurve",BezierConnection.class).invoke(instance,curve),"SimuRail spatial cache");cache.getMethod("removeCurve",BezierConnection.class).invoke(instance,curve);
                Class.forName("com.crystaelix.simurail.content.bogey.PhysicsBogeyCurvePlacementPacket");
                SimurailCacheRuntimeChecks.check(cache,instance);
                if(System.getProperty("omiya.contactFixture")!=null) SimurailContactRuntimeChecks.check(event.getServer());
                System.out.println("OMIYA_SIMURAIL_SLIP_CHECKS_PASS");
            }
            curve.axes.setFirst(in.yRot(.1f));SlipRegistry.attach(curve,dimension,false);require(SlipRegistry.curve(curve)==null,"mutable source invalidation");curve.axes.setFirst(in);
            SlipRegistry.clear(false);SlipRegistry.attach(curve,dimension,false);require(Math.abs(curve.getLength()-original)<1e-8,"restored cubic length");require(curve.getPosition(.5).distanceTo(originalMiddle)<1e-8,"restored cubic position");
            System.out.println("OMIYA_SLIP_RUNTIME_CHECKS_PASS: graph sampling, reverse, arc step, iterator, RailX derivative, fake tracks, mutation, reset");
        }catch(Throwable failure){System.out.println("OMIYA_SLIP_RUNTIME_CHECKS_FAIL");failure.printStackTrace();}
        finally{SlipRegistry.clear(false);event.getServer().halt(false);}
    }
    private static void checkCurvedApproaches(){
        var graph=new CheckGraph();var up=new Vec3(0,1,0);var direction=new Vec3(1,0,0);
        var a=graph.node(-24,-4);var b=graph.node(-24,4);var c=graph.node(24,-4);var d=graph.node(24,4);
        for(var left:List.of(a,b))for(var right:List.of(c,d)){
            var pa=left.getLocation().getLocation();var pb=right.getLocation().getLocation();
            var connection=new BezierConnection(Couple.create(BlockPos.containing(pa),BlockPos.containing(pb)),Couple.create(pa,pb),
                Couple.create(direction,direction.scale(-1)),Couple.create(up,up),true,false,TrackMaterial.ANDESITE);
            graph.join(left,right,connection);
        }
        for(var node:List.of(a,b,c,d)){var p=node.getLocation().getLocation();graph.join(node,graph.node(p.x+Math.signum(p.x)*12,p.z),null);}
        var solved=FourEndTurnout.solve(new TurnoutEndpoints.End(graph,a));var component=TurnoutLayouts.read(TurnoutLayouts.write(TurnoutLayouts.component(solved)));
        require(component.curves().size()==8,"curved lead saved edges");
        require(component.curves().values().stream().filter(curve->curve.sharedLead).count()==4,"curved through lead ownership");
        SlipRegistry.install("minecraft:overworld",List.of(component),false);
        for(var entry:solved.curves().entrySet()){
            var edge=entry.getKey();var expected=entry.getValue();require(Math.abs(edge.getLength()-expected.length)<1e-7,"curved lead graph length");
            for(double t=0;t<=1;t+=.025)require(edge.getPosition(graph,t).distanceTo(expected.position(t))<1e-7,"curved lead runtime sampling");
            require(SlipRegistry.curve(edge.getTurn()).sharedLead==expected.sharedLead,"loaded route ownership");
            require(expected.tangent(0).dot(edge.getTurn().axes.getFirst())>.999999,"original endpoint tangent");
        }
        SlipRegistry.clear(false);
        System.out.println("OMIYA_CURVED_APPROACH_CHECKS_PASS: parallel endpoints, saved ownership, official runtime graph positions and lengths");
    }
    private static final class CheckGraph extends TrackGraph{
        final Map<TrackNode,Map<TrackNode,TrackEdge>> edges=new IdentityHashMap<>();
        @Override public Map<TrackNode,TrackEdge> getConnectionsFrom(TrackNode node){return edges.getOrDefault(node,Map.of());}
        TrackNode node(double x,double z){var node=new TrackNode(new TrackNodeLocation(x,64,z).in(Level.OVERWORLD),700+edges.size(),new Vec3(0,1,0));edges.put(node,new IdentityHashMap<>());return node;}
        void join(TrackNode a,TrackNode b,BezierConnection curve){edges.get(a).put(b,new TrackEdge(a,b,curve,TrackMaterial.ANDESITE));edges.get(b).put(a,new TrackEdge(b,a,curve==null?null:curve.secondary(),TrackMaterial.ANDESITE));}
    }
}
