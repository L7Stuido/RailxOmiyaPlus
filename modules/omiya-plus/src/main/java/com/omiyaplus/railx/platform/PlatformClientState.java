package com.omiyaplus.railx.platform;

import net.minecraft.nbt.*;
import java.util.*;

/** No client class references: safe to load from the shared collision hook on a dedicated server. */
public final class PlatformClientState {
    private static String dimension="";
    private static PlatformIndex index=new PlatformIndex();
    private static long revision=-1;
    public static PlatformIndex get(String dim) { return dimension.equals(dim)?index:null; }
    public static void clear() { dimension="";index=new PlatformIndex();revision=-1; }
    public static void accept(String dim,CompoundTag tag) {
        if(tag.getInt("Version")!=1&&tag.getInt("Version")!=2)throw new IllegalArgumentException("Platform protocol version");
        if(dimension.equals(dim)&&tag.getLong("Revision")<revision)return;
        var list=tag.getList("Curves",Tag.TAG_COMPOUND);
        if(list.size()>PlatformData.MAX_CURVES)throw new IllegalArgumentException("Too many platform curves");
        // Validate the complete transaction before removing any live collision geometry.
        Map<UUID,PlatformCurve> next=new LinkedHashMap<>();
        for(int i=0;i<list.size();i++){var c=PlatformCurve.load(list.getCompound(i));if(next.put(c.id(),c)!=null)throw new IllegalArgumentException("Duplicate platform ID");}
        PlatformIndex target=dimension.equals(dim)?new PlatformIndex(index):new PlatformIndex();
        for(var c:next.values())target.put(c);
        for(var g:new ArrayList<>(target.geometries()))if(!next.containsKey(g.curve.id()))target.remove(g.curve.id());
        dimension=dim;index=target;revision=tag.getLong("Revision");
    }
}
