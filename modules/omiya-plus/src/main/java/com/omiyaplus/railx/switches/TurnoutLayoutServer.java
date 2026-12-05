package com.omiyaplus.railx.switches;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.network.TurnoutLayoutsPayload;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

@EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID)
public final class TurnoutLayoutServer {
    private static final Map<ServerLevel,Long> installed=new IdentityHashMap<>();
    private record Located(TrackGraph graph,TrackEdge edge){}
    private record Observed(Set<String> required,Map<String,List<Located>> edges){}
    private static final Map<ServerLevel,Observed> observed=new IdentityHashMap<>();
    private record Physical(String dimension,net.minecraft.world.phys.Vec3 position,long time){}
    private static final Map<Object,Physical> physical=new java.util.concurrent.ConcurrentHashMap<>();
    public static void observePhysical(Object axle,com.simibubi.create.content.trains.entity.TravellingPoint point){
        if(point==null||point.edge==null)return;var edge=point.edge;
        physical.put(axle,new Physical(edge.node1.getLocation().getDimension().location().toString(),edge.getPosition(null,point.position/Math.max(.001,edge.getLength())),System.nanoTime()));
    }
    private record Sent(String dimension,long revision){}
    private static final Map<UUID,Sent> sent=new HashMap<>();private static long epoch;
    public static void change(ServerPlayer player,BlockPos pos,int opening){
        var level=player.serverLevel();if(opening<0||opening>1||player.isSpectator()||!player.mayBuild()||!player.canInteractWithBlock(pos,2)||!level.mayInteract(player,pos)
            ||!(player.getMainHandItem().getItem() instanceof com.simibubi.create.content.equipment.wrench.WrenchItem||player.getOffhandItem().getItem() instanceof com.simibubi.create.content.equipment.wrench.WrenchItem))return;
        try{
            var end=TurnoutEndpoints.find(level,pos);if(end==null)throw new IllegalArgumentException("topology");var data=TurnoutLayouts.get(level);
            var existing=data.values().values().stream().filter(c->c.toes().containsKey(TurnoutIds.node(end.node().getLocation()))).findFirst().orElse(null);
            if(opening==0&&existing==null||opening==1&&existing!=null)return;
            var solved=FourEndTurnout.solve(end);var component=TurnoutLayouts.component(solved);check(level,solved,component);
            data.set(component.toes().keySet(),opening==1?component:null);install(level,data);
            Set<BlockPos> changed=new HashSet<>();for(var edge:solved.curves().keySet()){
                var curve=edge.getTurn();SlipRegistry.attach(curve,level.dimension().location().toString(),false);changed.add(curve.bePositions.getFirst());changed.add(curve.bePositions.getSecond());}
            for(var p:changed)if(level.getBlockEntity(p) instanceof TrackBlockEntity be){be.getConnections();be.notifyUpdate();}
            rebuildConflicts(solved,opening==1);sent.clear();sync(level);
            player.displayClientMessage(Component.translatable("railxomiyaplus.turnout.opening_changed",TurnoutOpening.values()[opening].label()),true);
        }catch(IllegalArgumentException ex){player.displayClientMessage(Component.translatable("railxomiyaplus.turnout.unavailable."+ex.getMessage()),true);}
    }
    private static void check(ServerLevel level,FourEndTurnout.Solved solved,TurnoutLayouts.Component component){
        long now=System.nanoTime();physical.values().removeIf(p->now-p.time>2_000_000_000L);
        if(physical.values().stream().anyMatch(p->p.dimension.equals(level.dimension().location().toString())&&solved.bounds().inflate(24).contains(p.position)))throw new IllegalArgumentException("occupied");
        for(var player:level.players())if(!player.connection.hasChannel(TurnoutLayoutsPayload.TYPE))throw new IllegalArgumentException("clients");
        Set<TrackEdge> internal=Collections.newSetFromMap(new IdentityHashMap<>());for(var path:solved.paths())for(var edge:path.edges()){
            internal.add(edge);internal.add(solved.graph().getConnectionsFrom(edge.node2).get(edge.node1));
            if(edge.getEdgeData().hasPoints())throw new IllegalArgumentException("equipment");
            if(edge.isTurn()){var c=edge.getTurn();for(var p:c.bePositions)if(!level.hasChunkAt(p)||!(level.getBlockEntity(p) instanceof TrackBlockEntity))throw new IllegalArgumentException("unloaded");}
        }
        for(var train:Create.RAILWAYS.trains.values())if(train.graph==solved.graph()){
            // Cached navigation distances are invalidated only while no train is navigating this graph.
            if(train.navigation.destination!=null)throw new IllegalArgumentException("navigation");
            for(var carriage:train.carriages)for(var bogey:carriage.bogeys)if(bogey!=null)for(var point:List.of(bogey.leading(),bogey.trailing()))
                if(point.edge!=null&&(internal.contains(point.edge)||solved.bounds().inflate(24).contains(point.edge.getPosition(train.graph,point.position/Math.max(.001,point.edge.getLength())))))throw new IllegalArgumentException("occupied");
        }
        // A third rail in the centre needs its own interlocking; never silently warp through it.
        var center=solved.geometry().center();double radius=solved.geometry().routes().stream().mapToDouble(c->Math.max(0,c.bladeEnd-c.bladeStart)).max().orElse(0)/2+2;
        for(var graph:Create.RAILWAYS.trackNetworks.values())for(var location:graph.getNodes()){
            if(!location.getDimension().equals(level.dimension()))continue;var n=graph.locateNode(location);if(n==null)continue;
            for(var edge:graph.getConnectionsFrom(n).values()){
                if(internal.contains(edge)||edge.isInterDimensional()||solved.ends().contains(edge.node1)||solved.ends().contains(edge.node2))continue;
                var box=edge.isTurn()?edge.getTurn().getBounds():new net.minecraft.world.phys.AABB(edge.node1.getLocation().getLocation(),edge.node2.getLocation().getLocation()).inflate(1);
                if(!box.intersects(solved.bounds()))continue;for(double d=0;d<=edge.getLength();d+=1){var p=edge.getPosition(graph,d/Math.max(1,edge.getLength()));if(Math.abs(p.subtract(center).dot(solved.geometry().up()))<1&&p.distanceTo(center)<radius)throw new IllegalArgumentException("third_track");}
            }
        }
    }
    private static void rebuildConflicts(FourEndTurnout.Solved solved,boolean slip){
        rebuildConflicts(solved.graph(),solved.paths().stream().flatMap(p->p.edges().stream()).toList(),slip);
    }
    private static void rebuildConflicts(TrackGraph graph,List<TrackEdge> candidates,boolean slip){
        Map<String,TrackEdge> unique=new LinkedHashMap<>();for(var edge:candidates)if(graph.getConnectionsFrom(edge.node2).get(edge.node1)!=null)unique.putIfAbsent(TurnoutIds.edge(edge),edge);
        List<TrackEdge> edges=new ArrayList<>(unique.values());Set<String> ids=unique.keySet();
        List<TrackEdge> both=new ArrayList<>();for(var edge:edges){both.add(edge);both.add(graph.getConnectionsFrom(edge.node2).get(edge.node1));}
        for(var edge:both)for(var hit:new ArrayList<>(edge.getEdgeData().getIntersections()))if(ids.contains(TurnoutIds.edge(TurnoutIds.node(hit.target.getFirst()),TurnoutIds.node(hit.target.getSecond()))))edge.getEdgeData().removeIntersection(graph,hit.id);
        for(int i=0;i<edges.size();i++)for(int j=0;j<i;j++){
            var a=edges.get(i);var b=edges.get(j);var reverseA=graph.getConnectionsFrom(a.node2).get(a.node1);var reverseB=graph.getConnectionsFrom(b.node2).get(b.node1);
            var hits=slip?List.of(new double[]{a.getLength()/2,b.getLength()/2}):intersections(a,b);
            for(var hit:hits){if(hit==null||hit[0]<0||hit[1]<0)continue;UUID id=UUID.randomUUID();double x=Math.min(a.getLength(),hit[0]),y=Math.min(b.getLength(),hit[1]);
                a.getEdgeData().addIntersection(graph,id,x,b.node1,b.node2,y);reverseA.getEdgeData().addIntersection(graph,id,a.getLength()-x,b.node1,b.node2,y);
                b.getEdgeData().addIntersection(graph,id,y,a.node1,a.node2,x);reverseB.getEdgeData().addIntersection(graph,id,b.getLength()-y,a.node1,a.node2,x);}
        }
        for(var edge:both)Create.RAILWAYS.sync.edgeDataChanged(graph,edge.node1,edge.node2,edge);graph.invalidateBounds();graph.markDirty();
    }
    static Collection<double[]> intersections(TrackEdge a,TrackEdge b){
        // Create 6.0.10 wraps the nullable straight/straight result in ImmutableList.of.
        // Parallel or disjoint internal lead segments legitimately have no intersection.
        if(!a.isTurn()&&!b.isTurn()){
            if(a.isInterDimensional()||b.isInterDimensional())return List.of();
            var p=a.getPosition(null,0);var q=a.getPosition(null,1);var r=b.getPosition(null,0);var s=b.getPosition(null,1);
            if(Math.abs(p.y-q.y)>1e-6||Math.abs(p.y-r.y)>1e-6||Math.abs(p.y-s.y)>1e-6)return List.of();
            var hit=net.createmod.catnip.math.VecHelper.intersectRanged(p,r,q,s,net.minecraft.core.Direction.Axis.Y);
            return hit==null?List.of():List.of(hit);
        }
        return a.getIntersection(a.node1,a.node2,b,b.node1,b.node2);
    }
    private static void install(ServerLevel level,TurnoutLayouts data){SlipRegistry.install(level.dimension().location().toString(),data.values().values(),false);installed.put(level,data.revision());}
    @SubscribeEvent(priority=EventPriority.HIGHEST) public static void tick(ServerTickEvent.Pre e){
        if(e.getServer().getTickCount()%40==0){long now=System.nanoTime();physical.values().removeIf(p->now-p.time>2_000_000_000L);}
        for(var level:e.getServer().getAllLevels()){var data=TurnoutLayouts.get(level);if(!Objects.equals(installed.get(level),data.revision()))install(level,data);
            if(e.getServer().getTickCount()>40&&e.getServer().getTickCount()%40==0&&!data.values().isEmpty())validate(level,data);
            if(e.getServer().getTickCount()%20==0)sync(level);}
    }
    private static void validate(ServerLevel level,TurnoutLayouts data){
        Set<String> required=new HashSet<>();data.values().values().forEach(c->required.addAll(c.edges()));var previous=observed.get(level);
        Map<String,List<Located>> found;
        if(previous!=null&&previous.required.equals(required)&&previous.edges.values().stream().flatMap(List::stream).allMatch(p->
            Create.RAILWAYS.trackNetworks.containsValue(p.graph)&&p.graph.getConnectionsFrom(p.edge.node1).get(p.edge.node2)==p.edge))found=previous.edges;
        else{
            found=new HashMap<>();
            for(var graph:Create.RAILWAYS.trackNetworks.values())for(var location:graph.getNodes())if(location.getDimension().equals(level.dimension())){
                var node=graph.locateNode(location);if(node!=null)for(var edge:graph.getConnectionsFrom(node).values()){var id=TurnoutIds.edge(edge);if(required.contains(id))found.computeIfAbsent(id,k->new ArrayList<>()).add(new Located(graph,edge));}}
            observed.put(level,new Observed(Set.copyOf(required),found));
        }
        for(var component:new ArrayList<>(data.values().values())){
            boolean changed=!found.keySet().containsAll(component.edges());Set<String> curves=new HashSet<>();
            for(var id:component.edges())for(var p:found.getOrDefault(id,List.of()))if(p.edge.isTurn())curves.add(SlipRegistry.signature(p.edge.getTurn()));
            if(!curves.containsAll(component.curves().keySet()))changed=true;
            if(changed){data.set(component.toes().keySet(),null);install(level,data);restoreEdited(level,component,found);}
        }
    }
    private static void restoreEdited(ServerLevel level,TurnoutLayouts.Component component,Map<String,List<Located>> found){
        Map<TrackGraph,List<TrackEdge>> remaining=new IdentityHashMap<>();Set<BlockPos> positions=new HashSet<>();
        for(var id:component.edges())for(var p:found.getOrDefault(id,List.of())){
            remaining.computeIfAbsent(p.graph,k->new ArrayList<>()).add(p.edge);
            if(p.edge.isTurn()){var curve=p.edge.getTurn();SlipRegistry.attach(curve,level.dimension().location().toString(),false);positions.addAll(List.of(curve.bePositions.getFirst(),curve.bePositions.getSecond()));}
            for(var hit:new ArrayList<>(p.edge.getEdgeData().getIntersections()))if(component.edges().contains(TurnoutIds.edge(TurnoutIds.node(hit.target.getFirst()),TurnoutIds.node(hit.target.getSecond()))))p.edge.getEdgeData().removeIntersection(p.graph,hit.id);
        }
        for(var entry:remaining.entrySet()){
            var graph=entry.getKey();var all=entry.getValue();
            // Editing away a layout is equivalent to removing the affected rail under a train.
            for(var train:Create.RAILWAYS.trains.values())if(train.graph==graph){boolean onChanged=false;
                for(var carriage:train.carriages)for(var bogey:carriage.bogeys)if(bogey!=null)for(var point:List.of(bogey.leading(),bogey.trailing()))if(point.edge!=null&&all.contains(point.edge))onChanged=true;
                if(onChanged)train.detachFromTracks();
            }
            rebuildConflicts(graph,all,false);
        }
        for(var p:positions)if(level.hasChunkAt(p)&&level.getBlockEntity(p) instanceof TrackBlockEntity be){be.getConnections();be.notifyUpdate();}
        sent.clear();sync(level);
    }
    private static void sync(ServerLevel level){var data=TurnoutLayouts.get(level);String dimension=level.dimension().location().toString();
        for(var player:level.players()){if(!player.connection.hasChannel(TurnoutLayoutsPayload.TYPE))continue;var stamp=new Sent(dimension,data.revision());if(stamp.equals(sent.get(player.getUUID())))continue;sent.put(player.getUUID(),stamp);
            var values=new ArrayList<>(data.values().values());int pages=Math.max(1,values.size());long revision=++epoch;for(int page=0;page<pages;page++)PacketDistributor.sendToPlayer(player,new TurnoutLayoutsPayload(dimension,revision,page,pages,values.isEmpty()?new net.minecraft.nbt.CompoundTag():TurnoutLayouts.write(values.get(page))));}
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){sent.remove(e.getEntity().getUUID());}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e){if(e.getEntity() instanceof ServerPlayer player)welcome(player);}
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e){if(e.getEntity() instanceof ServerPlayer player)welcome(player);}
    private static void welcome(ServerPlayer player){
        if(!TurnoutLayouts.get(player.serverLevel()).values().isEmpty()&&!player.connection.hasChannel(TurnoutLayoutsPayload.TYPE)){
            player.connection.disconnect(Component.translatable("railxomiyaplus.turnout.layout_client_required"));return;}
        sent.remove(player.getUUID());sync(player.serverLevel());
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){installed.clear();observed.clear();physical.clear();sent.clear();SlipRegistry.clear(false);}
}
