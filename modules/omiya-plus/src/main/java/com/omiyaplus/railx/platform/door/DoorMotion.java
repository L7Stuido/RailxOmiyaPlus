package com.omiyaplus.railx.platform.door;

import net.minecraft.nbt.CompoundTag;
import java.util.*;
import net.minecraft.world.phys.AABB;

/** Normalized pose, not an animation frame counter. The blocked latch survives save/reload. */
public final class DoorMotion {
    public double phase;
    public boolean open, blocked;
    public long revision;
    private final Map<Integer,DoorMotion> parts=new LinkedHashMap<>();
    public Map<Integer,DoorMotion> parts(){return Collections.unmodifiableMap(parts);}
    public void prepare(DoorModel model){
        parts.keySet().retainAll(model.movingParts);
        for(int bone:model.movingParts)parts.computeIfAbsent(bone,k->copyScalar());
    }
    /** Copy a legacy uniform pose; also used when swapping to a different model hierarchy. */
    public DoorMotion copyScalar(){var m=new DoorMotion();m.phase=phase;m.open=open;m.blocked=blocked;m.revision=revision;return m;}
    public DoorMotion part(DoorModel model,int bone){return parts.getOrDefault(model.motionRoot(bone),this);}
    public List<Double> phases(DoorModel model,double elapsed){
        List<Double> result=new ArrayList<>(model.bones.size());
        for(int i=0;i<model.bones.size();i++)result.add(model.motionRoot(i)<0?0:part(model,i).visual(elapsed,model.ticks()));
        return List.copyOf(result);
    }
    private void summarize(){
        if(parts.isEmpty())return;
        phase=parts.values().stream().mapToDouble(m->m.phase).max().orElse(phase);
        blocked=parts.values().stream().anyMatch(m->m.blocked);
    }
    /** Advance each independent moving branch against only its own swept solids. */
    public boolean advance(DoorInstance door,DoorModel model,List<AABB> entities){
        prepare(model);boolean changed=false;
        if(parts.isEmpty()){
            if(moving()){phase=next(model.ticks());return true;}return false;
        }
        for(var entry:parts.entrySet()){
            var m=entry.getValue();if(!m.moving())continue;
            double next=m.next(model.ticks());
            if(!m.open){
                double safe=DoorCollision.safePhase(door,model,entry.getKey(),m.phase,next,entities);
                if(Math.abs(safe-next)>1e-7){m.blocked=true;m.revision++;revision++;next=safe;changed=true;}
            }
            if(m.phase!=next){m.phase=next;changed=true;}
        }
        summarize();return changed;
    }
    public boolean command(boolean value) {
        if(open==value)return false;
        open=value;if(value)blocked=false;parts.values().forEach(m->m.command(value));revision++;return true;
    }
    public boolean moving(){return parts.isEmpty()?!blocked&&(open?phase<1:phase>0):parts.values().stream().anyMatch(DoorMotion::moving);}
    public double next(double durationTicks){return Math.clamp(phase+(open?1:-1)/durationTicks,0,1);}
    public double visual(double elapsed,double durationTicks) {
        if(!parts.isEmpty())return parts.values().stream().mapToDouble(m->m.visual(elapsed,durationTicks)).max().orElse(phase);
        if(!moving())return phase;
        return Math.clamp(phase+(open?1:-1)*Math.clamp(elapsed,0,5)/durationTicks,0,1);
    }
    public CompoundTag save(){
        var t=new CompoundTag();t.putDouble("Phase",phase);t.putBoolean("Open",open);
        t.putBoolean("Blocked",blocked);t.putLong("Revision",revision);
        if(!parts.isEmpty()){
            int[] ids=new int[parts.size()];long[] phases=new long[parts.size()];long latches=0;int i=0;
            for(var e:parts.entrySet()){ids[i]=e.getKey();phases[i]=Double.doubleToLongBits(e.getValue().phase);if(e.getValue().blocked)latches|=1L<<i;i++;}
            t.putIntArray("Parts",ids);t.putLongArray("PartPhases",phases);t.putLong("PartBlocked",latches);
        }
        return t;
    }
    public static DoorMotion load(CompoundTag t){
        var m=new DoorMotion();m.phase=t.getDouble("Phase");DoorConfig.range(m.phase,0,1);
        m.open=t.getBoolean("Open");m.blocked=t.getBoolean("Blocked");m.revision=t.getLong("Revision");
        int[] ids=t.getIntArray("Parts");long[] phases=t.getLongArray("PartPhases");long latches=t.getLong("PartBlocked");
        if(ids.length>64||ids.length!=phases.length)throw new IllegalArgumentException("Invalid door parts");
        for(int i=0;i<ids.length;i++){
            if(ids[i]<0||ids[i]>=64||m.parts.containsKey(ids[i]))throw new IllegalArgumentException("Invalid door part id");
            var part=m.copyScalar();part.phase=Double.longBitsToDouble(phases[i]);DoorConfig.range(part.phase,0,1);part.blocked=(latches&(1L<<i))!=0;m.parts.put(ids[i],part);
        }
        m.summarize();return m;
    }
}

