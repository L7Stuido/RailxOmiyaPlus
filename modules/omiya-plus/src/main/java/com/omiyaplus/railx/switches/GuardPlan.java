package com.omiyaplus.railx.switches;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import java.util.*;

/** Optional per-node appearance overrides. Lengths are signed quarter blocks added to each end. */
public record GuardPlan(boolean modelWidth, Map<Long, Edit> guards, List<Machine> machines) {
    public record Machine(int offset, boolean opposite) {
        public static final int LIMIT=128;
        public Machine { if(Math.abs((long)offset)>LIMIT) throw new IllegalArgumentException("Invalid machine offset"); }
        int packed(){return offset*2+(opposite?1:0);}
        static Machine unpack(int data){return new Machine(data>>1,(data&1)!=0);}
    }
    public static final int MAX_MACHINES=16;
    public static final List<Machine> ORIGINAL_MACHINES=List.of(new Machine(0,false));
    public GuardPlan(boolean modelWidth,Map<Long,Edit> guards){this(modelWidth,guards,ORIGINAL_MACHINES);}
    public GuardPlan withMachines(List<Machine> list){return new GuardPlan(modelWidth,guards,list);}
    public GuardPlan withWidth(boolean width){return new GuardPlan(width,guards,machines);}
    public static final GuardPlan DEFAULT = new GuardPlan(false, Map.of());
    public static final int MAX_GUARDS = 256;
    public GuardPlan {
        if (guards.size() > MAX_GUARDS) throw new IllegalArgumentException("Too many guard overrides");
        guards = Map.copyOf(guards);
        if(machines.size()>MAX_MACHINES)throw new IllegalArgumentException("Too many machines");
        machines=List.copyOf(machines);
    }
    public enum Join { OFF, AUTO, FORCE;
        public Join next(){return switch(this){case AUTO -> FORCE; case FORCE -> OFF; case OFF -> AUTO;};}
    }
    public record Edit(int start, int end, boolean visible, Join a, Join b) {
        public Edit(int start,int end,boolean visible,boolean joinStart,boolean joinEnd){
            this(start,end,visible,joinStart?Join.AUTO:Join.OFF,joinEnd?Join.AUTO:Join.OFF);
        }
        public boolean joinStart(){return a!=Join.OFF;}
        public boolean joinEnd(){return b!=Join.OFF;}
        public static final Edit DEFAULT = new Edit(0, 0, true, true, true);
        public static final int LIMIT = 64;
        public Edit {
            if (start < -LIMIT || end < -LIMIT || start > LIMIT || end > LIMIT) throw new IllegalArgumentException("Invalid guard extension");
        }
        public int flags() { return (visible ? 1 : 0) | (joinStart() ? 2 : 0) | (joinEnd() ? 4 : 0) | (a==Join.FORCE?8:0) | (b==Join.FORCE?16:0); }
        public static Edit unpack(int a, int b, int flags) {
            if ((flags & ~31) != 0 || (flags & 10)==8 || (flags & 20)==16) throw new IllegalArgumentException("Invalid guard flags");
            return new Edit(a, b, (flags & 1) != 0, (flags&8)!=0?Join.FORCE:(flags&2)!=0?Join.AUTO:Join.OFF, (flags&16)!=0?Join.FORCE:(flags&4)!=0?Join.AUTO:Join.OFF);
        }
    }
    public Edit guard(long id) { return guards.getOrDefault(id, Edit.DEFAULT); }
    public GuardPlan with(long id, Edit edit) {
        var next = new HashMap<>(guards);
        if (edit.equals(Edit.DEFAULT)) next.remove(id); else next.put(id, edit);
        return new GuardPlan(modelWidth,next,machines);
    }
    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putBoolean("ModelWidth", modelWidth);
        var edits = new CompoundTag();
        guards.forEach((id, edit) -> edits.putIntArray(id.toString(), new int[]{edit.start, edit.end, edit.flags()}));
        tag.put("Guards", edits);
        tag.putIntArray("Machines",machines.stream().mapToInt(Machine::packed).toArray());
        return tag;
    }
    public static GuardPlan load(CompoundTag tag) {
        var edits = tag.getCompound("Guards");
        var guards = new HashMap<Long, Edit>();
        for (String key : edits.getAllKeys()) {
            var v = edits.getIntArray(key);
            if (v.length != 3 || guards.size() >= MAX_GUARDS) continue;
            try { guards.put(Long.parseLong(key), Edit.unpack(v[0], v[1], v[2])); }
            catch (IllegalArgumentException ignored) { }
        }
        var machines=ORIGINAL_MACHINES;
        if(tag.contains("Machines",net.minecraft.nbt.Tag.TAG_INT_ARRAY)){
            var raw=tag.getIntArray("Machines");
            try { if(raw.length<=MAX_MACHINES) machines=Arrays.stream(raw).mapToObj(Machine::unpack).toList(); }
            catch(IllegalArgumentException ignored){}
        }
        return new GuardPlan(tag.getBoolean("ModelWidth"), guards,machines);
    }
    public void write(RegistryFriendlyByteBuf buf) {
        writeMachines(buf,machines);
        buf.writeBoolean(modelWidth);
        buf.writeVarInt(guards.size());
        guards.forEach((id, edit) -> {
            buf.writeLong(id); buf.writeByte(edit.start); buf.writeByte(edit.end); buf.writeByte(edit.flags());
        });
    }
    public static GuardPlan read(RegistryFriendlyByteBuf buf) {
        var machines=readMachines(buf);
        boolean width = buf.readBoolean();
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_GUARDS) throw new IllegalArgumentException("Invalid guard count");
        var map = new HashMap<Long, Edit>();
        for (int i = 0; i < count; i++) map.put(buf.readLong(), Edit.unpack(buf.readByte(), buf.readByte(), buf.readUnsignedByte()));
        return new GuardPlan(width,map,machines);
    }
    public static void writeMachines(RegistryFriendlyByteBuf buf,List<Machine> machines){
        buf.writeVarInt(machines.size());
        for(var machine:machines)buf.writeVarInt(machine.packed());
    }
    public static List<Machine> readMachines(RegistryFriendlyByteBuf buf){
        int count=buf.readVarInt();
        if(count<0 || count>MAX_MACHINES)throw new IllegalArgumentException("Invalid machine count");
        var machines=new ArrayList<Machine>();
        for(int i=0;i<count;i++)machines.add(Machine.unpack(buf.readVarInt()));
        return List.copyOf(machines);
    }
}
