package com.omiyaplus.railx.board;

import com.google.gson.JsonObject;
import java.util.*;

/** Public information inferred from the dispatcher's station, infrastructure and published routes. */
public record StationSignData(String stationId, String name, String trackId, String platform,
                              String line, String color, String destination,PassengerSign passenger) {
    public StationSignData(String stationId,String name,String trackId,String platform,String line,String color,String destination){
        this(stationId,name,trackId,platform,line,color,destination,null);
    }
    public static final StationSignData EMPTY = new StationSignData("", "", "", "", "", "", "");

    public static boolean supports(String fixture) {
        return switch (fixture) {
            case "station", "station-post", "platform-number", "departure", "concourse", "boarding", "door-overhead" -> true;
            default -> false;
        };
    }

    public Fixture.Placement overlay(String fixture, Fixture.Placement raw) {
        return overlay(fixture,raw,BoardDesign.initial(0));
    }
    public Fixture.Placement overlay(String fixture,Fixture.Placement raw,BoardDesign design){
        if (!raw.followSignals() || stationId.isEmpty()) return raw;
        Map<Integer,String> values = switch (fixture) {
            case "station", "station-post" -> Map.of(0,name,1,"",2,"",3,"",4,"",5,"",6,"",7,"",8,"");
            case "platform-number", "departure" -> Map.of(0,platform,1,line,2,"",3,"",4,"",5,
                destination.isEmpty() ? "" : destination + "方面");
            case "boarding", "door-overhead" -> Map.of(0,line);
            default -> Map.of();
        };
        int band=0;
        if(passenger!=null){
            var p=passenger;
            boolean zh=raw.signBinding().chinese();
            String publicLine=zh?PassengerSign.first(p.lineZh(),line):line;
            if(Fixture.stationSign(fixture)){
                int side=p.aSide(fixture,design,raw);
                var left=side<0?p.a().names():p.b().names();
                var right=side<0?p.b().names():p.a().names();
                values=Map.of(0,p.station().label(zh),1,p.station().kana(),2,p.code(),3,p.number(),
                    4,side==0?"":left.label(zh),5,side==0?"":right.label(zh),6,side==0?"":left.latin(),
                    7,p.station().latin(),8,side==0?"":right.latin());
                int arrow=switch(p.toward()){case "A"->side;case "B"->-side;default->0;};
                band=arrow==0?2:arrow>0?1:0;
            }else if(fixture.equals("platform-number") || fixture.equals("departure")){
                values=Map.of(0,platform,1,publicLine,2,p.lineEn(),3,p.code(),4,zh?p.directionZh():p.direction(),5,p.directionEn());
            }else if(!values.isEmpty())values=Map.of(0,publicLine);
        }
        if (values.isEmpty()) return raw;
        var panels = new HashMap<>(raw.panels());
        for (String slot : Fixture.mesh(fixture).slots().keySet()) {
            if (Fixture.live(slot)) continue;
            var art = panels.getOrDefault(slot, new Fixture.Art(Map.of(), ""));
            if (!art.image().isEmpty()) continue;
            var fields = new HashMap<>(values);
            fields.putAll(art.fields());
            panels.put(slot, new Fixture.Art(fields, "", art.fonts(), art.light(),
                art.lineColor().isEmpty() ? color : art.lineColor(), art.typefaces(),band));
        }
        return raw.withPanels(panels, true);
    }

    record Platform(String station, String track) {}

    static Map<Platform, Set<String>> destinations(JsonObject snapshot, Map<String,String> names) {
        var routes = new HashMap<String,JsonObject>();
        for (var route : PublishedBoards.objects(snapshot,"previousPublications")) routes.put(PublishedBoards.s(route,"id"),route);
        for (var route : PublishedBoards.objects(snapshot,"routes"))
            if (PublishedBoards.flag(route,"published")) routes.put(PublishedBoards.s(route,"id"),route);
        var result = new HashMap<Platform, Set<String>>();
        var idsByName = new HashMap<String,String>();
        names.forEach((id, name) -> idsByName.merge(name,id,(a,b) -> ""));
        for (var route : routes.values()) {
            var steps = PublishedBoards.objects(route,"steps");
            boolean loops = steps.stream().anyMatch(step -> "LOOP".equals(PublishedBoards.s(step,"action")));
            String terminal = "";
            // Reverse traversal leaves terminating calls and through trains out of platform direction labels.
            boolean foundLastStop = false;
            for (int i = steps.size()-1; i >= 0; i--) {
                var step = steps.get(i);
                if (PublishedBoards.flag(step,"transit")) continue;
                String action = PublishedBoards.s(step,"action");
                if (!Set.of("ORIGIN","STOP","TERMINATE").contains(action)) continue;
                String id = PublishedBoards.s(step,"stationId");
                String label = PublishedBoards.s(step,"station");
                if (id.isEmpty()) id = idsByName.getOrDefault(label,"");
                if (!foundLastStop && !loops) {
                    terminal = names.getOrDefault(id,label);
                    foundLastStop = true;
                    continue;
                }
                String track = PublishedBoards.s(step,"trackId");
                if (!id.isEmpty() && !action.equals("TERMINATE"))
                    result.computeIfAbsent(new Platform(id,track), k -> new HashSet<>()).add(terminal);
            }
        }
        return result;
    }
}
