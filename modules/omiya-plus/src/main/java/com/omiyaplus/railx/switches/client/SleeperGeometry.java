package com.omiyaplus.railx.switches.client;

import net.minecraft.world.phys.Vec3;
import java.util.*;

final class SleeperGeometry {
    /** Identify whole connected rail solids before removing ties/clips. Individual
     * tie faces near a rail must not be mistaken for a rail foot. */
    static Set<Integer> removed(List<List<BladeMesh.Vertex>> polygons,List<RailRule> steel,SleeperLayout.Plan plan){
        return removed(polygons,steel,plan,null);
    }
    static Set<Integer> removed(List<List<BladeMesh.Vertex>> polygons,List<RailRule> steel,SleeperLayout.Plan plan,Vec3 blockAxis){
        Set<Integer> removed=new HashSet<>();
        for(var group:components(polygons)){
            var points=group.stream().flatMap(i->polygons.get(i).stream()).toList();
            boolean rail=steel.stream().anyMatch(r->{
                if(!r.matches(points))return false;
                var stats=points.stream().mapToDouble(v->r.path().project(v.position()).distance()).summaryStatistics();
                return stats.getMax()-stats.getMin()>.45;
            });
            // A flexi endpoint can carry a second stock rail outside the surveyed
            // branch. Recognise longitudinal steel in the baked block's own frame.
            if (!rail && blockAxis != null) {
                var along=points.stream().mapToDouble(v->v.position().dot(blockAxis)).summaryStatistics();
                var lateral=blockAxis.cross(new Vec3(0,1,0)).normalize();
                var across=points.stream().mapToDouble(v->v.position().dot(lateral)).summaryStatistics();
                rail=along.getMax()-along.getMin()>.45 && across.getMax()-across.getMin()<.4;
            }
            if(rail)continue;
            var bounds=TurnoutScene.meshBounds(List.of(points));
            if(plan.contains(bounds.getCenter()))removed.addAll(group);
        }
        return Set.copyOf(removed);
    }
    private static Collection<List<Integer>> components(List<List<BladeMesh.Vertex>> polygons){
        int[] parent=new int[polygons.size()];for(int i=0;i<parent.length;i++)parent[i]=i;
        Map<List<Long>,Integer> vertices=new HashMap<>();
        for(int i=0;i<polygons.size();i++)for(var v:polygons.get(i)){
            var p=v.position();var key=List.of(Math.round(p.x*100_000),Math.round(p.y*100_000),Math.round(p.z*100_000));
            var old=vertices.putIfAbsent(key,i);if(old!=null)parent[root(parent,i)]=root(parent,old);}
        Map<Integer,List<Integer>> groups=new HashMap<>();for(int i=0;i<parent.length;i++)groups.computeIfAbsent(root(parent,i),k->new ArrayList<>()).add(i);
        return groups.values();
    }
    private static int root(int[] parent,int i){while(parent[i]!=i){parent[i]=parent[parent[i]];i=parent[i];}return i;}
    static List<Integer> key(net.minecraft.client.renderer.block.model.BakedQuad quad){
        int[] data=quad.getVertices();List<Integer> key=new ArrayList<>(12);int stride=data.length/4;
        for(int i=0;i<4;i++)for(int j=0;j<3;j++)key.add(data[i*stride+j]);return List.copyOf(key);
    }
    static SleeperLayout.Plan plan(List<TurnoutBinding> bindings,Set<RailRoute> supported){
        List<SleeperLayout.District> districts=new ArrayList<>();
        for(var b:bindings)if(!b.crossingOnly&&b.style.detailed()&&Arrays.stream(b.routes).allMatch(supported::contains)){
            List<SleeperLayout.Route> routes=new ArrayList<>();
            for(var r:b.routes){double extent=r.oppositeFork&&r.length<=b.totalLength*2+6?r.length:b.totalLength;
                routes.add(new SleeperLayout.Route(r,0,Math.min(extent,b.surveyed.getOrDefault(r,0d))));}
            districts.add(new SleeperLayout.District(b.id,routes,b.routes[0].at(0).forward().add(b.routes[1].at(0).forward()).normalize()));}
        return SleeperLayout.plan(districts);
    }
    static List<List<BladeMesh.Vertex>> build(SleeperLayout.Tie tie,List<List<BladeMesh.Vertex>> source){
        return new Template(source).build(tie);
    }
    static final class Template {
        final List<List<BladeMesh.Vertex>> body=new ArrayList<>(),chairs=new ArrayList<>();
        final List<List<BladeMesh.Vertex>> neutralTop=new ArrayList<>(),seatTop=new ArrayList<>();
        final List<List<List<BladeMesh.Vertex>>> chairGroups=new ArrayList<>();
        final double min,max,zCenter,seatX,tileWidth,halfDepth;
        double neutralFrom,neutralWidth,topHeight;
        Template(List<List<BladeMesh.Vertex>> source){
            this(source,TrackGauge.STANDARD_HALF);
        }
        Template(List<List<BladeMesh.Vertex>> source,double gaugeHalf){
            seatX=.5-gaugeHalf;
            tileWidth=gaugeHalf>=.7?.5:.25;
            min=source.stream().flatMap(List::stream).mapToDouble(v->v.position().x).min().orElse(0);
            max=source.stream().flatMap(List::stream).mapToDouble(v->v.position().x).max().orElse(0);
            double zmin=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).min().orElse(0);
            double zmax=source.stream().flatMap(List::stream).mapToDouble(v->v.position().z).max().orElse(0);zCenter=(zmin+zmax)/2;halfDepth=(zmax-zmin)/2;
            if(max-min<1||zmax-zmin>.48)return;
            for(var group:components(source)){
                var polygons=group.stream().map(source::get).toList();var box=TurnoutScene.meshBounds(polygons);
                // Reuse the left seat pair at every actual rail. Stretch only
                // the bearer body, never spread its fasteners away from rails.
                if(box.getXsize()<.4&&box.getYsize()<.15){
                    if(box.getCenter().x<.5){var local=polygons.stream().map(p->p.stream().map(v->new BladeMesh.Vertex(v.position().add(-seatX,0,0),v.data(),v.texture())).toList()).toList();
                        chairs.addAll(local);chairGroups.add(local);}
                }else body.addAll(polygons);
            }
            // The centre of a normal tie has plain wood/concrete, while the
            // raised rail seat may contain painted baseplates and bolt pixels.
            // Preserve those two surfaces separately rather than tiling the seat.
            var tops=body.stream().filter(p->normal(p).y>.85).toList();
            topHeight=tops.stream().filter(p->crosses(p,seatX)).flatMap(List::stream)
                .mapToDouble(v->v.position().y).max().orElse(0);
            var central=tops.stream().filter(p->crosses(p,.5)).toList();
            double left=central.stream().flatMap(List::stream).mapToDouble(v->v.position().x).min().orElse(.5);
            double right=central.stream().flatMap(List::stream).mapToDouble(v->v.position().x).max().orElse(.5);
            neutralWidth=Math.min(tileWidth,2*Math.min(.5-left,right-.5)-.002);
            neutralFrom=.5-neutralWidth/2;
            if(neutralWidth>.05){
                for(var p:central){var q=slice(p,neutralFrom,neutralFrom+neutralWidth);
                    if(!q.isEmpty())neutralTop.add(q.stream().map(v->new BladeMesh.Vertex(new Vec3(v.position().x,topHeight,v.position().z),v.data(),v.texture())).toList());}
                for(var p:tops){var q=slice(p,seatX-.2,seatX+.2);
                    if(!q.isEmpty())seatTop.add(q);}
            }
        }
        List<List<BladeMesh.Vertex>> build(SleeperLayout.Tie tie){
            return build(tie,List.of());
        }
        List<List<BladeMesh.Vertex>> build(SleeperLayout.Tie tie,List<FlangeCut> cuts){
            List<List<BladeMesh.Vertex>> result=new ArrayList<>();
            build(tie,cuts,result,result,result);
            return result;
        }
        void build(SleeperLayout.Tie tie,List<FlangeCut> cuts,List<List<BladeMesh.Vertex>> result,
                   List<List<BladeMesh.Vertex>> seats,List<List<BladeMesh.Vertex>> fasteners){
            if(body.isEmpty())return;
            // Use the flat section under a rail seat at its original texel density.
            // A switch bearer has one level top: scaling a two-seat concrete tie
            // stretches its humps and gray seat patches across the entire district.
            double tile=tileWidth,start=seatX-tile/2;
            for(double x=-tie.length()/2;x<tie.length()/2-1e-6;x+=tile){
                double width=Math.min(tile,tie.length()/2-x),offset=x;
                for(var p:body){if(!neutralTop.isEmpty()&&normal(p).y>.85)continue;
                    var q=BladeMesh.clip(p,v->v.position().x-start,true);
                    q=BladeMesh.clip(q,v->start+width-v.position().x,true);
                    if(!q.isEmpty())result.add(q.stream().map(v->place(tie,v,offset+v.position().x-start)).toList());}
            }
            if(!neutralTop.isEmpty())for(double x=-tie.length()/2;x<tie.length()/2-1e-6;x+=neutralWidth){
                double width=Math.min(neutralWidth,tie.length()/2-x),offset=x;
                for(var p:neutralTop){var q=slice(p,neutralFrom,neutralFrom+width);
                    if(!q.isEmpty())result.add(q.stream().map(v->place(tie,v,offset+v.position().x-neutralFrom)).toList());}
            }
            for(int side:new int[]{-1,1})for(var cap:MeshClip.caps(body,
                new MeshClip.Plane(new Vec3(1,0,0),-seatX),new Vec3(side,0,0)))
                result.add(cap.stream().map(v->place(tie,v,side*tie.length()/2)).toList());
            var nearby=cuts.stream().filter(c->c.bounds().intersects(tie.bounds())).toList();
            // Seat textures use the actual steel position and direction, just
            // like the 3D chairs. Clip to the bearer outline on oblique rails.
            for(var seat:tie.seats())for(var p:seatTop){
                var q=p.stream().map(v->new BladeMesh.Vertex(seat.center().add(0,3/16d,0)
                    .add(seat.lateral().scale(v.position().x-seatX)).add(seat.up().scale(topHeight-.12890625+.0008))
                    .add(seat.forward().scale(v.position().z-zCenter)),v.data(),v.texture())).toList();
                for(int sign:new int[]{-1,1})q=BladeMesh.clip(q,v->tie.length()/2-sign*v.position().subtract(tie.center()).dot(tie.lateral()),true);
                for(int sign:new int[]{-1,1})q=BladeMesh.clip(q,v->halfDepth-sign*v.position().subtract(tie.center()).dot(tie.forward()),true);
                if(!q.isEmpty())seats.addAll(FlangeCut.apply(q,nearby));
            }
            for(var seat:tie.seats())for(var group:chairGroups){
                var placed=group.stream().map(p->p.stream().map(v->new BladeMesh.Vertex(seat.center().add(0,3/16d,0)
                    .add(seat.lateral().scale(v.position().x)).add(seat.up().scale(v.position().y-.12890625))
                    .add(seat.forward().scale(v.position().z-zCenter)),v.data(),v.texture())).toList()).toList();
                var box=TurnoutScene.meshBounds(placed);
                boolean blocked=tie.seats().stream().filter(other->other!=seat&&other.center().distanceToSqr(seat.center())<1)
                    .anyMatch(other->{
                        var across=placed.stream().flatMap(List::stream).mapToDouble(v->v.position().subtract(other.center()).dot(other.lateral())).summaryStatistics();
                        return across.getMin()<.15&&across.getMax()>-.15;
                    });
                // A fastening is a whole part: omit it at a flange channel rather
                // than leaving an open, clipped fragment across the wheel path.
                if(!blocked&&nearby.stream().noneMatch(c->c.bounds().intersects(box)&&placed.stream().anyMatch(p->intersects(p,c))))fasteners.addAll(placed);
            }
        }
        private static Vec3 normal(List<BladeMesh.Vertex> p){
            Vec3 n=Vec3.ZERO;for(int i=1;i+1<p.size();i++)n=n.add(p.get(i).position().subtract(p.getFirst().position())
                .cross(p.get(i+1).position().subtract(p.getFirst().position())));return n.normalize();
        }
        private static boolean crosses(List<BladeMesh.Vertex> p,double x){return p.stream().mapToDouble(v->v.position().x).min().orElse(x)<x
            &&p.stream().mapToDouble(v->v.position().x).max().orElse(x)>x;}
        private static List<BladeMesh.Vertex> slice(List<BladeMesh.Vertex> p,double from,double to){
            return BladeMesh.clip(BladeMesh.clip(p,v->v.position().x-from,true),v->to-v.position().x,true);
        }
        private boolean intersects(List<BladeMesh.Vertex> polygon,FlangeCut cut){
            var inside=polygon;for(var plane:cut.planes()){inside=BladeMesh.clip(inside,v->plane.distance(v.position()),true);if(inside.size()<3)return false;}
            return true;
        }
        private BladeMesh.Vertex place(SleeperLayout.Tie tie,BladeMesh.Vertex v,double across){var local=v.position();
            return new BladeMesh.Vertex(tie.center().add(0,3/16d,0).add(tie.lateral().scale(across))
                .add(tie.up().scale(local.y-.12890625)).add(tie.forward().scale(local.z-zCenter)),v.data(),v.texture());}
    }
    static boolean supported(List<List<BladeMesh.Vertex>> source){
        if(source.isEmpty())return false;var b=TurnoutScene.meshBounds(source);return b.getXsize()>1&&b.getZsize()<.48&&!new Template(source).body.isEmpty();
    }
}
