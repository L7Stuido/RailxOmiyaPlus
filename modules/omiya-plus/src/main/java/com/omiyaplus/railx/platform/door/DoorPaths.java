package com.omiyaplus.railx.platform.door;

import com.omiyaplus.railx.platform.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Ordered runs split at branches. Only explicit node connections connect a station. */
public final class DoorPaths {
    public record Segment(PlatformCurve curve,boolean reverse) {}
    public record Path(List<Segment> segments,boolean loop) {}
    public record Point(Vec3 position,Vec3 tangent,UUID curve,double t,boolean reverse,double distance) {}
    public static Vec3 position(PlatformCurve curve,double t,DoorConfig config){
        var frame=PlatformFrame.of(curve.tangent(t),curve.normal(t));
        return curve.position(t).add(frame.right().scale(config.lateral()*(curve.style()==1?-1:1)))
            .add(frame.up().scale(PlatformGeometry.TOP+config.height()));
    }
    public static Vec3 tangent(PlatformCurve curve,double t,DoorConfig config){
        Vec3 delta=position(curve,Math.min(1,t+1e-4),config).subtract(position(curve,Math.max(0,t-1e-4),config));
        return new Vec3(delta.x,0,delta.z).normalize();
    }
    public static List<Path> paths(Collection<PlatformCurve> curves,BlockPos start) {
        Map<BlockPos,List<PlatformCurve>> adj=new TreeMap<>(Comparator.comparingLong(BlockPos::asLong));
        for(var c:curves){adj.computeIfAbsent(c.start(),k->new ArrayList<>()).add(c);adj.computeIfAbsent(c.end(),k->new ArrayList<>()).add(c);}
        Set<BlockPos> nodes=new HashSet<>();var q=new ArrayDeque<BlockPos>();nodes.add(start);q.add(start);
        while(!q.isEmpty()){var node=q.remove();for(var c:adj.getOrDefault(node,List.of())){
            var other=c.start().equals(node)?c.end():c.start();if(nodes.add(other))q.add(other);}}
        adj.values().forEach(a->a.sort(Comparator.comparing(c->c.id().toString())));
        Set<UUID> used=new HashSet<>();List<Path> paths=new ArrayList<>();
        for(var node:adj.keySet())if(nodes.contains(node)&&adj.get(node).size()!=2)
            for(var edge:adj.get(node))if(!used.contains(edge.id()))paths.add(walk(adj,node,edge,used));
        for(var node:adj.keySet())if(nodes.contains(node))for(var edge:adj.get(node))
            if(!used.contains(edge.id()))paths.add(walk(adj,node,edge,used));
        return List.copyOf(paths);
    }
    private static Path walk(Map<BlockPos,List<PlatformCurve>> adj,BlockPos start,PlatformCurve first,Set<UUID> used) {
        var out=new ArrayList<Segment>();BlockPos node=start;PlatformCurve edge=first;
        while(used.add(edge.id())){
            boolean reverse=edge.end().equals(node);out.add(new Segment(edge,reverse));
            node=reverse?edge.start():edge.end();
            if(node.equals(start)||adj.get(node).size()!=2)break;
            edge=adj.get(node).get(0).id().equals(edge.id())?adj.get(node).get(1):adj.get(node).get(0);
        }
        return new Path(List.copyOf(out),node.equals(start));
    }
    public static List<Point> sample(Path path,DoorConfig config) {
        List<Point> out=new ArrayList<>();double distance=0;Vec3 last=null,lastTangent=null;
        for(var segment:path.segments) {
            var curve=segment.curve;boolean reverse=segment.reverse;
            // Include each owning node's half-metre, keeping distance continuous at native seams.
            int steps=curve.samples();
            for(int i=-1;i<=steps+1;i++){
                double t=Math.clamp(i/(double)steps,0,1);if(reverse)t=1-t;
                Vec3 tangent=curve.tangent(t).scale(reverse?-1:1);
                double ext=i<0?-.5:i>steps?.5:0;
                if(!curve.nativeCurve()&&ext!=0)continue;
                var frame=PlatformFrame.of(curve.tangent(t),curve.normal(t));
                Vec3 point=curve.position(t).add(tangent.scale(ext))
                    .add(frame.right().scale(config.lateral()*(curve.style()==1?-1:1)))
                    .add(frame.up().scale(PlatformGeometry.TOP+config.height()));
                if(last!=null){
                    double delta=last.distanceTo(point);if(delta<1e-6)continue;
                    if(lastTangent.dot(tangent)<.85)throw new IllegalArgumentException("站台节点切线不连续，请拆分铺门路径");
                    distance+=delta;
                }
                Vec3 horizontal=tangent(curve,t,config).scale(reverse?-1:1);
                out.add(new Point(point,horizontal,curve.id(),t,reverse,distance));last=point;lastTangent=tangent;
            }
        }
        if(out.size()<2)throw new IllegalArgumentException("站台路径过短");
        return out;
    }
    public static Point at(List<Point> points,double distance) {
        int lo=0,hi=points.size()-1;
        while(lo+1<hi){int m=(lo+hi)>>>1;if(points.get(m).distance<distance)lo=m;else hi=m;}
        Point a=points.get(lo),b=points.get(hi);double f=Math.clamp((distance-a.distance)/(b.distance-a.distance),0,1);
        boolean same=a.curve.equals(b.curve);Point owner=f<.5?a:b;
        return new Point(a.position.lerp(b.position,f),a.tangent.lerp(b.tangent,f).normalize(),owner.curve,
            same?a.t+(b.t-a.t)*f:owner.t,owner.reverse,distance);
    }
    public static List<DoorInstance> reposition(Collection<PlatformCurve> curves,List<DoorInstance> doors,DoorConfig config) {
        Map<UUID,PlatformCurve> lookup=new HashMap<>();curves.forEach(c->lookup.put(c.id(),c));
        List<DoorInstance> result=new ArrayList<>();
        for(var d:doors){
            var c=lookup.get(d.curve);if(c==null)throw new IllegalArgumentException("路径已拆除，请重新排布");
            Vec3 origin=position(c,d.parameter,config);
            Vec3 along=tangent(c,d.parameter,config).scale((d.reversed?-1:1)*(config.reverse()?-1:1));
            var replacement=new DoorInstance(d.id,d.curve,d.parameter,d.reversed,d.end,origin,along,d.end?config.endModel():config.middleModel(),d.mirrored);
            replacement.motion=replacement.model.equals(d.model)?d.motion:d.motion.copyScalar();result.add(replacement);
        }
        return mirrorEnds(curves,result,config);
    }
    /** End model convention: opening on local -X. Reflect X at the opposite terminal,
     * keeping model Z (the platform-facing side), UVs, animation and collision together. */
    public static List<DoorInstance> mirrorEnds(Collection<PlatformCurve> curves,List<DoorInstance> doors,DoorConfig config){
        Map<UUID,PlatformCurve> lookup=new HashMap<>();Map<BlockPos,Integer> degree=new HashMap<>();
        for(var c:curves){lookup.put(c.id(),c);degree.merge(c.start(),1,Integer::sum);degree.merge(c.end(),1,Integer::sum);}
        Map<UUID,Boolean> mirrors=new HashMap<>();Set<UUID> visited=new HashSet<>();
        for(var seed:doors){
            var curve=lookup.get(seed.curve);if(curve==null||visited.contains(seed.curve))continue;
            for(var path:paths(curves,curve.start())){
                Map<UUID,Double> order=new HashMap<>();Map<UUID,Boolean> reverse=new HashMap<>();
                for(int i=0;i<path.segments.size();i++){
                    var s=path.segments.get(i);visited.add(s.curve.id());order.put(s.curve.id(),(double)i);reverse.put(s.curve.id(),s.reverse);
                }
                var ends=doors.stream().filter(d->d.end&&order.containsKey(d.curve))
                    .sorted(Comparator.comparingDouble(d->order.get(d.curve)+(reverse.get(d.curve)?1-d.parameter:d.parameter))).toList();
                if(path.loop||ends.isEmpty())continue;
                var a=path.segments.getFirst();var b=path.segments.getLast();
                boolean first=degree.get(a.reverse?a.curve.end():a.curve.start())==1;
                boolean last=degree.get(b.reverse?b.curve.start():b.curve.end())==1;
                if(first&&last&&ends.size()==1){
                    // A retained single end after editing: use ordered segment/parameter
                    // progress instead of sampling, so a temporarily discontinuous path
                    // cannot make the topology update throw on the server tick.
                    var d=ends.getFirst();double progress=order.get(d.curve)+(reverse.get(d.curve)?1-d.parameter:d.parameter);
                    double total=path.segments.size();first=progress<total/2;last=!first;
                }
                if(first)mirrors.put(ends.getFirst().id,!config.reverse());
                if(last)mirrors.put(ends.getLast().id,config.reverse());
            }
        }
        var result=new ArrayList<DoorInstance>();
        for(var d:doors){
            boolean mirrored=mirrors.getOrDefault(d.id,d.mirrored);
            if(mirrored==d.mirrored){result.add(d);continue;}
            var next=new DoorInstance(d.id,d.curve,d.parameter,d.reversed,d.end,d.origin,d.along,d.model,mirrored);
            next.motion=next.model.equals(d.model)?d.motion:d.motion.copyScalar();result.add(next);
        }
        return List.copyOf(result);
    }
    public static List<DoorInstance> place(Collection<PlatformCurve> curves,BlockPos root,DoorConfig config) {
        List<DoorInstance> result=new ArrayList<>();
        Map<BlockPos,Integer> degree=new HashMap<>();
        for(var c:curves){degree.merge(c.start(),1,Integer::sum);degree.merge(c.end(),1,Integer::sum);}
        var runs=paths(curves,root);
        if(config.count()>0&&(runs.size()!=1||runs.getFirst().loop))
            throw new IllegalArgumentException("固定门数量需使用一条无分叉、非环形的站台；可连接多个节点");
        for(var path:runs){
            var points=sample(path,config);double length=points.getLast().distance;
            double width=Math.max(required(config.endModel()).width,required(config.middleModel()).width);
            double margin=Math.max(config.margin(),width/2),usable=length-margin*2;
            if(usable<config.spacing())throw new IllegalArgumentException("此支路不足两扇端门，请使用更短模型或延长站台");
            int intervals=config.count()>0?config.count()-1:(int)Math.floor(usable/config.spacing());
            double span=intervals*config.spacing();
            if(config.count()>0&&span>usable+1e-7)
                throw new IllegalArgumentException("指定门数量与间距超出站台长度，请减少数量或间距");
            // Use distance along the sampled baseline across all nodes, not the endpoint chord.
            double start=(length-span)/2+(config.count()>0?0:config.shift());
            if(start<width/2||start+intervals*config.spacing()>length-width/2)throw new IllegalArgumentException("起点偏移使门超出站台");
            var first=path.segments.getFirst();var last=path.segments.getLast();
            boolean startTerminal=degree.getOrDefault(first.reverse?first.curve.end():first.curve.start(),0)==1;
            boolean endTerminal=degree.getOrDefault(last.reverse?last.curve.start():last.curve.end(),0)==1;
            for(int i=0;i<=intervals;i++){
                var p=at(points,start+i*config.spacing());
                boolean end=!path.loop&&(i==0&&startTerminal||i==intervals&&endTerminal);
                Vec3 direction=p.tangent.scale(config.reverse()?-1:1);
                var d=new DoorInstance(UUID.randomUUID(),p.curve,p.t,p.reverse,end,p.position,direction,end?config.endModel():config.middleModel(),end&&((i==0)^config.reverse()));
                // A rigid door must stay above the deck; small radius cannot be hidden by bending its collision.
                var model=required(d.model);double half=model.width/2;
                for(double s:new double[]{-half,0,half}){
                    var support=at(points,Math.clamp(p.distance+s,0,length)).position;
                    if(support.distanceTo(p.position.add(p.tangent.scale(s)))>.20)
                        throw new IllegalArgumentException("门模型太长，曲率偏差超过 0.20 m，请使用短门");
                }
                result.add(d);if(result.size()>256)throw new IllegalArgumentException("每组最多 256 门");
            }
        }
        if(result.isEmpty())throw new IllegalArgumentException("请先连接站台节点");
        return result;
    }
    static DoorModel required(String id){var m=DoorAssets.model(id);if(m==null)throw new IllegalArgumentException("模型尚未上传: "+id);return m;}
}

