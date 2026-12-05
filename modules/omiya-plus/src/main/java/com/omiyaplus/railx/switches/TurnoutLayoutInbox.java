package com.omiyaplus.railx.switches;

import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** Publish a complete dimension snapshot atomically, never one half of a compound turnout. */
public final class TurnoutLayoutInbox {
    private static String dimension="";private static long revision=-1;private static int expected;
    private static final BitSet pages=new BitSet();private static final Map<Integer,TurnoutLayouts.Component> pending=new HashMap<>();
    public static synchronized void receive(String dim,long epoch,int page,int count,CompoundTag tag){
        if(count<1||count>4096||page<0||page>=count)throw new IllegalArgumentException("Invalid layout page");if(epoch<revision)return;
        if(epoch!=revision||!dim.equals(dimension)){revision=epoch;dimension=dim;expected=count;pending.clear();pages.clear();}
        if(count!=expected)throw new IllegalArgumentException("Inconsistent layout snapshot");if(pages.get(page))return;
        if(!tag.isEmpty())pending.put(page,TurnoutLayouts.read(tag));pages.set(page);
        if(pages.cardinality()==count)SlipRegistry.install(dim,pending.values(),true);
    }
    public static synchronized void clear(){dimension="";revision=-1;expected=0;pages.clear();pending.clear();SlipRegistry.clear(true);}
}
