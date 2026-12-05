package com.omiyaplus.railx.switches;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** On-click lookup only. Closed branch chains identify the ends of a double slip;
 * an approach track leading to the next independent turnout is never followed. */
public final class TurnoutEndpoints {
    public record End(TrackGraph graph,TrackNode node){}
    public static End find(Level level,BlockPos pos){
        if(!level.hasChunkAt(pos))return null;var state=level.getBlockState(pos);
        if(!(state.getBlock() instanceof ITrackBlock track))return null;
        Vec3 center=Vec3.atBottomCenterOf(pos).add(0,track.getElevationAtCenter(level,pos,state),0);
        if(state.getBlock() instanceof com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlock flexi)center=flexi.getTrackBase(level,pos,state);
        End best=null,nearest=null;double distance=2.26,nearestDistance=2.26;
        for(var graph:Create.RAILWAYS.sided(level).trackNetworks.values())for(var location:graph.getNodes()){
            if(!Objects.equals(location.getDimension(),level.dimension()))continue;
            double d=location.getLocation().distanceToSqr(center);if(d>2.26)continue;
            var node=graph.locateNode(location);if(node==null)continue;
            if(d<nearestDistance){nearest=new End(graph,node);nearestDistance=d;}
            if(d>distance||TurnoutTopology.forks(graph,node).isEmpty())continue;
            best=new End(graph,node);distance=d;
        }return best!=null?best:nearest==null?null:fromBranchEnd(nearest);
    }
    /** A curve's exit block need not itself be a branching graph node. Walk
     * back along its degree-two chain and accept only the branch side of a fork. */
    public static End fromBranchEnd(End start){
        End best=null;double bestDistance=256;
        for(var initial:start.graph.getConnectionsFrom(start.node).values()){
            var edge=initial;double distance=0;Set<TrackNode> seen=Collections.newSetFromMap(new IdentityHashMap<>());seen.add(start.node);
            for(int count=0;count<128&&edge!=null;count++){
                distance+=edge.getLength();if(distance>bestDistance||edge.isInterDimensional()||!seen.add(edge.node2))break;
                var node=edge.node2;var adjacent=start.graph.getConnectionsFrom(node);if(adjacent==null)break;
                if(adjacent.size()!=2){var back=adjacent.get(edge.node1);
                    if(TurnoutTopology.forks(start.graph,node).stream().anyMatch(f->f.first()==back||f.second()==back)){best=new End(start.graph,node);bestDistance=distance;}break;}
                var previous=edge;edge=adjacent.values().stream().filter(e->e.node2!=previous.node1&&e.getTrackMaterial()==previous.getTrackMaterial()
                    &&TurnoutTopology.tangent(previous,1).dot(TurnoutTopology.tangent(e,0))>.94).findFirst().orElse(null);
            }
        }return best;
    }
    public static Set<String> group(End end){
        Map<TrackNode,List<TrackNode>> links=new IdentityHashMap<>();ArrayDeque<TrackNode> pending=new ArrayDeque<>();pending.add(end.node);
        while(!pending.isEmpty()&&links.size()<32){var node=pending.removeFirst();if(links.containsKey(node))continue;
            Set<TrackEdge> branches=Collections.newSetFromMap(new IdentityHashMap<>());
            for(var fork:TurnoutTopology.forks(end.graph,node)){branches.add(fork.first());branches.add(fork.second());}
            List<TrackNode> neighbours=new ArrayList<>();links.put(node,neighbours);
            for(var first:branches){var edge=first;double length=0;Set<TrackNode> visited=Collections.newSetFromMap(new IdentityHashMap<>());visited.add(node);
                for(int steps=0;steps<128&&edge!=null;steps++){
                    length+=edge.getLength();var next=edge.node2;if(length>256||!visited.add(next))break;
                    var adjacency=end.graph.getConnectionsFrom(next);if(adjacency==null)break;
                    if(adjacency.size()!=2){
                        var back=adjacency.get(edge.node1);
                        boolean facing=TurnoutTopology.forks(end.graph,next).stream().anyMatch(f->f.first()==back||f.second()==back);
                        if(facing){neighbours.add(next);pending.add(next);}break;
                    }
                    var previous=edge;edge=adjacency.values().stream().filter(e->e.node2!=previous.node1&&!e.isInterDimensional()
                        &&e.getTrackMaterial()==previous.getTrackMaterial()&&TurnoutTopology.tangent(previous,1).dot(TurnoutTopology.tangent(e,0))>.94).findFirst().orElse(null);
                }
            }
        }
        // A compound crossing has a closed route circuit. Prune dangling links
        // before applying a setting, so facing/nearby single turnouts stay separate.
        Set<TrackNode> core=Collections.newSetFromMap(new IdentityHashMap<>());core.addAll(links.keySet());
        boolean changed;do{changed=false;for(var node:new ArrayList<>(core))if(links.get(node).stream().filter(core::contains).count()<2){core.remove(node);changed=true;}}while(changed);
        if(!core.contains(end.node))return Set.of(TurnoutIds.node(end.node.getLocation()));
        Set<String> ids=new HashSet<>();pending.clear();pending.add(end.node);
        while(!pending.isEmpty()){var node=pending.removeFirst();if(!ids.add(TurnoutIds.node(node.getLocation())))continue;
            links.get(node).stream().filter(core::contains).forEach(pending::add);}
        return Set.copyOf(ids);
    }
}
