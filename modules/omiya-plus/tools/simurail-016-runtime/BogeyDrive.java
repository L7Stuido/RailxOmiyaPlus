package com.omiyaplus.railx.research;

import com.crystaelix.simurail.api.math.SimurailMath;
import com.crystaelix.simurail.content.bogey.*;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.*;
import net.createmod.catnip.data.Couple;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import java.nio.file.*;
import java.util.*;

/** Drives one production Simurail bogey with native Sable velocity along the isolated station fixture. */
final class BogeyDrive {
    static final Vec3 yard=new Vec3(-422,-60,-20);
    static int ticks, attached, sign=1;
    static ServerSubLevel body;
    static Vec3 initial;
    static UUID id;
    static final boolean car=Boolean.getBoolean("omiya.car");
    static int unloadedX,unloadedZ;
    static int released,reticketed;
    static boolean crossed;
    static boolean allAxlesDiagonal;
    static TrackEdge diagonal;
    static final Set<String> edges=new LinkedHashSet<>();
    static final Path checkpoint=Path.of("bogey-checkpoint.txt");
    static void ticket(ServerLevel level,boolean load) {
        for(int x=-28;x<=-25;x++)for(int z=-5;z<=3;z++)level.setChunkForced(x,z,load);
    }
    private static boolean edgeIsDiagonal(TrackEdge edge) {
        return edge!=null && edge.isTurn() && SlipRegistry.curve(edge.getTurn())!=null
            && Math.abs(edge.node1.getLocation().getLocation().x-edge.node2.getLocation().getLocation().x)>3;
    }
    private static void checkPlannedRoute(PhysicsBogeyAxle axle, TrackEdge plannedEdge) {
        var graph=axle.getTrackGraph();
        var alternate=graph.getConnectionsFrom(plannedEdge.node1).values().stream()
            .filter(edge -> edge!=plannedEdge && edge.isTurn()).findFirst().orElseThrow();
        var expected=Map.entry(plannedEdge.node2,plannedEdge);
        var other=Map.entry(alternate.node2,alternate);
        for(var path:List.of(Couple.create(plannedEdge.node1,plannedEdge.node2),Couple.create(plannedEdge.node2,plannedEdge.node1))){
            var selector=axle.navigate(axle.getTrackPoint(),List.of(path));
            for(var order:List.of(List.of(other,expected),List.of(expected,other))){
                var choice=selector.apply(graph,net.createmod.catnip.data.Pair.of(null,order));
                if(choice.getValue()!=plannedEdge)throw new AssertionError("planned double-slip edge depends on candidate order");
            }
        }
        System.out.println("BOGEY_ROUTE_ORDER_PASS");
    }
    static void extendBranch(ServerLevel level) {
        // The .42 station fixture ends at the eastern switch. Give the entire car room to clear it.
        BlockPos start=new BlockPos(-406,-60,32);
        if (!(level.getBlockEntity(start) instanceof TrackBlockEntity source))
            throw new AssertionError("missing crossover exit at "+start);
        var incoming=source.getConnections().values().stream().filter(c->c.getKey().getZ()<0).findFirst().orElseThrow();
        var axis=incoming.axes.getFirst().scale(-1);
        var end=new BlockPos(-403,-60,48);
        var state=AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO);
        for(int z=end.getZ();z<=62;z++)level.setBlockAndUpdate(new BlockPos(end.getX(),end.getY(),z),state);
        level.setBlockAndUpdate(end,state.setValue(TrackBlock.HAS_BE,true));
        var target=(TrackBlockEntity)level.getBlockEntity(end);
        var sourceBlock=(ITrackBlock)source.getBlockState().getBlock();
        var targetBlock=(ITrackBlock)target.getBlockState().getBlock();
        var back=new Vec3(0,0,-1);
        var up=new Vec3(0,1,0);
        var curve=new BezierConnection(Couple.create(start,end),
            Couple.create(sourceBlock.getCurveStart(level,start,source.getBlockState(),axis),targetBlock.getCurveStart(level,end,target.getBlockState(),back)),
            Couple.create(axis,back),Couple.create(up,up),true,false,incoming.getMaterial());
        source.addConnection(curve);
        target.addConnection(curve.secondary());
        source.notifyUpdate();
        target.notifyUpdate();
    }
    static void buildSlope(ServerLevel level) {
        BlockPos lower = new BlockPos(-425,-45,-26);
        BlockPos upper = lower.offset(0,2,20);
        var state = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE,TrackShape.ZO);
        for (int z=-64; z<=49; z++) {
            if (z>lower.getZ() && z<upper.getZ()) continue;
            var pos = new BlockPos(lower.getX(),z<=lower.getZ()?lower.getY():upper.getY(),z);
            level.setBlockAndUpdate(pos.below(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos,state);
        }
        for (var pos : List.of(lower,upper)) level.setBlockAndUpdate(pos,state.setValue(TrackBlock.HAS_BE,true));
        var a=(TrackBlockEntity)level.getBlockEntity(lower);
        var b=(TrackBlockEntity)level.getBlockEntity(upper);
        Vec3 forward=new Vec3(0,0,1), up=new Vec3(0,1,0);
        var curve=new BezierConnection(Couple.create(lower,upper),
            Couple.create(Vec3.atBottomCenterOf(lower).add(0,0,.5),Vec3.atBottomCenterOf(upper).add(0,0,-.5)),
            Couple.create(forward,forward.scale(-1)),Couple.create(up,up),true,false,TrackMaterial.ANDESITE);
        a.addConnection(curve);
        b.addConnection(curve.secondary());
        a.notifyUpdate();
        b.notifyUpdate();
    }
    static void tick(ServerLevel level,String mode) throws Exception {
        ticks++;
        boolean slope = mode.equals("slope");
        boolean placing = mode.equals("drive") || slope || (mode.equals("branch") && Boolean.getBoolean("omiya.place"));
        if(ticks==1){
            ticket(level,true);
            if (slope) buildSlope(level);
            if(mode.equals("branch") && placing)extendBranch(level);
            if(placing && !slope){
                var state=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:track")).defaultBlockState()
                    .setValue(com.simibubi.create.content.trains.track.TrackBlock.SHAPE,com.simibubi.create.content.trains.track.TrackShape.ZO);
                for(int z=-63;z<=-33;z++)level.setBlockAndUpdate(new BlockPos(-413,-60,z),state);
                for(int z=33;z<=48;z++)level.setBlockAndUpdate(new BlockPos(-413,-60,z),state);
            }
        }
        if(ticks<65)return;
        var container=SubLevelContainer.getContainer(level);
        if(ticks==65){
            if(mode.equals("inspect")){
                for(var g:Create.RAILWAYS.trackNetworks.values())for(var key:g.getNodes()){
                    var pos=key.getLocation();
                    if(pos.distanceTo(yard)>48)continue;
                    var node=g.locateNode(key);
                    for(var edge:g.getConnectionsFrom(node).values()) {
                        var to=edge.node2.getLocation().getLocation();
                        System.out.println("YARD_EDGE "+pos+" -> "+to+" L="+edge.getLength()+" curve="+edge.isTurn()+" slip="+(edge.isTurn()&&SlipRegistry.curve(edge.getTurn())!=null));
                    }
                }
                level.getServer().halt(false);
                return;
            }
            if(!placing){
                id=UUID.fromString(Files.readString(checkpoint).trim());
            }else{
                var pos=new Vector3d(Double.parseDouble(System.getProperty("testX",slope?"-424.5":"-412.5")),
                    Double.parseDouble(System.getProperty("testY",slope?"-43.375":"-58.375")),Double.parseDouble(System.getProperty("testZ","-43.5")));
                var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simurail:physics_bogey"));
                var stack=new ItemStack(block);
                var item=(PhysicsBogeyBlockItem)stack.getItem();
                var state=block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST);
                var existing=Set.copyOf(container.getAllSubLevels());
                boolean placed=item.placeSubLevel(level,pos,SimurailMath.rot(new Vector3d(0,0,1),new Vector3d(0,1,0),new Quaterniond()),
                    FakePlayerFactory.getMinecraft(level),stack,state,TrackMaterial.ANDESITE.trackType);
                if(!placed)throw new AssertionError("placement failed");
                body=container.getAllSubLevels().stream().filter(s->!existing.contains(s)).findFirst().orElseThrow();
                id=body.getUniqueId();
                if(car){
                    var anchor=body.getPlot().getCenterBlock();
                    for(int i=0;i<=6;i++)level.setBlockAndUpdate(anchor.offset(-i,1,0),net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(anchor.offset(-6,0,0),state);
                    var lead=(PhysicsBogeyBlockEntity)level.getBlockEntity(anchor);
                    var trailing=(PhysicsBogeyBlockEntity)level.getBlockEntity(anchor.offset(-6,0,0));
                    trailing.getOptions().type=lead.getOptions().type;
                    trailing.setChanged();
                    lead.connect(false,trailing,true);
                    if(lead.getGroup().bogeys.size()!=2)throw new AssertionError("unlinked test bogeys");
                }
                System.out.println("BOGEY_PLACED "+pos+" "+id);
            }
        }
        if(mode.equals("inspect"))return;
        if(released>0 && reticketed==0){
            if(!level.hasChunk(unloadedX,unloadedZ) && container.getSubLevel(id)==null){
                System.out.println("BOGEY_CHUNK_UNLOADED tick="+ticks+" id="+id);
                reticketed=ticks;ticket(level,true);
            }else if(ticks-released>850)throw new AssertionError("chunk/body still loaded: "+level.hasChunk(unloadedX,unloadedZ)+"/"+(container.getSubLevel(id)!=null));
            return;
        }
        if(body==null)body=(ServerSubLevel)container.getSubLevel(id);
        if(body==null){if(ticks-Math.max(65,reticketed)>200)throw new AssertionError("body did not reload");return;}
        var center=body.getPlot().getCenterBlock();
        var bogey=(PhysicsBogeyBlockEntity)level.getBlockEntity(center);
        if(bogey==null){if(ticks>200)throw new AssertionError("bogey not ready");return;}
        var front=bogey.getAxle(true);var rear=bogey.getAxle(false);
        var p=body.logicalPose().position();
        var location=new Vec3(p.x,p.y,p.z);
        if(ticks%20==0)System.out.println("BOGEY_SAMPLE tick="+ticks+" p="+location+" attached="+front.hasTrack()+"/"+rear.hasTrack());
        var second=car?(PhysicsBogeyBlockEntity)level.getBlockEntity(center.offset(-6,0,0)):null;
        boolean secondOnRail=!car || second!=null && second.getAxle(true).hasTrack() && second.getAxle(false).hasTrack();
        if(!front.hasTrack()||!rear.hasTrack()||!secondOnRail){
            if(attached>0 || ticks>130)throw new AssertionError("lost wheel contact at "+location);
            return;
        }
        if(initial==null)initial=location;
        if(mode.equals("reload")||mode.equals("chunks")){
            if(front.getTrackPoint().edge==null||rear.getTrackPoint().edge==null||
                car&&(second.getAxle(true).getTrackPoint().edge==null||second.getAxle(false).getTrackPoint().edge==null)){
                if(ticks-Math.max(65,reticketed)>200)throw new AssertionError("missing axle graph edge after reload");
                return;
            }
            if(++attached>=30){
                if(mode.equals("chunks") && released==0){
                    System.out.println("BOGEY_CHUNK_RELEASE "+id+" "+location);
                    unloadedX=net.minecraft.util.Mth.floor(location.x)>>4;
                    unloadedZ=net.minecraft.util.Mth.floor(location.z)>>4;
                    released=ticks;body=null;attached=0;ticket(level,false);
                }else{
                    System.out.println((reticketed>0?"BOGEY_CHUNK_RELOAD_PASS ":"BOGEY_RESTART_PASS ")+id+" "+location);
                    level.getServer().halt(false);
                }
            }
            return;
        }
        if(mode.equals("branch")) {
            if(diagonal==null) {
                for(var graph:Create.RAILWAYS.trackNetworks.values())for(var key:graph.getNodes()) {
                    if(key.getLocation().distanceTo(new Vec3(-412.5,-60,-31))>.02)continue;
                    for(var edge:graph.getConnectionsFrom(graph.locateNode(key)).values())if(edgeIsDiagonal(edge))diagonal=edge;
                }
                if(diagonal==null)throw new AssertionError("missing diagonal in station fixture");
                checkPlannedRoute(front,diagonal);
                for(var pos:BlockPos.betweenClosed(new BlockPos(-420,-60,-35),new BlockPos(-401,-58,36))){
                    if(level.getBlockEntity(pos) instanceof com.railwayteam.railways.content.switches.TrackSwitchBlockEntity controller){
                        var sw=controller.getSwitch();
                        if(sw==null)continue;
                        var accessor=(com.omiyaplus.railx.mixin.turnout.SnrTrackSwitchAccessor)sw;
                        var toe=accessor.omiya$getSwitchPoint();
                        var target=diagonal.node1.getLocation().equals(toe)?diagonal.node2.getLocation()
                            :diagonal.node2.getLocation().equals(toe)?diagonal.node1.getLocation():null;
                        if(target!=null){
                            var state=sw.getTargetState(target);
                            if(state!=null){sw.setSwitchState(state);System.out.println("BOGEY_SWITCH "+pos+" "+state);}
                        }
                    }
                }
            }
            var path=List.of(net.createmod.catnip.data.Couple.create(diagonal.node1,diagonal.node2));
            front.setCurrentPath(path);rear.setCurrentPath(path);
            if(car){second.getAxle(true).setCurrentPath(path);second.getAxle(false).setCurrentPath(path);}
            if(attached==0 && ticks<110)return;
            if(ticks%40==0 && car){
                System.out.println("BOGEY_BRANCH_AXLES "+List.of(front,rear,second.getAxle(true),second.getAxle(false)).stream()
                    .map(axle -> edgeIsDiagonal(axle.getTrackPoint().edge)).toList());
            }
            if(edgeIsDiagonal(front.getTrackPoint().edge)){
                crossed=true;
                if(car && edgeIsDiagonal(rear.getTrackPoint().edge) && edgeIsDiagonal(second.getAxle(true).getTrackPoint().edge)
                    && edgeIsDiagonal(second.getAxle(false).getTrackPoint().edge))allAxlesDiagonal=true;
            }
        }
        attached++;
        var point=front.getTrackPoint();
        if(point.edge==null)throw new AssertionError("physical axle has no graph edge");
        var edge=point.edge;
        String key=TurnoutIds.edge(edge);
        if(edges.add(key))System.out.println("BOGEY_EDGE "+edge.node1.getLocation().getLocation()+" -> "+edge.node2.getLocation().getLocation()+" slip="+(edge.isTurn()&&SlipRegistry.curve(edge.getTurn())!=null));
        var pipe=container.physicsSystem().getPipeline();
        var heading=front.getTrackFrame().direction();
        if(sign==1 && location.z-initial.z>Double.parseDouble(System.getProperty("testLength",mode.equals("branch")?"98":"67"))) {
            if(slope && location.y-initial.y<1.8)throw new AssertionError("car did not climb the grade: "+location);
            sign=-1;System.out.println("BOGEY_REVERSAL "+location);
        }
        if(sign<0 && location.z<=initial.z+.6) {
            if(slope && Math.abs(location.y-initial.y)>.25)throw new AssertionError("car did not descend the grade");
            if(edges.size()<2)throw new AssertionError("did not traverse an edge boundary");
            if(mode.equals("branch")&&(!crossed || car&&!allAxlesDiagonal))throw new AssertionError("route did not take the crossover");
            pipe.resetVelocity(body);
            Files.writeString(checkpoint,id.toString());
            System.out.println("BOGEY_DRIVE_PASS axles="+(car?4:2)+" attachedTicks="+attached+" edges="+edges.size()+" position="+location);
            level.getServer().halt(false);return;
        }
        if(attached>850)throw new AssertionError("drive timeout");
        var velocity=pipe.getLinearVelocity(body,new Vector3d());
        double along=velocity.dot(heading);
        pipe.addLinearAndAngularVelocity(body,new Vector3d(heading).mul(6*sign-along),new Vector3d());
    }
}
