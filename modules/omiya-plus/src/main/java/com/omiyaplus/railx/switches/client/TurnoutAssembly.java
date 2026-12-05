package com.omiyaplus.railx.switches.client;

import java.util.*;

/** Local ownership of a compound turnout. End-to-end shared routes join its toes;
 * a nearby/intersecting railway alone does not make an independent track a member. */
final class TurnoutAssembly {
    private final Map<TurnoutLayout.Track,Set<RailRoute>> members=new IdentityHashMap<>();
    private final Map<TurnoutLayout.Track,Set<RailRoute>> physical=new IdentityHashMap<>();
    TurnoutAssembly(List<TurnoutLayout.Track> tracks){
        for(var track:tracks){Set<RailRoute> routes=Collections.newSetFromMap(new IdentityHashMap<>());
            for(var other:tracks)if(other==track||samePhysicalRoute(track,other))routes.add(other.route());
            physical.put(track,Set.copyOf(routes));}
        int[] parent=new int[tracks.size()];for(int i=0;i<parent.length;i++)parent[i]=i;
        Map<String,Set<String>> links=new HashMap<>();Map<String,Integer> representatives=new HashMap<>();
        for(int i=0;i<tracks.size();i++){var id=tracks.get(i).junction();if(id!=null){links.computeIfAbsent(id,k->new HashSet<>());representatives.putIfAbsent(id,i);}}
        for(int i=0;i<tracks.size();i++)for(int j=0;j<i;j++){
            var a=tracks.get(i);var b=tracks.get(j);
            if(a.junction()==null||b.junction()==null)continue;
            if(a.junction().equals(b.junction()))parent[root(parent,i)]=root(parent,j);
            else if(samePhysicalRoute(a,b)){links.get(a.junction()).add(b.junction());links.get(b.junction()).add(a.junction());}
        }
        Set<String> core=new HashSet<>(links.keySet());boolean changed;
        do{changed=false;for(var id:new ArrayList<>(core))if(links.get(id).stream().filter(core::contains).count()<2){core.remove(id);changed=true;}}while(changed);
        for(var id:core)for(var next:links.get(id))if(core.contains(next))parent[root(parent,representatives.get(id))]=root(parent,representatives.get(next));
        Map<Integer,Set<RailRoute>> groups=new HashMap<>();
        for(int i=0;i<tracks.size();i++)if(tracks.get(i).junction()!=null)
            groups.computeIfAbsent(root(parent,i),k->Collections.newSetFromMap(new IdentityHashMap<>())).add(tracks.get(i).route());
        for(int i=0;i<tracks.size();i++)if(tracks.get(i).junction()!=null)members.put(tracks.get(i),groups.get(root(parent,i)));
    }
    Set<RailRoute> sharedMovingRoutes(TurnoutLayout.Track a,TurnoutLayout.Track b){
        var group=members.get(a);
        return group!=null&&group==members.get(b)?group:Set.of();
    }
    Set<RailRoute> physicalRoutes(TurnoutLayout.Track track){return physical.getOrDefault(track,Set.of(track.route()));}
    private static int root(int[] parent,int i){while(parent[i]!=i){parent[i]=parent[parent[i]];i=parent[i];}return i;}
    static boolean samePhysicalRoute(TurnoutLayout.Track a,TurnoutLayout.Track b){
        var ra=a.route();var rb=b.route();
        if(Math.abs(ra.length-rb.length)>.08||Math.abs(ra.gaugeHalf-rb.gaugeHalf)>.001)return false;
        boolean reverse=ra.at(0).center().distanceToSqr(rb.at(rb.length).center())<.0009
            &&ra.at(ra.length).center().distanceToSqr(rb.at(0).center())<.0009;
        if(!reverse&&(ra.at(0).center().distanceToSqr(rb.at(0).center())>.0009
            ||ra.at(ra.length).center().distanceToSqr(rb.at(rb.length).center())>.0009))return false;
        for(double s=0;s<=ra.length;s+=.5){var fa=ra.at(s);var fb=rb.project(fa.center());
            if(fa.center().distanceToSqr(fb.center())>.0009||Math.abs(fa.forward().dot(fb.forward()))<.995)return false;}
        return true;
    }
}
