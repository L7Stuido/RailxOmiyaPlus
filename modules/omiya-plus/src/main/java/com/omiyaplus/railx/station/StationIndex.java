package com.omiyaplus.railx.station;

import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** Placed geometry survives unloading the controller. Broad phase uses occupied chunk sections. */
public final class StationIndex {
    private final Map<BlockPos,StationSpan> spans=new LinkedHashMap<>();
    private final Map<Long,Set<StationSpan>> nearby=new HashMap<>();
    private final Map<BlockPos,Map<Integer,List<Piece>>> treads=new HashMap<>();
    // Each collision box is local to a short piece of railing; queries only visit occupied sections.
    private final Map<Long,List<FencePiece>> fenceSections=new HashMap<>();
    private record FencePiece(BlockPos owner, AABB box, VoxelShape shape) {}
    private record Piece(AABB bounds,VoxelShape shape){}
    private final Map<BlockPos,LinkedHashSet<BlockPos>> incident=new HashMap<>();
    private final Map<Long,Set<BlockPos>> byChunk=new HashMap<>();
    public boolean hasNode(BlockPos node){return incident.containsKey(node);}
    public StationSpan firstLink(BlockPos node){
        var ids=incident.get(node);return ids==null?null:spans.get(ids.getFirst());
    }
    public List<StationSpan> links(BlockPos node){
        var ids=incident.get(node);return ids==null?List.of():ids.stream().map(spans::get).toList();
    }
    public Set<BlockPos> nodesIn(long chunk){return byChunk.getOrDefault(chunk,Set.of());}
    public BlockPos freeKey(BlockPos preferred){
        BlockPos key=preferred;
        while(spans.containsKey(key))key=key.east();
        return key;
    }
    private void attach(BlockPos pos,BlockPos id){
        incident.computeIfAbsent(pos,k->new LinkedHashSet<>()).add(id);
        byChunk.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(pos),k->new HashSet<>()).add(pos);
    }
    private void detach(BlockPos pos,BlockPos id){
        var ids=incident.get(pos);
        if(ids==null||!ids.remove(id)||!ids.isEmpty())return;
        incident.remove(pos);
        long chunk=net.minecraft.world.level.ChunkPos.asLong(pos);
        var nodes=byChunk.get(chunk);nodes.remove(pos);if(nodes.isEmpty())byChunk.remove(chunk);
    }
    public Collection<StationSpan> near(BlockPos p){return nearby.getOrDefault(SectionPos.asLong(p),Set.of());}
    public Collection<StationSpan> all(){return Collections.unmodifiableCollection(spans.values());}
    public StationSpan get(BlockPos pos){return spans.get(pos);}
    public void remove(BlockPos pos){
        var removed=spans.remove(pos);if(removed==null)return;
        detach(removed.nodeA(),pos);detach(removed.nodeB(),pos);
        if(removed.kind().railing()) fenceSections.values().removeIf(list -> {
            list.removeIf(piece -> piece.owner().equals(pos));
            return list.isEmpty();
        });
        treads.remove(pos);
        nearby.values().removeIf(list->{list.removeIf(s->s.control().equals(pos));return list.isEmpty();});
    }
    public void put(StationSpan s){
        if(s.equals(get(s.control())))return;
        if(spans.size()>=1024 && get(s.control())==null)throw new IllegalArgumentException("设施数量已达上限");
        remove(s.control());spans.put(s.control(),s);
        attach(s.nodeA(),s.control());attach(s.nodeB(),s.control());
        if(s.kind().railing()) {
            indexFence(s);
            return;
        }
        if(s.kind()==StationSpan.Kind.CANOPY)return;
        var axis=s.along();int n=s.modules();
        for(int i=0;i<n;i++){
            Vec3 a=s.at(i/(double)n),b=s.at((i+1d)/n);
            if(i==0)a=a.subtract(axis.scale(s.landing()));
            if(i==n-1)b=b.add(axis.scale(s.landing()));
            AABB box=new AABB(a,b).inflate(s.halfWidth()+.3,1.25,s.halfWidth()+.3);
            for(int x=sec(box.minX);x<=sec(box.maxX);x++)for(int y=sec(box.minY);y<=sec(box.maxY);y++)for(int z=sec(box.minZ);z<=sec(box.maxZ);z++)
                nearby.computeIfAbsent(SectionPos.asLong(x,y,z),k->new HashSet<>()).add(s);
        }
    }
    private void indexFence(StationSpan span) {
        int count = span.modules();
        for(int i=0;i<count;i++) {
            Vec3 a=span.at(i/(double)count), b=span.at((i+1d)/count);
            int steps=Math.max(1,(int)Math.ceil(a.distanceTo(b)*4));
            for(int j=0;j<steps;j++) {
                var from=a.lerp(b,j/(double)steps);
                var to=a.lerp(b,(j+1d)/steps);
                AABB box=new AABB(from,to).inflate(.06,0,.06).expandTowards(0,.95,0);
                var piece=new FencePiece(span.control(),box,Shapes.create(box));
                for(int x=sec(box.minX);x<=sec(box.maxX);x++)
                    for(int y=sec(box.minY);y<=sec(box.maxY);y++)
                        for(int z=sec(box.minZ);z<=sec(box.maxZ);z++)
                            fenceSections.computeIfAbsent(SectionPos.asLong(x,y,z),k->new ArrayList<>()).add(piece);
            }
        }
    }
    private List<Piece> tread(StationSpan s,int i){
        int count=s.modules()*8;
        double pitch=s.run()/count,rise=(s.b().y-s.a().y)/count,width=s.halfWidth();
        List<Piece> out=new ArrayList<>();
        if(i==-1)strip(out,s,-s.landing(),0,-width,width,-.18,0);
        else if(i==count)strip(out,s,s.run(),s.run()+s.landing(),-width,width,s.b().y-s.a().y-.18,s.b().y-s.a().y);
        else{
            double top=(i+1)*rise;
            strip(out,s,i*pitch,(i+1)*pitch,-width,width,top-rise-.20,top);
            for(int side:new int[]{-1,1}){
                double edge=side*(width+(s.kind()==StationSpan.Kind.ESCALATOR?.12:-.06));
                strip(out,s,i*pitch,(i+1)*pitch,edge-.04,edge+.04,s.kind()==StationSpan.Kind.ESCALATOR?top-.05:top+.78,top+.95);
            }
        }
        return out;
    }
    // Clip the oriented footprint into narrow X strips; diagonal stairs keep a walkable edge.
    private void strip(List<Piece> out,StationSpan s,double start,double end,double left,double right,double bottom,double top){
        if((s.cant()!=0||s.cantB()!=0) && right-left>.25){
            for(double band=left;band<right;band+=.25)strip(out,s,start,end,band,Math.min(right,band+.25),bottom,top);
            return;
        }
        double tilt=s.crossRise((left+right)*.5,(start+end)*.5/s.run());
        bottom+=tilt;top+=tilt;
        Vec3 u=s.along(),v=new Vec3(u.z,0,-u.x);
        Vec3[] p={s.a().add(u.scale(start)).add(v.scale(left)),s.a().add(u.scale(end)).add(v.scale(left)),
            s.a().add(u.scale(end)).add(v.scale(right)),s.a().add(u.scale(start)).add(v.scale(right))};
        double minX=Arrays.stream(p).mapToDouble(q->q.x).min().orElseThrow(),maxX=Arrays.stream(p).mapToDouble(q->q.x).max().orElseThrow();
        for(int x=Mth.floor(minX*8);x<Mth.ceil(maxX*8);x++){
            double lo=Math.max(minX,x/8d),hi=Math.min(maxX,(x+1)/8d),zMin=Double.POSITIVE_INFINITY,zMax=Double.NEGATIVE_INFINITY;
            for(int i=0;i<4;i++){
                Vec3 a=p[i],b=p[(i+1)%4];
                if(a.x>=lo&&a.x<=hi){zMin=Math.min(zMin,a.z);zMax=Math.max(zMax,a.z);}
                for(double bound:new double[]{lo,hi})if((a.x<bound)!=(b.x<bound)){
                    double z=a.z+(b.z-a.z)*(bound-a.x)/(b.x-a.x);zMin=Math.min(zMin,z);zMax=Math.max(zMax,z);
                }
            }
            if(zMax<=zMin)continue;
            AABB box=new AABB(lo,s.a().y+bottom,zMin,hi,s.a().y+top,zMax);
            out.add(new Piece(box,Shapes.create(box)));
        }
    }
    private static int sec(double x){return Mth.floor(x)>>4;}
    public void collisions(AABB box,List<VoxelShape> out){
        if(nearby.isEmpty() && fenceSections.isEmpty())return;
        int x0=sec(box.minX),x1=sec(box.maxX),y0=sec(box.minY),y1=sec(box.maxY),z0=sec(box.minZ),z1=sec(box.maxZ);
        if(!fenceSections.isEmpty()) {
            java.util.function.Consumer<List<FencePiece>> collect = pieces -> {
                for(var piece:pieces) if(piece.box().intersects(box)) out.add(piece.shape());
            };
            if((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>4096) fenceSections.values().forEach(collect);
            else for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++) {
                var pieces=fenceSections.get(SectionPos.asLong(x,y,z));
                if(pieces!=null) collect.accept(pieces);
            }
        }
        Collection<StationSpan> candidates;
        if(x0==x1&&y0==y1&&z0==z1)candidates=nearby.getOrDefault(SectionPos.asLong(x0,y0,z0),Set.of());
        else if((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>4096)candidates=spans.values();
        else{
            candidates=new HashSet<>();
            for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)
                candidates.addAll(nearby.getOrDefault(SectionPos.asLong(x,y,z),Set.of()));
        }
        for(var s:candidates){
            if(s.kind().curved())continue;
            Vec3 center=box.getCenter().subtract(s.a()),dir=s.along();
            double radius=(box.getXsize()*Math.abs(dir.x)+box.getZsize()*Math.abs(dir.z))*.5+.15;
            double lateralRadius=(box.getXsize()*Math.abs(dir.z)+box.getZsize()*Math.abs(dir.x))*.5;
            if(Math.abs(center.x*dir.z-center.z*dir.x)>s.halfWidth()+lateralRadius+.4)continue;
            double along=center.dot(dir),pitch=s.run()/(s.modules()*8);
            if(along+radius < -s.landing() || along-radius>s.run()+s.landing())continue;
            int count=s.modules()*8,first=Math.clamp(Mth.floor((along-radius)/pitch),-1,count),last=Math.clamp(Mth.floor((along+radius)/pitch),-1,count);
            var cached=treads.computeIfAbsent(s.control(),unused->new HashMap<>());
            for(int i=first;i<=last;i++)for(var piece:cached.computeIfAbsent(i,step->tread(s,step)))
                if(piece.bounds.intersects(box))out.add(piece.shape);
        }
    }
    public ListTag save(){var list=new ListTag();spans.values().forEach(s->list.add(s.save()));return list;}
    public void load(ListTag list){
        if(list.size()>1024)throw new IllegalArgumentException("站内设施数量过多");
        Set<BlockPos> keep=new HashSet<>();
        for(int i=0;i<list.size();i++){var s=StationSpan.read(list.getCompound(i));keep.add(s.control());put(s);}
        for(var p:List.copyOf(spans.keySet()))if(!keep.contains(p))remove(p);
    }
}
