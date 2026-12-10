package com.omiyaplus.railx.board;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;

public final class FixtureCollisions {
    private record Entry(BlockPos owner,AABB bounds,VoxelShape shape){}
    private final Map<Long,List<Entry>> sections=new HashMap<>();
    private final Map<Long,Map<BlockPos,AABB>> selection=new HashMap<>();
    private final Map<BlockPos,Set<Long>> owners=new HashMap<>();
    private static final Map<Level,FixtureCollisions> levels=Collections.synchronizedMap(new WeakHashMap<>());
    public static void update(BoardEntity b){
        var level=b.getLevel();if(level==null||b.isRemoved())return;
        var index=levels.computeIfAbsent(level,k->new FixtureCollisions());var pos=b.getBlockPos();
        remove(b);
        if(!b.placement().gateModel().isEmpty())index.gateModels.put(pos,b.placement().gateModel());
        var occupied=new HashSet<Long>();
        for(var part:Fixture.boxes(b.fixture(),b.design(),b.placement(),b.isOpen())){
            var bounds=part.move(pos);var entry=new Entry(pos,bounds,Shapes.create(bounds));
            for(int x=section(bounds.minX);x<=section(bounds.maxX);x++)for(int y=section(bounds.minY);y<=section(bounds.maxY);y++)for(int z=section(bounds.minZ);z<=section(bounds.maxZ);z++){
                long key=SectionPos.asLong(x,y,z);occupied.add(key);
                index.sections.computeIfAbsent(key,k->new ArrayList<>()).add(entry);
            }
        }
        var matrix=Fixture.transform(b.fixture(),b.design(),b.placement());
        AABB bounds=null;
        for(var box:Fixture.selection(b.fixture(),b.design(),b.placement(),b.isOpen())){
            if(!Fixture.visible(box.group(),b.fixture(),b.design().mount()))continue;
            var part=Fixture.bounds(box,Fixture.part(matrix,box.group(),b.isOpen())).move(pos);
            bounds=bounds==null?part:bounds.minmax(part);
        }
        if(bounds!=null){
            for(int x=section(bounds.minX);x<=section(bounds.maxX);x++)for(int y=section(bounds.minY);y<=section(bounds.maxY);y++)for(int z=section(bounds.minZ);z<=section(bounds.maxZ);z++){
                long key=SectionPos.asLong(x,y,z);occupied.add(key);
                index.selection.computeIfAbsent(key,k->new HashMap<>()).put(pos,bounds);
            }
        }
        index.owners.put(pos,occupied);
    }
    public static void remove(BoardEntity b){
        if(b.getLevel()==null)return;
        var index=levels.get(b.getLevel());if(index==null)return;
        index.gateModels.remove(b.getBlockPos());
        var occupied=index.owners.remove(b.getBlockPos());if(occupied==null)return;
        for(long key:occupied){
            var list=index.sections.get(key);
            if(list!=null){list.removeIf(e->e.owner.equals(b.getBlockPos()));if(list.isEmpty())index.sections.remove(key);}
            var bounds=index.selection.get(key);
            if(bounds!=null){bounds.remove(b.getBlockPos());if(bounds.isEmpty())index.selection.remove(key);}
        }
    }
    public static Set<BlockPos> nearby(Level level,AABB query){
        var found=new HashSet<BlockPos>();var index=levels.get(level);if(index==null)return found;
        for(int x=section(query.minX);x<=section(query.maxX);x++)
            for(int y=section(query.minY);y<=section(query.maxY);y++)
                for(int z=section(query.minZ);z<=section(query.maxZ);z++){
                    var entries=index.selection.get(SectionPos.asLong(x,y,z));if(entries==null)continue;
                    entries.forEach((pos,bounds)->{if(bounds.intersects(query))found.add(pos);});
                }
        return found;
    }
    public static boolean gateModelReferenced(Level level,String hash){
        var index=levels.get(level);
        return index!=null && index.gateModels.containsValue(hash);
    }
    public static void modelAvailable(Level level,String hash){
        var index=levels.get(level);
        if(index==null)return;
        var owners=index.gateModels.entrySet().stream().filter(e->hash.equals(e.getValue())).map(Map.Entry::getKey).toList();
        for(var owner:owners)if(level.getBlockEntity(owner) instanceof BoardEntity b)b.refreshShape();
    }
    private final Map<BlockPos,String> gateModels=new HashMap<>();
    private static int section(double v){return net.minecraft.util.Mth.floor(v)>>4;}
    public static void collect(Level level,AABB query,List<VoxelShape> result){
        var index=levels.get(level);if(index==null||index.sections.isEmpty())return;
        int x0=section(query.minX),x1=section(query.maxX),y0=section(query.minY),y1=section(query.maxY),z0=section(query.minZ),z1=section(query.maxZ);
        if((long)(x1-x0+1)*(y1-y0+1)*(z1-z0+1)>4096){
            for(var list:index.sections.values())collect(list,query,result);
        } else for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++)collect(index.sections.get(SectionPos.asLong(x,y,z)),query,result);
    }
    private static void collect(List<Entry> entries,AABB query,List<VoxelShape> result){
        if(entries!=null)for(var e:entries)if(query.intersects(e.bounds))result.add(e.shape);
    }
}