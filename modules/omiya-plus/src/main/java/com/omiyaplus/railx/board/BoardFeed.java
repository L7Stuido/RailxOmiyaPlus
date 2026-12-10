package com.omiyaplus.railx.board;

import java.util.*;
import com.google.gson.*;

/** Passenger API v1: calls are ordered within a service day by the provider's absolute departure minute. */
public record BoardFeed(List<BoardDesign.Row> rows, String notice, boolean linked) {
    public static final BoardFeed MANUAL=new BoardFeed(List.of(),"",false);
    public BoardFeed {rows=List.copyOf(rows); notice=BoardDesign.clean(notice,180); if(rows.size()>8)throw new IllegalArgumentException();}
    public record Call(String runId, String track, String scheduledTrack, String state, long order,
                       String time,String service,String destination,String english,String platform,int cars,int delayMinutes,String via,boolean nextDay) {}
    public record Snapshot(int version,List<Call> calls) {}
    static BoardFeed passenger(Snapshot snapshot,String track,boolean hall){
        if(snapshot==null || snapshot.version!=1 || snapshot.calls==null)
            throw new IllegalArgumentException("Invalid passenger snapshot");
        List<BoardDesign.Row> rows=new ArrayList<>();
        String notice=""; int priority=-1;
        var calls=new ArrayList<>(snapshot.calls);calls.sort(Comparator.comparingLong(Call::order).thenComparing(Call::runId));
        for(var c:calls){
            if("cleared".equals(c.state)||"cancelled".equals(c.state))continue;
            boolean here=hall||(!track.isEmpty()&&track.equals(c.track));
            boolean moved=!Objects.equals(c.scheduledTrack,c.track);
            String message="";int rank=0;
            if(here&&"passing".equals(c.state)){message="通過電車にご注意ください";rank=4;}
            else if(here&&Set.of("approaching","terminalApproach").contains(c.state)){message="まもなく "+c.platform+" に電車がまいります";rank=3;}
            else if(moved&&(here||track.equals(c.scheduledTrack))){message=c.destination+" 行は "+c.platform+" に変更";rank=2;}
            else if(here&&c.delayMinutes>0){message=c.destination+" 行　約 "+c.delayMinutes+" 分遅れ";rank=1;}
            if(!message.isEmpty()&&rank>priority){notice=message;priority=rank;}
            if(!here||Set.of("passing","pass","terminal","terminalApproach").contains(c.state)||rows.size()>=(hall?6:2))continue;
            rows.add(new BoardDesign.Row(c.time,c.service,c.destination,c.english,c.platform,c.cars,c.via,c.nextDay));
        }
        return new BoardFeed(rows,notice,true);
    }
}
