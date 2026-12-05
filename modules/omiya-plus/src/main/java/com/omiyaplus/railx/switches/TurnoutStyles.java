package com.omiyaplus.railx.switches;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Dimension-local appearance preferences; independent of RailX graph serialization. */
public final class TurnoutStyles extends SavedData {
    private final Map<String,TurnoutStyle> values=new HashMap<>();
    private final Map<String,GuardPlan> plans = new HashMap<>();
    public Map<String,GuardPlan> plans() { return Collections.unmodifiableMap(plans); }
    public GuardPlan plan(String node) { return plans.getOrDefault(node,GuardPlan.DEFAULT); }
    public void plan(String node, GuardPlan plan) {
        if (plan.equals(GuardPlan.DEFAULT)) plans.remove(node); else plans.put(node,plan);
        setDirty();
    }
    public static TurnoutStyles get(ServerLevel level){return level.getDataStorage().computeIfAbsent(new Factory<>(TurnoutStyles::new,TurnoutStyles::load),"railxomiyaplus_turnout_styles");}
    public Map<String,TurnoutStyle> values(){return Collections.unmodifiableMap(values);}
    public void set(Collection<String> nodes,TurnoutStyle style){for(String id:nodes){if(style==TurnoutStyle.BLADES)values.remove(id);else values.put(id,style);}setDirty();}
    public static TurnoutStyles load(CompoundTag tag,HolderLookup.Provider registries){
        var result=new TurnoutStyles();var data=tag.getCompound("Styles");
        var settings = tag.getCompound("GuardPlans");
        for (String node : settings.getAllKeys()) result.plans.put(node, GuardPlan.load(settings.getCompound(node)));
        for(String key:data.getAllKeys()){var value=TurnoutStyle.of(data.getInt(key));if(value.detailed())result.values.put(key,value);}return result;
    }
    @Override public CompoundTag save(CompoundTag tag,HolderLookup.Provider registries){var data=new CompoundTag();values.forEach((k,v)->data.putInt(k,v.ordinal()));tag.put("Styles",data);
        var settings = new CompoundTag(); plans.forEach((node,plan) -> settings.put(node,plan.save()));
        tag.put("GuardPlans", settings); return tag;}
}
