package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.*;
import java.util.*;

/** Client-thread cache of completed meshes. Chunk returns need no model capture,
 * hashing, decoding, or geometry worker. Cleared on world/resource/layout changes. */
final class TurnoutWarmCache {
    private record Entry(TurnoutGeometryCache.Result result,AABB bounds,long bytes){}
    private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
    private final Map<String,Long> retry=new HashMap<>();
    private final long limit;
    private long bytes;
    private int cursor;
    long hits;
    TurnoutWarmCache(){this(Math.min(256L*1024*1024,Runtime.getRuntime().maxMemory()/16));}
    TurnoutWarmCache(long limit){this.limit=limit;}
    void clear(){entries.clear();retry.clear();bytes=0;cursor=0;}
    long bytes(){return bytes;}
    int size(){return entries.size();}
    void remember(TurnoutGeometryCache.Result result){
        if(result.rejected()!=0||result.bindings().isEmpty())return;
        var ids=ids(result);String key=String.join("\n",ids.stream().sorted().toList());
        var old=entries.get(key);
        if(old!=null&&old.result.scene()==result.scene())return;
        long cost=cost(result);
        for(var it=entries.entrySet().iterator();it.hasNext();){var e=it.next();
            if(!Collections.disjoint(ids,ids(e.getValue().result))){bytes-=e.getValue().bytes;retry.remove(e.getKey());it.remove();}}
        if(cost>limit)return;
        var bindings=result.bindings().stream().map(TurnoutBinding::detachedGeometry).toList();
        var detached=rebind(result,bindings);
        AABB bounds=bindings.getFirst().bounds;for(var b:bindings)bounds=bounds.minmax(b.bounds);
        entries.put(key,new Entry(detached,bounds,cost));bytes+=cost;
        while(bytes>limit||entries.size()>64){var it=entries.entrySet().iterator();var first=it.next();bytes-=first.getValue().bytes;retry.remove(first.getKey());it.remove();}
    }
    List<TurnoutGeometryCache.Result> restore(Vec3 camera,Set<String> active,long now,java.util.function.Function<TurnoutBinding,TurnoutBinding> validate){
        List<TurnoutGeometryCache.Result> ready=new ArrayList<>();long deadline=System.nanoTime()+1_000_000;
        var keys=new ArrayList<>(entries.keySet());
        for(int checked=0;checked<keys.size();checked++){
            String key=keys.get(Math.floorMod(cursor++,keys.size()));var cached=entries.get(key);
            if(cached.bounds.distanceToSqr(camera)>192*192||!Collections.disjoint(active,ids(cached.result))||now<retry.getOrDefault(key,0L))continue;
            retry.put(key,now+2);
            List<TurnoutBinding> bindings=new ArrayList<>();
            for(var b:cached.result.bindings()){
                var restored=validate.apply(b);if(restored==null)break;bindings.add(restored);
            }
            if(bindings.size()==cached.result.bindings().size()){
                ready.add(rebind(cached.result,List.copyOf(bindings)));hits++;active.addAll(ids(cached.result));
            }
            if(System.nanoTime()>=deadline)break;
        }
        return ready;
    }
    static Set<String> ids(TurnoutGeometryCache.Result result){var ids=new HashSet<String>();result.bindings().forEach(b->ids.add(b.id));return ids;}
    static TurnoutGeometryCache.Result rebind(TurnoutGeometryCache.Result original,List<TurnoutBinding> bindings){
        var scene=new TurnoutScene();TurnoutGeometryCache.merge(scene,original.scene());
        Map<String,TurnoutBinding> owners=new HashMap<>();bindings.forEach(b->owners.put(b.id,b));
        scene.curves.replaceAll((key,mask)->{
            for(var b:bindings){var source=b.curves.get(key);if(source!=null)return new TurnoutBinding.CurveMask(source.curve(),mask.hidden(),source.owner(),mask.ties());}
            throw new IllegalStateException("Cached curve has no owner");
        });
        scene.movingParts.clear();
        for(var p:original.scene().movingParts)scene.movingParts.add(new MovableFrog.Part(p.bounds(),p.first(),p.second(),
            p.controls().stream().map(c->new MovableFrog.Control(owners.get(c.owner().id),c.branch(),c.first())).toList(),p.swingPoses()));
        return new TurnoutGeometryCache.Result(scene,bindings,0);
    }
    static long cost(TurnoutGeometryCache.Result result){
        long total=4096L*result.scene().blocks.size();
        for(var b:result.bindings()){total+=4096+b.details.retainedBytes();for(var mesh:b.meshes)total+=mesh.retainedBytes();}
        for(var p:result.scene().staticParts)total+=p.mesh().retainedBytes();
        for(var section:result.scene().sections){
            total+=144L*section.faceCount()+40L*section.samples.length;
            if(section.distant!=section)total+=96L*section.distant.faceCount();
        }
        for(var p:result.scene().movingParts){total+=p.first().retainedBytes()+p.second().retainedBytes();for(var pose:p.swingPoses())total+=pose.retainedBytes();}
        return total;
    }
}
