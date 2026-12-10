package com.omiyaplus.railx.switches.client;

import net.minecraft.core.BlockPos;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Worker-owned, content-addressed component cache. No worlds, graph edges or animations are retained. */
final class TurnoutGeometryCache {
    static final int VERSION=23, MAX_ENTRY=48*1024*1024;
    static final long MEMORY_LIMIT=64L*1024*1024, DISK_LIMIT=256L*1024*1024;
    private final LinkedHashMap<String,byte[]> memory=new LinkedHashMap<>(16,.75f,true);
    private final Path directory;
    private long bytes;
    volatile long hits,diskHits,misses,invalid,storedBytes;
    TurnoutGeometryCache(Path directory){this.directory=directory.resolve("v"+VERSION);}
    private record Hint(String context,String key,double x,double y,double z) {}
    private final LinkedHashMap<String,Hint> hints=new LinkedHashMap<>();
    private boolean indexed;
    private static String contextKey(String context) {
        return HexFormat.of().formatHex(sha().digest(context.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    private void loadIndex() {
        if(indexed)return;
        indexed=true;
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(directory.resolve("locations.idx"))))){
            int count=GeometryCodec.count(in,256);
            for(int i=0;i<count;i++){
                var hint=new Hint(in.readUTF(),in.readUTF(),in.readDouble(),in.readDouble(),in.readDouble());
                if(hint.key.matches("[0-9a-f]{64}")) hints.put(hint.key,hint);
            }
        }catch(IOException ignored){ }
    }
    private void index(String context,String key, List<TurnoutBinding> bindings) {
        loadIndex();
        if(hints.containsKey(key) || bindings.isEmpty())return;
        var box=bindings.getFirst().bounds;
        for(var binding:bindings)box=box.minmax(binding.bounds);
        var center=box.getCenter();
        hints.put(key,new Hint(contextKey(context),key,center.x,center.y,center.z));
        while(hints.size()>256)hints.pollFirstEntry();
        Path temp=null;
        try{
            Files.createDirectories(directory); temp=Files.createTempFile(directory,"locations",".tmp");
            try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
                out.writeInt(hints.size());
                for(var hint:hints.values()){
                    out.writeUTF(hint.context);out.writeUTF(hint.key);out.writeDouble(hint.x);out.writeDouble(hint.y);out.writeDouble(hint.z);
                }
            }
            try{Files.move(temp,directory.resolve("locations.idx"),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,directory.resolve("locations.idx"),StandardCopyOption.REPLACE_EXISTING);}
        }catch(IOException ignored){}finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
    }
    void prefetch(String context,net.minecraft.world.phys.Vec3 camera) {
        loadIndex();
        String world=contextKey(context);
        for(var hint:hints.reversed().values().stream().filter(h->h.context.equals(world) && camera.distanceToSqr(h.x,h.y,h.z)<96*96)
            .sorted(Comparator.comparingDouble(h->camera.distanceToSqr(h.x,h.y,h.z))).limit(4).toList()){
            try{read(hint.key);}catch(IOException ignored){ /* The verified lookup will retry and repair the entry. */ }
        }
    }
    record Result(TurnoutScene scene,List<TurnoutBinding> bindings,int rejected){}

    Result build(TurnoutScene.Prepared input,String context){
        var combined=new TurnoutScene();List<TurnoutBinding> ready=new ArrayList<>();int rejected=0;
        for(var originals:components(input.bindings)){
            var part=new TurnoutScene.Prepared(input,originals);String key=null;Result result=null;
            try{key=key(part,context);byte[] data=read(key);if(data!=null){result=decode(data,part);hits++;}}
            catch(IOException|RuntimeException e){invalid++;if(key!=null)forget(key);}
            if(result==null){
                misses++;var scene=TurnoutScene.build(part);
                var accepted=part.bindings.stream().filter(b->b.crossingOnly||!b.meshes[0].isEmpty()&&!b.meshes[1].isEmpty()).toList();
                if(accepted.size()!=part.bindings.size())scene=accepted.isEmpty()?new TurnoutScene():TurnoutScene.build(new TurnoutScene.Prepared(part,accepted));
                result=new Result(scene,accepted,part.bindings.size()-accepted.size());
                // Rejected / incomplete model inputs are retried after resource or topology changes.
                if(key!=null&&result.rejected==0)try{put(key,encode(result,part));}catch(IOException|RuntimeException e){invalid++;}
            }
            if(key!=null && result.rejected==0)index(context,key,result.bindings);
            var sections = new TurnoutSection.Builder();
            for(var block:result.scene.staticParts) sections.add(block.mesh(),0,block.detail());
            for(var binding:result.bindings) sections.add(binding.details,0,TurnoutSection.Detail.STRUCTURE);
            result.scene.sections.addAll(sections.finish());
            merge(combined,result.scene);combined.components.add(result);ready.addAll(result.bindings);rejected+=result.rejected;
        }
        return new Result(combined,List.copyOf(ready),rejected);
    }
    static List<List<TurnoutBinding>> components(List<TurnoutBinding> bindings){
        List<List<TurnoutBinding>> groups=new ArrayList<>();
        for(var b:bindings){List<TurnoutBinding> joined=new ArrayList<>();joined.add(b);
            for(var it=groups.iterator();it.hasNext();){var group=it.next();if(group.stream().anyMatch(other->other.bounds.intersects(b.bounds)
                ||!Collections.disjoint(other.blockStates.keySet(),b.blockStates.keySet())||!Collections.disjoint(other.curves.keySet(),b.curves.keySet()))){joined.addAll(group);it.remove();}}
            joined.sort(Comparator.comparing(x->x.id));groups.add(joined);
        }return groups;
    }
    static void merge(TurnoutScene into,TurnoutScene from){
        into.guardRows.addAll(from.guardRows);into.blocks.putAll(from.blocks);into.flexi.addAll(from.flexi);into.curves.putAll(from.curves);into.staticParts.addAll(from.staticParts);into.movingParts.addAll(from.movingParts);
        into.sections.addAll(from.sections);
        into.frogs+=from.frogs;into.diamonds+=from.diamonds;into.attachments+=from.attachments;into.sleepers+=from.sleepers;
    }
    static String key(TurnoutScene.Prepared p,String context)throws IOException{
        var digest=sha();var codec=new GeometryCodec(p.sprites);
        try(var out=new DataOutputStream(new BufferedOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest)))){
            out.writeInt(VERSION);out.writeUTF(context);out.writeBoolean(p.frogs);out.writeDouble(p.joinDistance);codec.palette(out);
            for(var b:p.bindings){out.writeUTF(b.id);out.writeInt(b.style.ordinal());
                out.writeBoolean(b.plan.modelWidth()); out.writeInt(b.plan.guards().size());
                for (var g : new TreeMap<>(b.plan.guards()).entrySet()) {
                    out.writeLong(g.getKey()); out.writeInt(g.getValue().start()); out.writeInt(g.getValue().end()); out.writeInt(g.getValue().flags());
                }out.writeBoolean(b.crossingOnly);GeometryCodec.box(out,b.bounds);
                for(var path:b.paths){out.writeInt(path.side);out.writeDouble(path.start);out.writeDouble(path.length);out.writeDouble(path.halfWidth);out.writeDouble(path.gap);out.writeDouble(path.throwDistance);}
                for(var route:b.routes){route.fingerprint(out);out.writeDouble(b.surveyed.getOrDefault(route,0d));}
            }
            for(var entry:p.blocks.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()){
                var b=entry.getValue();out.writeLong(b.pos().asLong());GeometryCodec.vector(out,b.center());out.writeInt(b.axes().size());
                for(var m:b.axes())for(float f:m.get(new float[16]))out.writeFloat(f);out.writeInt(b.quads().size());for(var q:b.quads())codec.quad(out,q);
            }
            Map<List<net.minecraft.client.renderer.block.model.BakedQuad>,Integer> models = new IdentityHashMap<>();
            for(var entry:p.curves.entrySet().stream().sorted(Comparator.comparing(e->e.getKey().toString())).toList()){
                out.writeLong(entry.getKey().owner().asLong());out.writeLong(entry.getKey().other().asLong());var c=entry.getValue();GeometryCodec.vector(out,c.origin());GeometryCodec.box(out,c.bounds());out.writeInt(c.rails().size());
                for(var rail:c.rails()){out.writeInt(rail.index());out.writeInt(rail.side());for(float f:rail.transform().get(new float[16]))out.writeFloat(f);
                    GeometryCodec.vector(out,rail.start());GeometryCodec.vector(out,rail.end());GeometryCodec.vector(out,rail.startForward());GeometryCodec.vector(out,rail.endForward());
                    // All segments of one curve use the same two model lists.
                    Integer model = models.get(rail.quads());
                    if (model == null) {
                        models.put(rail.quads(),models.size()); out.writeInt(-1);
                        out.writeInt(rail.quads().size()); for(var q:rail.quads()) codec.quad(out,q);
                    } else out.writeInt(model);}
                out.writeInt(c.ties().size());for(var tie:c.ties()){out.writeInt(tie.index());GeometryCodec.vector(out,tie.center());}
            }
            for(var b:p.bindings)for(var route:b.routes){for(var model:p.materials.getOrDefault(route,List.of()))polygons(out,codec,model);polygons(out,codec,p.tieMaterials.getOrDefault(route,List.of()));}
        }return HexFormat.of().formatHex(digest.digest());
    }
    private static void polygons(DataOutput out,GeometryCodec codec,List<List<BladeMesh.Vertex>> polygons)throws IOException{
        out.writeInt(polygons.size());for(var polygon:polygons){out.writeInt(polygon.size());for(var v:polygon)codec.vertex(out,v);}
    }
    private static byte[] encode(Result result,TurnoutScene.Prepared p)throws IOException{
        var buffer=new ByteArrayOutputStream();var codec=new GeometryCodec(p.sprites);var s=result.scene;
        try(var out=new DataOutputStream(buffer)){
            out.writeInt(VERSION);codec.palette(out);out.writeInt(result.bindings.size());
            for(var b:result.bindings){out.writeUTF(b.id);for(var mesh:b.meshes)mesh.write(out,codec);b.details.write(out,codec);}
            out.writeInt(s.blocks.size());for(var entry:s.blocks.entrySet()){out.writeLong(entry.getKey().asLong());var source=p.blocks.get(entry.getKey());if(source==null)throw new IOException("Missing block source");
                out.writeInt(source.quads().size());for(var q:source.quads()){var filtered=entry.getValue().filter(List.of(q),null);out.writeInt(filtered.size());for(var kept:filtered)codec.quad(out,kept);}}
            out.writeInt(s.flexi.size());for(var pos:s.flexi)out.writeLong(pos.asLong());
            out.writeInt(s.curves.size());for(var entry:s.curves.entrySet()){out.writeLong(entry.getKey().owner().asLong());out.writeLong(entry.getKey().other().asLong());var m=entry.getValue();bits(out,m.hidden()[0]);bits(out,m.hidden()[1]);bits(out,m.ties());}
            out.writeInt(s.staticParts.size());for(var part:s.staticParts){GeometryCodec.box(out,part.bounds());out.writeByte(part.detail().ordinal());part.mesh().write(out,codec);}
            out.writeInt(s.movingParts.size());for(var part:s.movingParts){GeometryCodec.box(out,part.bounds());part.first().write(out,codec);part.second().write(out,codec);
                out.writeInt(part.swingPoses().size());for(var pose:part.swingPoses())pose.write(out,codec);out.writeInt(part.controls().size());
                for(var control:part.controls()){out.writeUTF(control.owner().id);out.writeInt(control.branch());out.writeBoolean(control.first());}}
            out.writeInt(s.guardRows.size());
            for (var row : s.guardRows) {
                out.writeUTF(row.node()); out.writeLong(row.id()); out.writeBoolean(row.closed()); out.writeInt(row.points().size());
                for (var point : row.points()) GeometryCodec.vector(out,point);
            }
            out.writeInt(s.frogs);out.writeInt(s.diamonds);out.writeInt(s.attachments);out.writeInt(s.sleepers);
        }if(buffer.size()>MAX_ENTRY)throw new IOException("Component exceeds cache limit");return buffer.toByteArray();
    }
    private static Result decode(byte[] bytes,TurnoutScene.Prepared p)throws IOException{
        var s=new TurnoutScene();var codec=new GeometryCodec(p.sprites);Map<String,TurnoutBinding> bindings=new HashMap<>();p.bindings.forEach(b->bindings.put(b.id,b));
        try(var in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=VERSION)throw new IOException("Geometry version mismatch");codec.palette(in);
            if(GeometryCodec.count(in,4096)!=bindings.size())throw new IOException("Component changed");
            for(int i=0;i<bindings.size();i++){var b=bindings.get(in.readUTF());if(b==null)throw new IOException("Missing binding");for(var mesh:b.meshes)mesh.read(in,codec);b.details.read(in,codec);}
            int blocks=GeometryCodec.count(in,100000);for(int i=0;i<blocks;i++){var pos=BlockPos.of(in.readLong());var source=p.blocks.get(pos);if(source==null||GeometryCodec.count(in,100000)!=source.quads().size())throw new IOException("Block model changed");
                Map<List<Integer>,List<net.minecraft.client.renderer.block.model.BakedQuad>> baked=new HashMap<>();for(var q:source.quads()){int n=GeometryCodec.count(in,100000);var list=new ArrayList<net.minecraft.client.renderer.block.model.BakedQuad>();for(int j=0;j<n;j++)list.add(codec.quad(in));baked.put(BladeBlockMask.key(q),List.copyOf(list));}s.blocks.put(pos,BladeBlockMask.cached(pos,baked));}
            int flexi=GeometryCodec.count(in,100000);for(int i=0;i<flexi;i++)s.flexi.add(BlockPos.of(in.readLong()));
            int curves=GeometryCodec.count(in,100000);for(int i=0;i<curves;i++){var key=new TurnoutBinding.CurveKey(BlockPos.of(in.readLong()),BlockPos.of(in.readLong()));var source=p.curves.get(key);if(source==null)throw new IOException("Curve changed");
                s.curves.put(key,new TurnoutBinding.CurveMask(source.source().curve(),new BitSet[]{bits(in),bits(in)},source.source().owner(),bits(in)));}
            int parts=GeometryCodec.count(in,100000);
            for(int i=0;i<parts;i++){
                var box=GeometryCodec.box(in);
                int kind=in.readUnsignedByte();
                if(kind>=TurnoutSection.Detail.values().length)throw new IOException("Unknown turnout detail");
                var mesh=new BladeMesh();mesh.read(in,codec);
                s.staticParts.add(new TurnoutScene.StaticPart(box,mesh,TurnoutSection.Detail.values()[kind]));
            }
            int moving=GeometryCodec.count(in,4096);for(int i=0;i<moving;i++){var box=GeometryCodec.box(in);var a=new BladeMesh();var b=new BladeMesh();a.read(in,codec);b.read(in,codec);List<BladeMesh> poses=new ArrayList<>();
                int count=GeometryCodec.count(in,17);for(int j=0;j<count;j++){var mesh=new BladeMesh();mesh.read(in,codec);poses.add(mesh);}List<MovableFrog.Control> controls=new ArrayList<>();count=GeometryCodec.count(in,4096);
                for(int j=0;j<count;j++){var owner=bindings.get(in.readUTF());if(owner==null)throw new IOException("Unknown animation owner");controls.add(new MovableFrog.Control(owner,GeometryCodec.count(in,1),in.readBoolean()));}
                if(controls.isEmpty())throw new IOException("No animation owner");s.movingParts.add(new MovableFrog.Part(box,a,b,List.copyOf(controls),List.copyOf(poses)));}
            int rows = GeometryCodec.count(in,65536);
            for (int i=0;i<rows;i++) {
                String node=in.readUTF(); long id=in.readLong(); boolean closed=in.readBoolean(); int count=GeometryCodec.count(in,8192);
                if (count<2) throw new IOException("Invalid guard path");
                var points=new ArrayList<net.minecraft.world.phys.Vec3>(count);
                for(int j=0;j<count;j++) points.add(GeometryCodec.vector(in));
                s.guardRows.add(new TurnoutScene.GuardRow(node,id,closed,List.copyOf(points)));
            }
            s.frogs=GeometryCodec.count(in,100000);s.diamonds=GeometryCodec.count(in,100000);s.attachments=GeometryCodec.count(in,100000);s.sleepers=GeometryCodec.count(in,1000000);
            if(in.read()!=-1)throw new IOException("Trailing cache data");
        }return new Result(s,p.bindings,0);
    }
    private static void bits(DataOutput out,BitSet set)throws IOException{byte[] b=set.toByteArray();out.writeInt(b.length);out.write(b);}
    private static BitSet bits(DataInput in)throws IOException{byte[] b=new byte[GeometryCodec.count(in,65536)];in.readFully(b);return BitSet.valueOf(b);}
    private static MessageDigest sha(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    byte[] read(String key)throws IOException{
        byte[] value=memory.get(key);if(value!=null)return value;Path file=directory.resolve(key+".gz");if(!Files.isRegularFile(file))return null;
        if(Files.size(file)>MAX_ENTRY)throw new IOException("Oversized disk entry");
        try(var in=new DataInputStream(new GZIPInputStream(Files.newInputStream(file),64*1024))){byte[] hash=new byte[32];in.readFully(hash);int n=GeometryCodec.count(in,MAX_ENTRY);value=in.readNBytes(n);
            if(value.length!=n||in.read()!=-1||!MessageDigest.isEqual(hash,sha().digest(value)))throw new IOException("Corrupt geometry cache");}
        remember(key,value);diskHits++;return value;
    }
    private void remember(String key,byte[] value){byte[] old=memory.put(key,value);bytes+=value.length-(old==null?0:old.length);
        while(bytes>MEMORY_LIMIT&&!memory.isEmpty()){var first=memory.entrySet().iterator();var e=first.next();bytes-=e.getValue().length;first.remove();}storedBytes=bytes;}
    void put(String key,byte[] value)throws IOException{
        remember(key,value);Files.createDirectories(directory);Path target=directory.resolve(key+".gz"),temp=Files.createTempFile(directory,key,".tmp");
        try{try(var out=new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(temp)))){out.write(sha().digest(value));out.writeInt(value.length);out.write(value);}
            try{Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
            trimDisk();
        }finally{Files.deleteIfExists(temp);}
    }
    private void forget(String key){byte[] removed=memory.remove(key);if(removed!=null)bytes-=removed.length;storedBytes=bytes;try{Files.deleteIfExists(directory.resolve(key+".gz"));}catch(IOException ignored){}}
    private void trimDisk()throws IOException{
        List<Path> files;try(var stream=Files.list(directory)){files=stream.filter(p->p.getFileName().toString().endsWith(".gz")).sorted(Comparator.comparingLong(p->{try{return Files.getLastModifiedTime(p).toMillis();}catch(IOException e){return 0;}})).toList();}
        long size=0;for(var file:files)size+=Files.size(file);for(var file:files){if(size<=DISK_LIMIT)break;long n=Files.size(file);Files.deleteIfExists(file);size-=n;}
    }
}
