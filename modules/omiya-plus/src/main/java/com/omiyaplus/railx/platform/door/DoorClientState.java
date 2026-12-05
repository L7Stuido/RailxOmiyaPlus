package com.omiyaplus.railx.platform.door;

import java.util.*;

/** No Minecraft client references: the shared collision hook can safely load this on a dedicated server. */
public final class DoorClientState {
    public static final Map<UUID,DoorGroup> GROUPS=new LinkedHashMap<>();
    public static final Map<UUID,DoorGroup> OWNERS=new HashMap<>();
    public static final Map<String,DoorModel> COLLISION_MODELS=new HashMap<>();
    public static DoorModel collisionModel(String id){var m=DoorAssets.model(id);return m!=null?m:COLLISION_MODELS.get(id);}
    public static List<Double> collisionPhases(DoorInstance door,DoorModel model){
        var g=OWNERS.get(door.id);
        return door.motion.phases(model,g==null||g.suspended?0:Math.floor(elapsed(g)));
    }
    public static DoorIndex index=new DoorIndex(DoorClientState::collisionModel,DoorClientState::collisionPhases);
    public static String dimension="";
    public static final Map<UUID,Long> received=new HashMap<>();
    public static java.util.function.Consumer<DoorGroup> listener=g->{};
    public static void clear(){GROUPS.clear();OWNERS.clear();COLLISION_MODELS.clear();received.clear();index.clear();dimension="";}
    public static void accept(DoorPackets.State p){
        if(!dimension.equals(p.dimension())||p.action()==0){clear();dimension=p.dimension();}
        if(p.action()==0)return;
        if(p.action()==2){var id=p.tag().getUUID("Id");var old=GROUPS.remove(id);if(old!=null)old.doors.forEach(d->{index.remove(d.id);OWNERS.remove(d.id);});received.remove(id);return;}
        if(p.action()==3){
            var g=GROUPS.get(p.tag().getUUID("Id"));if(g==null||g.revision>p.tag().getLong("Revision"))return;
            var list=p.tag().getList("Motion",10);if(list.size()>256)throw new IllegalArgumentException("Too many door states");
            Map<UUID,DoorMotion> next=new HashMap<>();for(int i=0;i<list.size();i++)next.put(list.getCompound(i).getUUID("Id"),DoorMotion.load(list.getCompound(i)));
            for(var d:g.doors){var motion=next.get(d.id);if(motion!=null)d.motion=motion;}
            g.revision=p.tag().getLong("Revision");g.powered=p.tag().getBoolean("Powered");received.put(g.id,System.nanoTime());listener.accept(g);return;
        }
        DoorGroup g=DoorGroup.load(p.tag());DoorGroup old=GROUPS.get(g.id);
        if(old!=null&&g.revision<old.revision)return;
        var proxies=p.tag().getCompound("CollisionModels");
        if(proxies.size()>2)throw new IllegalArgumentException("Too many collision models");
        for(String id:proxies.getAllKeys())if(!COLLISION_MODELS.containsKey(id)&&DoorAssets.model(id)==null)
            COLLISION_MODELS.put(id,DoorModel.fromProxy(proxies.getByteArray(id)));
        if(old!=null)old.doors.forEach(d->{index.remove(d.id);OWNERS.remove(d.id);});
        GROUPS.put(g.id,g);g.doors.forEach(d->{index.put(d);OWNERS.put(d.id,g);});received.put(g.id,System.nanoTime());listener.accept(g);
        Set<String> used=new HashSet<>();for(var group:GROUPS.values())group.doors.forEach(d->used.add(d.model));COLLISION_MODELS.keySet().retainAll(used);
    }
    public static double elapsed(DoorGroup g){return (System.nanoTime()-received.getOrDefault(g.id,System.nanoTime()))/50_000_000d;}
}

