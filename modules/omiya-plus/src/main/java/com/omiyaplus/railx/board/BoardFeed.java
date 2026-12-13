package com.omiyaplus.railx.board;

import java.util.*;
import java.util.regex.Pattern;

/** Passenger API v1: calls are ordered within a service day by the provider's absolute departure minute. */
public record BoardFeed(List<BoardDesign.Row> rows, String notice, boolean linked) {
    public static final BoardFeed MANUAL=new BoardFeed(List.of(),"",false);
    public BoardFeed {
        if(rows.size()>8)throw new IllegalArgumentException();
        notice=BoardDesign.clean(notice,180);
        // Older servers also send dispatch names in the display tag. Manual rows live in BoardDesign.
        rows=linked?rows.stream().map(BoardFeed::displayRow).toList():List.copyOf(rows);
    }
    private static final Pattern LINE_PREFIX = Pattern.compile(
        "(^|[・、,，])\\s*[^・、,，]+?[线線]\\s*[-－‐‑–—]\\s*(?=[^・、,，\\s])");

    static String stationLabel(String text){
        if(text.indexOf('线')<0 && text.indexOf('線')<0)return text;
        return LINE_PREFIX.matcher(text).replaceAll("$1");
    }
    static String stopText(String via,String destination){
        if(via.length()<=BoardDesign.MAX_STOPS_TEXT)return via;
        String tail=destination.isBlank()?"…":"…・"+destination;
        int end=via.lastIndexOf('・',BoardDesign.MAX_STOPS_TEXT-tail.length());
        return via.substring(0,Math.max(0,end))+tail;
    }
    private static BoardDesign.Row displayRow(BoardDesign.Row row){
        String destination=stationLabel(row.destination());
        String via=stationLabel(row.via());
        if(destination.equals(row.destination()) && via.equals(row.via()))return row;
        return new BoardDesign.Row(row.time(),row.service(),destination,row.english(),row.platform(),row.cars(),via,row.nextDay());
    }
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
            else if(moved&&(here||track.equals(c.scheduledTrack))){message=stationLabel(c.destination)+" 行は "+c.platform+" に変更";rank=2;}
            else if(here&&c.delayMinutes>0){message=stationLabel(c.destination)+" 行　約 "+c.delayMinutes+" 分遅れ";rank=1;}
            if(!message.isEmpty()&&rank>priority){notice=message;priority=rank;}
            if(!here||Set.of("passing","pass","terminal","terminalApproach").contains(c.state)||rows.size()>=(hall?6:2))continue;
            String destination=stationLabel(c.destination);
            String via=stationLabel(Objects.requireNonNullElse(c.via,""));
            rows.add(new BoardDesign.Row(c.time,c.service,destination,c.english,c.platform,c.cars,
                stopText(via,destination),c.nextDay));
        }
        return new BoardFeed(rows,notice,true);
    }
}
