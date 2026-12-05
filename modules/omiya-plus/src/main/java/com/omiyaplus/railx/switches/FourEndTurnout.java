package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.minecraft.world.phys.*;
import java.util.*;

/** On-edit, bounded K2,2 recognition. A generic four-node loop is insufficient. */
public final class FourEndTurnout {
    public record Path(TrackNode from,TrackNode to,List<TrackEdge> edges){}
    public record Solved(TrackGraph graph,List<TrackNode> ends,List<Path> paths,DoubleSlipGeometry.Plan geometry,
                         Map<TrackEdge,SlipCurve> curves,Map<String,Double> bladeStarts,AABB bounds){}
    /** Cheap menu eligibility; geometry validation still runs on the server when applied. */
    public static boolean available(TurnoutEndpoints.End start){
        try{topology(start);return true;}catch(IllegalArgumentException e){return false;}
    }
    private static Map<TrackNode,List<Path>> topology(TurnoutEndpoints.End start){
        var graph=start.graph();Map<TrackNode,List<Path>> links=new IdentityHashMap<>();ArrayDeque<TrackNode> pending=new ArrayDeque<>();pending.add(start.node());
        while(!pending.isEmpty()){
            var node=pending.removeFirst();if(links.containsKey(node))continue;if(links.size()>=4)throw new IllegalArgumentException("topology");
            var forks=TurnoutTopology.forks(graph,node);if(forks.size()!=1||graph.getConnectionsFrom(node).size()!=3)throw new IllegalArgumentException("topology");
            List<Path> paths=new ArrayList<>();for(var initial:List.of(forks.getFirst().first(),forks.getFirst().second())){
                List<TrackEdge> edges=new ArrayList<>();Set<TrackNode> visited=Collections.newSetFromMap(new IdentityHashMap<>());visited.add(node);var edge=initial;double length=0;
                for(int n=0;n<128;n++){
                    if(edge==null||edge.isInterDimensional()||!visited.add(edge.node2)||(length+=edge.getLength())>256)throw new IllegalArgumentException("topology");edges.add(edge);
                    var adjacent=graph.getConnectionsFrom(edge.node2);if(adjacent.size()!=2)break;var previous=edge;edge=adjacent.values().stream().filter(e->e.node2!=previous.node1).findFirst().orElse(null);
                }
                var end=edges.getLast().node2;var back=graph.getConnectionsFrom(end).get(edges.getLast().node1);
                if(TurnoutTopology.forks(graph,end).stream().noneMatch(f->f.first()==back||f.second()==back))throw new IllegalArgumentException("topology");
                paths.add(new Path(node,end,List.copyOf(edges)));pending.add(end);
            }if(paths.get(0).to==paths.get(1).to)throw new IllegalArgumentException("topology");links.put(node,List.copyOf(paths));
        }
        if(links.size()!=4)throw new IllegalArgumentException("topology");
        var a=start.node();var neighbours=links.get(a);var c=neighbours.get(0).to;var d=neighbours.get(1).to;var b=links.keySet().stream().filter(n->n!=a&&n!=c&&n!=d).findFirst().orElseThrow();
        for(var n:List.of(c,d))if(links.get(n).stream().anyMatch(p->p.to!=a&&p.to!=b))throw new IllegalArgumentException("topology");
        return links;
    }
    public static Solved solve(TurnoutEndpoints.End start){
        var graph=start.graph();var links=topology(start);
        var a=start.node();var neighbours=links.get(a);var c=neighbours.get(0).to;var d=neighbours.get(1).to;
        var b=links.keySet().stream().filter(n->n!=a&&n!=c&&n!=d).findFirst().orElseThrow();
        var up=a.getNormal().normalize();double gauge=half(neighbours.get(0).edges.getFirst().getTrackMaterial());
        for(var paths:links.values())for(var path:paths)for(var e:path.edges){
            if(Math.abs(half(e.getTrackMaterial())-gauge)>.001)throw new IllegalArgumentException("gauge");
            for(double t:new double[]{0,.5,1})if(e.getNormal(graph,t).dot(up)<.9995)throw new IllegalArgumentException("plane");
        }
        IllegalArgumentException failure=null;
        for(int swap=0;swap<2;swap++)try{
            TrackNode cc=swap==0?c:d,dd=swap==0?d:c;
            var pa=position(links,a);var pb=position(links,b);var pc=position(links,cc);var pd=position(links,dd);
            var geometry=DoubleSlipGeometry.solve(pa,pb,pc,pd,up,gauge,List.of(inward(links,a),inward(links,b),inward(links,cc),inward(links,dd)));
            List<Path> paths=List.of(path(links,a,dd),path(links,b,cc),path(links,b,dd),path(links,a,cc));
            Map<TrackEdge,SlipCurve> changed=new IdentityHashMap<>();Map<String,Double> toes=new HashMap<>();
            for(int route=0;route<4;route++){
                var p=paths.get(route);var curve=geometry.routes().get(route);
                if(endpointTangent(p.edges.getFirst(),false).dot(curve.tangent(0))<.999999||endpointTangent(p.edges.getLast(),true).dot(curve.tangent(1))<.999999)throw new IllegalArgumentException("direction");
                toes.merge(TurnoutIds.node(p.from.getLocation()),curve.bladeStart,Math::min);toes.merge(TurnoutIds.node(p.to.getLocation()),curve.length-curve.bladeEnd,Math::min);
                double previous=0;for(var edge:p.edges){double end=curve.nearest(edge.getPosition(graph,1));
                    if(end-previous<.1||curve.position(end/curve.length).distanceTo(edge.getPosition(graph,1))>.025)throw new IllegalArgumentException("intermediate");
                    var part=curve.slice(previous,end);previous=end;
                    if(!edge.isTurn()){for(double t=0;t<=1;t+=.05)if(part.position(t).distanceTo(edge.getPosition(graph,t))>.04)throw new IllegalArgumentException("direction");}
                    if(edge.isTurn()){changed.put(edge,part);var reverse=graph.getConnectionsFrom(edge.node2).get(edge.node1);if(reverse==null)throw new IllegalArgumentException("topology");changed.put(reverse,part.reverse());}
                }
            }
            AABB bounds=new AABB(pa,pa);for(var curve:geometry.routes())bounds=bounds.minmax(curve.bounds);
            return new Solved(graph,List.of(a,b,cc,dd),paths,geometry,Map.copyOf(changed),Map.copyOf(toes),bounds);
        }catch(IllegalArgumentException e){
            // Do not replace a useful failure from the crossed pairing with
            // "angle" from the parallel, non-crossing alternative.
            if(failure==null||"angle".equals(failure.getMessage()))failure=e;
        }
        throw failure==null?new IllegalArgumentException("topology"):failure;
    }
    private static Vec3 position(Map<TrackNode,List<Path>> links,TrackNode node){return links.get(node).getFirst().edges.getFirst().getPosition(null,0);}
    private static Vec3 inward(Map<TrackNode,List<Path>> links,TrackNode node){
        var paths=links.get(node);var a=endpointTangent(paths.get(0).edges.getFirst(),false);var b=endpointTangent(paths.get(1).edges.getFirst(),false);
        if(a.dot(b)<.999999)throw new IllegalArgumentException("direction");return a.add(b).normalize();
    }
    private static Vec3 endpointTangent(TrackEdge edge,boolean end){
        if(!edge.isTurn())return TurnoutTopology.tangent(edge,end?1:0);
        var curve=SlipRegistry.curve(edge.getTurn());if(curve!=null)return curve.tangent(end?1:0);
        return (end?edge.getTurn().axes.getSecond().scale(-1):edge.getTurn().axes.getFirst()).normalize();
    }
    private static Path path(Map<TrackNode,List<Path>> links,TrackNode a,TrackNode b){return links.get(a).stream().filter(p->p.to==b).findFirst().orElseThrow(()->new IllegalArgumentException("topology"));}
    public static double half(TrackMaterial material){
        if(material==null)return .965;String type=material.trackType.id.toString().toLowerCase(Locale.ROOT);
        if(type.contains("monorail"))throw new IllegalArgumentException("gauge");
        if(type.contains("narrow")||type.contains("universal")&&!material.id.getPath().equals("phantom"))return .5275;
        if(type.contains("wide"))return 1.465;if(material.trackType!=TrackMaterial.TrackType.STANDARD&&!type.contains("universal"))throw new IllegalArgumentException("gauge");return .965;
    }
}
