package com.omiyaplus.railx.platform.door;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import java.util.*;

public final class DoorGroup {
    public final UUID id;
    public BlockPos root;
    public DoorConfig config;
    public final List<DoorInstance> doors=new ArrayList<>();
    public final Map<BlockPos,Boolean> inputs=new LinkedHashMap<>();
    public boolean powered, suspended;
    public long revision;
    public int manual=-1; // -1 redstone, 0 closed, 1 open
    public DoorGroup(UUID id,BlockPos root,DoorConfig config){this.id=id;this.root=root.immutable();this.config=config;}
    public CompoundTag save(){
        var t=new CompoundTag();t.putUUID("Id",id);t.putLong("Root",root.asLong());t.put("Config",config.save());
        t.putBoolean("Powered",powered);t.putBoolean("Suspended",suspended);t.putLong("Revision",revision);t.putInt("Manual",manual);
        var nodes=new ListTag();inputs.forEach((p,v)->{var n=new CompoundTag();n.putLong("Pos",p.asLong());n.putBoolean("Power",v);nodes.add(n);});t.put("Nodes",nodes);
        var list=new ListTag();doors.forEach(d->list.add(d.save()));t.put("Doors",list);return t;
    }
    public static DoorGroup load(CompoundTag t){
        var g=new DoorGroup(t.getUUID("Id"),BlockPos.of(t.getLong("Root")),DoorConfig.load(t.getCompound("Config")));
        g.powered=t.getBoolean("Powered");g.suspended=t.getBoolean("Suspended");g.revision=t.getLong("Revision");g.manual=t.getInt("Manual");
        if(g.manual< -1||g.manual>1)throw new IllegalArgumentException("Invalid control");
        var nodes=t.getList("Nodes",10);if(nodes.size()>1024)throw new IllegalArgumentException("Too many door nodes");
        for(int i=0;i<nodes.size();i++){var n=nodes.getCompound(i);g.inputs.put(BlockPos.of(n.getLong("Pos")),n.getBoolean("Power"));}
        var list=t.getList("Doors",10);if(list.size()>256)throw new IllegalArgumentException("Too many doors");
        Set<UUID> ids=new HashSet<>();for(int i=0;i<list.size();i++){
            var d=DoorInstance.load(list.getCompound(i));if(!ids.add(d.id))throw new IllegalArgumentException("Duplicate door");g.doors.add(d);}
        return g;
    }
    public CompoundTag motionSnapshot(){
        var t=new CompoundTag();t.putUUID("Id",id);t.putLong("Revision",revision);t.putBoolean("Powered",powered);
        var list=new ListTag();for(var d:doors){var m=d.motion.save();m.putUUID("Id",d.id);list.add(m);}t.put("Motion",list);return t;
    }
    /** Collision-only skeletons precede textures so a joining client never gets an invisible wall. */
    public CompoundTag snapshot(){
        var tag=save();var proxies=new CompoundTag();
        // Both sides ship the complete built-in geometry. Only imported models need a collision proxy.
        for(var d:doors)if(!d.model.startsWith("builtin:")&&!proxies.contains(d.model)){
            var model=DoorAssets.model(d.model);if(model!=null)proxies.putByteArray(d.model,model.collisionProxy());
        }
        tag.put("CollisionModels",proxies);return tag;
    }
}

