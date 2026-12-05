package com.omiyaplus.railx.research;

import com.google.gson.*;
import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.omiyaplus.railx.height.*;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.*;
import it.unimi.dsi.fastutil.objects.ObjectDoublePair;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import static com.omiyaplus.railx.research.SlipRuntimeChecks.require;

/** Saved geometry replay against transformed Simurail 0.1.6, in the isolated test world. */
final class SimurailContactRuntimeChecks {
    private static Class<?> segments, curved, helper;
    private static Constructor<?> ctor;
    private static Object curve(BezierConnection c, int segment, boolean reverse)throws Exception {
        return ctor.newInstance(Level.OVERWORLD,c,segment,reverse);
    }
    private static Object invoke(Object segment,String method)throws Exception { return segments.getMethod(method).invoke(segment); }
    private static TrackEdge graphEdge(Object segment,TrackGraph graph)throws Exception {
        return (TrackEdge)segments.getMethod("graphEdge",TrackGraph.class).invoke(segment,graph);
    }
    private static Vec3 vec(JsonElement value) {
        var a=value.getAsJsonArray();return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
    }
    private static Couple<Vec3> vectors(JsonObject curve,String name) {
        var a=curve.getAsJsonArray(name);return Couple.create(vec(a.get(0).getAsJsonObject().get("V")),vec(a.get(1).getAsJsonObject().get("V")));
    }
    private static CompoundTag tag(JsonObject value)throws Exception { return TagParser.parseTag(value.toString()); }
    private static TrackNodeLocation node(JsonObject saved) {
        var tag=new CompoundTag();var pos=saved.getAsJsonArray("Pos");
        tag.putIntArray("Pos",new int[]{pos.get(0).getAsInt(),pos.get(1).getAsInt(),pos.get(2).getAsInt()});
        var d=saved.getAsJsonArray("railx:D");tag.putByteArray("railx:D",new byte[]{d.get(0).getAsByte(),d.get(1).getAsByte(),d.get(2).getAsByte()});
        tag.putInt("YO",saved.get("YO").getAsInt());return TrackNodeLocation.read(tag,null).in(Level.OVERWORLD);
    }
    private static TrackGraph graph(TrackNodeLocation a,TrackNodeLocation b,BezierConnection c,Vec3 up) {
        var g=new TrackGraph();var n1=new TrackNode(a,TrackGraph.nextNodeId(),up);var n2=new TrackNode(b,TrackGraph.nextNodeId(),up);
        g.addNode(n1);g.addNode(n2);var material=c==null?TrackMaterial.ANDESITE:c.getMaterial();
        g.putConnection(n1,n2,new TrackEdge(n1,n2,c,material));g.putConnection(n2,n1,new TrackEdge(n2,n1,c==null?null:c.secondary(),material));
        return g;
    }
    private static FlexiTrackBlockEntity block(ServerLevel level,JsonObject fixture)throws Exception {
        var pos=new BlockPos(fixture.get("x").getAsInt(),fixture.get("y").getAsInt(),fixture.get("z").getAsInt());
        var flex=FlexiTrackMaterial.INSTANCE.toFlexible((TrackBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:track")));
        level.setBlockAndUpdate(pos,flex.defaultBlockState());var be=(FlexiTrackBlockEntity)level.getBlockEntity(pos);
        be.setState(FlexiState.Companion.read(tag(fixture.getAsJsonObject("FlexiState"))));
        var pose=(FlexiTrackHeightAccess)be;pose.railxOmiyaPlus$setHeight(fixture.get("RailxOmiyaPlusHeight").getAsDouble());
        pose.railxOmiyaPlus$setOffsetX(fixture.get("RailxOmiyaPlusOffsetX").getAsDouble());pose.railxOmiyaPlus$setOffsetZ(fixture.get("RailxOmiyaPlusOffsetZ").getAsDouble());
        pose.railxOmiyaPlus$setNeedsLegacyGraphCleanup(false);return be;
    }
    static void check(MinecraftServer server)throws Exception {
        segments=Class.forName("com.crystaelix.simurail.api.track.TrackSegment");
        curved=Class.forName("com.crystaelix.simurail.content.track.CurvedTrackSegment");
        helper=Class.forName("com.crystaelix.simurail.content.track.TrackSegmentHelper");
        ctor=curved.getConstructor(ResourceKey.class,BezierConnection.class,int.class,boolean.class);
        var json=JsonParser.parseString(Files.readString(Path.of(System.getProperty("omiya.contactFixture")))).getAsJsonObject();
        var source=json.getAsJsonObject("curve");var positions=source.getAsJsonArray("Positions");
        var owner1=BlockPos.containing(vec(positions.get(0).getAsJsonObject().get("Pos")));
        var owner2=BlockPos.containing(vec(positions.get(1).getAsJsonObject().get("Pos")));
        var c=new BezierConnection(Couple.create(owner1,owner2),vectors(source,"Starts"),vectors(source,"Axes"),vectors(source,"Normals"),true,false,TrackMaterial.deserialize(source.get("Material").getAsString()));
        var a=node(json.getAsJsonArray("nodes").get(0).getAsJsonObject());var b=node(json.getAsJsonArray("nodes").get(1).getAsJsonObject());
        var level=server.overworld();var first=block(level,json.getAsJsonArray("blocks").get(0).getAsJsonObject());
        var second=block(level,json.getAsJsonArray("blocks").get(1).getAsJsonObject());
        var g=graph(a,b,c,c.normals.getFirst());Create.RAILWAYS.trackNetworks.put(g.id,g);
        try {
            for(int i=0;i<2;i++) {
                var saved=i==0?a:b;var start=c.starts.get(i==0);var nativeKey=new TrackNodeLocation(start).in(level);nativeKey.yOffsetPixels=c.yOffsetAt(start);
                require(!nativeKey.equals(saved)&&g.locateNode(nativeKey)==null,"saved endpoint reproduces old mismatch");
            }
            for(boolean reverse:new boolean[]{false,true}) for(var connection:List.of(c,c.secondary())) {
                var seg=curve(connection,0,reverse);boolean reversed=(boolean)curved.getMethod("reversed").invoke(seg);
                require(invoke(seg,"edgeStart").equals(reversed?b:a),"saved start key");
                require(invoke(seg,"edgeEnd").equals(reversed?a:b),"saved end key");
                require(graphEdge(seg,g)!=null&&invoke(seg,"graphConnection")!=null,"bidirectional graph lookup");
                var saved=(CompoundTag)invoke(seg,"write");var restored=segments.getMethod("read",CompoundTag.class).invoke(null,saved);
                require(graphEdge(restored,g)!=null,"old curved segment NBT replay");
                require(graphEdge(invoke(seg,"reverse"),g)!=null,"segment reverse retains graph keys");
            }
            // Exercise real TravellingPoint crossing into the next straight edge.
            var end=g.locateNode(b);var next=new TrackNode(new TrackNodeLocation(b.getLocation().add(c.axes.getSecond().scale(-3))).in(level),TrackGraph.nextNodeId(),c.normals.getSecond());
            g.addNode(next);var exit=new TrackEdge(end,next,null,c.getMaterial());g.putConnection(end,next,exit);g.putConnection(next,end,new TrackEdge(next,end,null,c.getMaterial()));
            var edge=graphEdge(curve(c,c.getSegmentCount()-1,false),g);
            var point=new com.simibubi.create.content.trains.entity.TravellingPoint(edge.node1,edge.node2,edge,edge.getLength()-.05,false);
            point.travel(g,.1,point.random(),point.ignoreEdgePoints(),point.ignoreTurns());
            require(point.edge==exit&&!point.blocked,"curve to adjacent straight traversal");
        } finally {Create.RAILWAYS.trackNetworks.remove(g.id);}
        checkUnloaded(c,a,b,level);
        checkEncodingMatrix(first,second,level);
        Object vehicle=newVehicle(level);
        for(var be:List.of(first,second)) checkSearch(level,vehicle,be,true);
        // Physical end is exactly two blocks from its owner: old +/-1 loop misses it.
        var pose=(FlexiTrackHeightAccess)first;
        first.setState(FlexiState.Companion.read(TagParser.parseTag("{V:1,Shape:{Type:1,Axis:{Type:32,Tangent:[1.0,0.0,0.0],Normal:[0.0,1.0,0.0]}}}")));
        for(double x:new double[]{-1,0,1}) for(double z:new double[]{-1,1}) {
            pose.railxOmiyaPlus$setHeight(0);pose.railxOmiyaPlus$setOffsetX(x);pose.railxOmiyaPlus$setOffsetZ(z);
            checkSearch(level,vehicle,first,false);
        }
        checkStraightHeightAndSave(level);
        level.removeBlock(first.getBlockPos(),false);level.removeBlock(second.getBlockPos(),false);
        System.out.println("OMIYA_SIMURAIL_CONTACT_CHECKS_PASS: saved endpoints, reverse/NBT, graph crossing, unloaded owners, height matrix, actual block search, offset limits, real detachment and straight height persistence");
    }
    private static void checkUnloaded(BezierConnection c,TrackNodeLocation a,TrackNodeLocation b,ServerLevel level)throws Exception {
        var shift=new Vec3(8192,0,8192);var far=new BezierConnection(c.bePositions.map(p->p.offset(8192,0,8192)),c.starts.map(p->p.add(shift)),c.axes,c.normals,true,false,c.getMaterial());
        require(!level.hasChunkAt(far.bePositions.getFirst()),"unloaded owner fixture");
        var n1=FlexiTrackNodes.curveEnd(level.dimension(),far.starts.getFirst(),-15,0);var n2=FlexiTrackNodes.curveEnd(level.dimension(),far.starts.getSecond(),-15,0);
        var g=graph(n1,n2,far,c.normals.getFirst());Create.RAILWAYS.trackNetworks.put(g.id,g);
        try {
            var seg=curve(far,0,false);require(invoke(seg,"graphConnection")!=null,"unloaded owner graph reacquisition");
            require(invoke(seg,"edgeStart").equals(n1)&&graphEdge(seg,g)!=null,"adopt authoritative graph keys");
            require(!level.hasChunkAt(far.bePositions.getFirst()),"resolution must not load chunks");
            var wrong=new BezierConnection(far.bePositions,far.starts,Couple.create(new Vec3(1,0,0),new Vec3(-1,0,0)),far.normals,true,false,far.getMaterial());
            require(graphEdge(curve(wrong,0,false),g)==null,"same endpoints with another curve must not merge");
        }finally{Create.RAILWAYS.trackNetworks.remove(g.id);}
    }
    private static void checkEncodingMatrix(FlexiTrackBlockEntity first,FlexiTrackBlockEntity second,ServerLevel level)throws Exception {
        var pose=(FlexiTrackHeightAccess)first;double previous=pose.railxOmiyaPlus$getHeight();var up=new Vec3(0,1,0);
        for(double height:new double[]{-1,-.9375,-.1,0,.1,.9375,1}) for(double x:new double[]{0,.173}) {
            pose.railxOmiyaPlus$setHeight(height);
            var from=Vec3.atBottomCenterOf(first.getBlockPos()).add(x,height+.03125,0);
            var to=Vec3.atBottomCenterOf(second.getBlockPos()).add(0,-.9375,0);
            var connection=new BezierConnection(Couple.create(first.getBlockPos(),second.getBlockPos()),Couple.create(from,to),Couple.create(new Vec3(1,.0625,0),new Vec3(-1,0,0)),Couple.create(up,up),true,false,TrackMaterial.ANDESITE);
            connection.smoothing=Couple.create(2,-1);first.getConnections().put(second.getBlockPos(),connection);
            try{
                var discovered=first.getBlock().getConnected(level,first.getBlockPos(),first.getBlockState(),false,null);
                var seg=curve(connection,0,false);require(discovered.stream().anyMatch(n->n.equals(safeEdgeStart(seg))),"height/carry/smoothing key matches real getConnected");
            }finally{first.getConnections().remove(second.getBlockPos());}
        }
        pose.railxOmiyaPlus$setHeight(previous);
    }
    private static Object safeEdgeStart(Object seg){try{return invoke(seg,"edgeStart");}catch(Exception e){throw new RuntimeException(e);}}
    private static Object newVehicle(ServerLevel level)throws Exception {
        // The finder needs only the querying vehicle's pose. Do not register/save an
        // empty physical body that has never advanced a physics tick.
        var pose=Class.forName("dev.ryanhcode.sable.companion.math.Pose3d");
        return Class.forName("dev.ryanhcode.sable.sublevel.ServerSubLevel")
            .getConstructor(ServerLevel.class,int.class,int.class,pose).newInstance(level,0,0,pose.getConstructor().newInstance());
    }
    private static Object find(ServerLevel level,Object vehicle,Vec3 p,Vec3 axis,Vec3 up)throws Exception {
        var method=Arrays.stream(helper.getMethods()).filter(m->m.getName().equals("findBlockTrackSegment")).findFirst().orElseThrow();
        return method.invoke(null,level,vehicle,new Vector3d(p.x,p.y,p.z),new Vector3d(axis.x,axis.y,axis.z),new Vector3d(up.x,up.y,up.z),false,Set.of(TrackMaterial.ANDESITE.trackType));
    }
    private static void checkSearch(ServerLevel level,Object vehicle,FlexiTrackBlockEntity be,boolean saved)throws Exception {
        var track=be.getBlock();var pos=be.getBlockPos();var state=be.getBlockState();var axis=track.getTrackAxes(level,pos,state).getFirst();var up=track.getUpNormal(level,pos,state);
        var center=track.getTrackBase(level,pos,state);int pixels=FlexiTrackNodes.heightPixels(((FlexiTrackHeightAccess)be).railxOmiyaPlus$getHeight());
        var a=FlexiTrackNodes.curveEnd(level.dimension(),center.add(axis.scale(-.5)),pixels,0);var b=FlexiTrackNodes.curveEnd(level.dimension(),center.add(axis.scale(.5)),pixels,0);
        var g=graph(a,b,null,up);Create.RAILWAYS.trackNetworks.put(g.id,g);
        try {
            for(double distance:new double[]{-.5,-.45,0,.45,.5}) {
                var p=center.add(axis.scale(distance));var result=(ObjectDoublePair<?>)find(level,vehicle,p,axis,up);
                require(result!=null,"actual block search "+pos+" offset="+distance+" center="+center);
                var seg=result.first();require(graphEdge(seg,g)!=null,"search resolves owning graph");
                var edge=graphEdge(seg,g);var start=(Vector3dc)invoke(seg,"start");var end=(Vector3dc)invoke(seg,"end");
                require(start.distance(new Vector3d(edge.getPosition(g,0).x,edge.getPosition(g,0).y,edge.getPosition(g,0).z))<1e-9,"search start agrees with graph");
                require(end.distance(new Vector3d(edge.getPosition(g,1).x,edge.getPosition(g,1).y,edge.getPosition(g,1).z))<1e-9,"search end agrees with graph");
            }
            require(find(level,vehicle,center.add(axis.scale(.75)),axis,up)==null,"real beyond-end detachment retained");
            require(find(level,vehicle,center.add(axis.cross(up).normalize().scale(.7)),axis,up)==null,"real lateral detachment retained");
        }finally{Create.RAILWAYS.trackNetworks.remove(g.id);}
    }
    private static void checkStraightHeightAndSave(ServerLevel level)throws Exception {
        var a=new TrackNodeLocation(0,0,0).in(level);var b=new TrackNodeLocation(10,10,0).in(level);var up=new Vec3(-1,1,0).normalize();
        var g=graph(a,b,null,up);var edge=g.getConnection(Couple.create(g.locateNode(a),g.locateNode(b)));
        a.yOffsetPixels=3;
        b.yOffsetPixels=-5;
        var nativeSegment=helper.getMethod("fromTrackEdge",TrackGraph.class,TrackEdge.class,boolean.class).invoke(null,g,edge,false);
        require(((Vector3dc)invoke(nativeSegment,"start")).y()==edge.getPosition(g,0).y
            &&((Vector3dc)invoke(nativeSegment,"end")).y()==edge.getPosition(g,1).y,"0.1.6 graph-to-segment height");
        a.yOffsetPixels=b.yOffsetPixels=0;
        var straight=Class.forName("com.crystaelix.simurail.content.track.StraightTrackSegment");
        var ctor=straight.getConstructor(TrackNodeLocation.class,TrackNodeLocation.class,double.class,double.class,boolean.class,boolean.class,Vector3dc.class,TrackMaterial.class);
        var seg=ctor.newInstance(a,b,.125,-.25,false,false,new Vector3d(0,1,0),TrackMaterial.ANDESITE);
        var written=(CompoundTag)invoke(seg,"write");require(written.getDouble("start_offset")==.125&&written.getDouble("end_offset")==-.25,"straight offset keys persisted");
        var restored=segments.getMethod("read",CompoundTag.class).invoke(null,written);
        require(invoke(restored,"start").equals(invoke(seg,"start"))&&invoke(restored,"end").equals(invoke(seg,"end")),"straight saved geometry roundtrip");
        written.remove("start_portal");written.remove("end_portal");
        var oldSegment=segments.getMethod("read",CompoundTag.class).invoke(null,written);
        require(invoke(oldSegment,"start").equals(invoke(seg,"start"))&&invoke(oldSegment,"end").equals(invoke(seg,"end")),".42 straight save: offsets retained, absent portals false");
        var portal=ctor.newInstance(a,b,.125,-.25,true,false,new Vector3d(0,1,0),TrackMaterial.ANDESITE);
        var portalSave=(CompoundTag)invoke(portal,"write");
        require(portalSave.getBoolean("start_portal")&&!portalSave.getBoolean("end_portal"),"portal flags");
        var portalReverse=(CompoundTag)invoke(invoke(segments.getMethod("read",CompoundTag.class).invoke(null,portalSave),"reverse"),"write");
        require(!portalReverse.getBoolean("start_portal")&&portalReverse.getBoolean("end_portal"),"reverse swaps portal ends");
        written.remove("start_offset");written.remove("end_offset");var legacy=segments.getMethod("read",CompoundTag.class).invoke(null,written);
        require(((Vector3dc)invoke(legacy,"start")).y()==0&&((Vector3dc)invoke(legacy,"end")).y()==10,"legacy missing offsets readable");
    }
}
