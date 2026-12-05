package com.omiyaplus.railx.platform.door;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

public final class DoorData extends SavedData {
    public final Map<UUID,DoorGroup> groups=new LinkedHashMap<>();
    public final DoorIndex index=new DoorIndex();
    public long platformRevision=-1;
    public boolean signalsDirty=true,assetsReady=false;
    public final Set<UUID> dirty=new HashSet<>(),removed=new HashSet<>(),motionDirty=new HashSet<>();
    public static DoorData get(ServerLevel level){return level.getDataStorage().computeIfAbsent(new Factory<>(DoorData::new,DoorData::load),"railxomiyaplus_doors");}
    public void put(DoorGroup g){
        var old=groups.get(g.id);if(old!=null)old.doors.forEach(d->index.remove(d.id));
        if(old==null&&groups.size()>=64)throw new IllegalArgumentException("每维度最多 64 个屏蔽门组");
        groups.put(g.id,g);g.doors.forEach(index::put);changed(g);
    }
    public void changed(DoorGroup g){g.revision++;dirty.add(g.id);setDirty();}
    public void motionChanged(DoorGroup g){g.revision++;motionDirty.add(g.id);setDirty();}
    public void remove(UUID id){
        var g=groups.remove(id);if(g!=null){g.doors.forEach(d->index.remove(d.id));dirty.remove(id);removed.add(id);setDirty();}
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider){
        tag.putInt("Version",1);var list=new ListTag();groups.values().forEach(g->list.add(g.save()));tag.put("Groups",list);return tag;
    }
    public static DoorData load(CompoundTag tag,HolderLookup.Provider provider){
        if(tag.getInt("Version")!=1)throw new IllegalArgumentException("Unsupported platform door format");
        var data=new DoorData();var list=tag.getList("Groups",10);if(list.size()>64)throw new IllegalArgumentException("Too many groups");
        for(int i=0;i<list.size();i++){var g=DoorGroup.load(list.getCompound(i));data.groups.put(g.id,g);g.doors.forEach(data.index::put);}return data;
    }
}

