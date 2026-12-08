package com.omiyaplus.railx.platform;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Durable curves survive unloading either owning block. No per-tick graph traversal. */
public final class PlatformData extends SavedData {
    public static final int MAX_CURVES=1024;
    private final Map<UUID,PlatformCurve> curves=new LinkedHashMap<>();
    public final PlatformIndex index=new PlatformIndex();
    public final com.omiyaplus.railx.station.StationDecks decks=new com.omiyaplus.railx.station.StationDecks();
    public final Map<UUID,Double> deckWidths=new HashMap<>();
    public final Map<UUID,String> deckModels=new HashMap<>();
    public final com.omiyaplus.railx.station.StationIndex stations=new com.omiyaplus.railx.station.StationIndex();
    public void stationChanged(ServerLevel level){decks.sync(index,deckWidths);com.omiyaplus.railx.station.CanopyLights.sync(level);revision++;setDirty();PlatformServer.dirty(level);}
    public final LinkedHashSet<Long> pendingStationChunks=new LinkedHashSet<>();
    public final Set<BlockPos> retiredStationNodes=new HashSet<>();
    private long revision;
    public static PlatformData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(PlatformData::new,PlatformData::load),"railxomiyaplus_platforms");
    }
    public Collection<PlatformCurve> curves() { return Collections.unmodifiableCollection(curves.values()); }
    public long revision() { return revision; }
    public void put(PlatformCurve curve) {
        if(curve.equals(curves.get(curve.id())))return;
        if(!curves.containsKey(curve.id())&&curves.size()>=MAX_CURVES)throw new IllegalArgumentException("Platform capacity reached");
        index.put(curve);decks.sync(index,deckWidths);curves.put(curve.id(),curve);revision++;setDirty();
    }
    public void remove(UUID id) {
        if(curves.remove(id)!=null){index.remove(id);deckModels.remove(id);deckWidths.remove(id);decks.sync(index,deckWidths);revision++;setDirty();}
    }
    public List<PlatformCurve> removeAt(BlockPos pos) {
        List<PlatformCurve> removed=curves.values().stream().filter(c->c.touches(pos)).toList();
        for(var curve:removed){curves.remove(curve.id());index.remove(curve.id());deckModels.remove(curve.id());deckWidths.remove(curve.id());}
        if(!removed.isEmpty()){decks.sync(index,deckWidths);revision++;setDirty();}return removed;
    }
    public Set<BlockPos> connected(BlockPos start) {
        Map<BlockPos,List<BlockPos>> adjacency=new HashMap<>();
        for(var c:curves.values()){
            adjacency.computeIfAbsent(c.start(),k->new ArrayList<>()).add(c.end());
            adjacency.computeIfAbsent(c.end(),k->new ArrayList<>()).add(c.start());
        }
        Set<BlockPos> found=new HashSet<>();ArrayDeque<BlockPos> pending=new ArrayDeque<>();pending.add(start);found.add(start);
        while(!pending.isEmpty())for(var pos:adjacency.getOrDefault(pending.remove(),List.of()))if(found.add(pos))pending.add(pos);
        return Set.copyOf(found);
    }
    public CompoundTag snapshot() { return save(new CompoundTag(),null); }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider provider) {
        tag.putLongArray("RetiredStationNodes",retiredStationNodes.stream().mapToLong(BlockPos::asLong).toArray());tag.putInt("Version",2);tag.putLong("Revision",revision);ListTag list=new ListTag();
        curves.values().forEach(c->list.add(c.save()));tag.put("Curves",list);tag.put("StationFacilities",stations.save());var skins=new CompoundTag();deckModels.forEach((id,skin)->skins.putString(id.toString(),skin));tag.put("DeckModels",skins);var widths=new CompoundTag();deckWidths.forEach((id,w)->widths.putDouble(id.toString(),w));tag.put("DeckWidths",widths);return tag;
    }
    public static PlatformData load(CompoundTag tag,HolderLookup.Provider provider) {
        if(tag.getInt("Version")!=1&&tag.getInt("Version")!=2)throw new IllegalArgumentException("Unsupported platform data version");
        var data=new PlatformData();var list=tag.getList("Curves",Tag.TAG_COMPOUND);
        if(list.size()>MAX_CURVES)throw new IllegalArgumentException("Too many platform curves");
        for(int i=0;i<list.size();i++) {
            var c=PlatformCurve.load(list.getCompound(i));
            if(data.curves.putIfAbsent(c.id(),c)!=null)throw new IllegalArgumentException("Duplicate platform ID");
            data.index.put(c);
        }
        var skins=tag.getCompound("DeckModels");for(var id:data.curves.keySet())if(skins.contains(id.toString()))data.deckModels.put(id,skins.getString(id.toString()));
        var widths=tag.getCompound("DeckWidths");data.deckModels.keySet().forEach(id->data.deckWidths.put(id,widths.getDouble(id.toString())));data.decks.sync(data.index,data.deckWidths);
        for(long pos:tag.getLongArray("RetiredStationNodes"))data.retiredStationNodes.add(BlockPos.of(pos));
        data.stations.load(tag.getList("StationFacilities",Tag.TAG_COMPOUND));
        data.revision=tag.getLong("Revision");return data;
    }
}
