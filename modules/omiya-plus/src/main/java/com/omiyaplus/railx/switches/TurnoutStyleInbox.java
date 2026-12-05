package com.omiyaplus.railx.switches;

import java.util.*;

public final class TurnoutStyleInbox {
    public record Snapshot(String dimension,long revision,Map<String,TurnoutStyle> styles){}
    private static volatile Snapshot snapshot=new Snapshot("",-1,Map.of());
    private static long pendingRevision=-1;private static String pendingDimension="";private static int expected;
    private static final BitSet pages=new BitSet();private static final Map<String,TurnoutStyle> pending=new HashMap<>();
    public static Snapshot get(){return snapshot;}
    public static TurnoutStyle style(String node){return snapshot.styles.getOrDefault(node,TurnoutStyle.BLADES);}
    public static synchronized void clear(){snapshot=new Snapshot("",-1,Map.of());pendingRevision=-1;pendingDimension="";pages.clear();pending.clear();}
    public static synchronized void receive(String dimension,long revision,int page,int count,Map<String,TurnoutStyle> styles){
        if(count<1||count>256||page<0||page>=count||styles.size()>64)throw new IllegalArgumentException("Invalid turnout style page");
        if(revision<snapshot.revision||revision<pendingRevision)return;
        if(revision!=pendingRevision||!dimension.equals(pendingDimension)){pendingRevision=revision;pendingDimension=dimension;expected=count;pages.clear();pending.clear();}
        if(count!=expected)throw new IllegalArgumentException("Inconsistent turnout style pages");
        if(!pages.get(page)){pending.putAll(styles);pages.set(page);}
        if(pages.cardinality()==count)snapshot=new Snapshot(dimension,revision,Map.copyOf(pending));
    }
}
