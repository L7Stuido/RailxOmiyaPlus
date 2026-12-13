package com.omiyaplus.railx.board;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.*;

/** Passenger-facing text and physical ends from one StationSigns v1 snapshot. */
public record PassengerSign(String faceId, Names station, String code, String number,
                            String lineZh, String lineEn, String direction, String directionZh,
                            String directionEn, End a, End b, String toward) {
    public record Names(String local,String zh,String kana,String latin) {
        String label(boolean chinese){return chinese && !zh.isEmpty()?zh:local;}
    }
    public record End(Names names,double x,double z){
        int side(double rightX,double rightZ){
            double dot=x*rightX+z*rightZ;
            return Math.abs(dot)<.15?0:dot>0?1:-1;
        }
    }
    // Field 4 is on the left of the north artwork, on the right of the south artwork.
    int aSide(String fixture,BoardDesign design,Fixture.Placement placement){
        if(placement.signBinding().side()!=0)return placement.signBinding().side();
        var right=Fixture.transform(fixture,design,placement).transformDirection(new org.joml.Vector3f(-1,0,0));
        double length=Math.hypot(right.x,right.z);
        if(length<1e-5)return 0;
        int first=a.side(right.x/length,right.z/length), second=b.side(right.x/length,right.z/length);
        if(first==second)return 0;
        return first==0?-second:first;
    }
    static String text(JsonObject o,String key){
        JsonElement value=o.get(key);
        if(value==null || !value.isJsonPrimitive())return "";
        String s=value.getAsString().strip();
        if(s.chars().anyMatch(Character::isISOControl))return "";
        int end=Math.min(s.length(),96);
        if(end>0 && Character.isHighSurrogate(s.charAt(end-1)))end--;
        return s.substring(0,end);
    }
    static JsonObject obj(JsonObject o,String key){
        var v=o.get(key);return v!=null && v.isJsonObject()?v.getAsJsonObject():new JsonObject();
    }
    static String first(String... values){
        for(String s:values)if(!s.isEmpty())return s;
        return "";
    }
    private static Names names(JsonObject data,String fallback){
        var n=obj(data,"names");
        return new Names(BoardFeed.stationLabel(first(text(n,"local"),text(n,"zh"),fallback)),
            BoardFeed.stationLabel(text(n,"zh")),text(n,"kana"),text(n,"latin"));
    }
    private static End end(JsonObject face,String key){
        var end=obj(face,key);var vector=obj(obj(end,"geometry"),"outward");
        double x=vector.has("x") && !vector.get("x").isJsonNull()?vector.get("x").getAsDouble():0;
        double z=vector.has("z") && !vector.get("z").isJsonNull()?vector.get("z").getAsDouble():0;
        return new End(names(obj(end,"neighbor"),""),x,z);
    }
    static StationSignData read(JsonObject station,JsonObject face,JsonObject line){
        String lineId=text(line,"id");
        var n=names(station,text(station,"name"));var lp=obj(line,"passenger");var dir=obj(face,"direction");
        var terminal=names(obj(face,"terminus"),"");
        String direction=first(text(dir,"local"),text(dir,"ja"),text(dir,"zh"));
        String color=text(line,"color").replaceFirst("^#","");
        var detail=new PassengerSign(text(face,"id"),n,text(lp,"code"),text(obj(station,"numbers"),lineId),
            text(lp,"zh"),text(lp,"en"),first(direction,aspect(terminal.local())),first(text(dir,"zh"),aspect(terminal.zh()),direction),
            text(dir,"en"),end(face,"endA"),end(face,"endB"),text(face,"towardEnd"));
        return new StationSignData(text(station,"id"),n.local(),text(face,"trackId"),first(text(face,"label"),text(face,"trackName")),
            first(text(lp,"ja"),text(lp,"zh"),text(line,"name")),color.matches("(?i)[0-9a-f]{6}")?color:"",terminal.local(),detail);
    }
    static String aspect(String terminal){
        return terminal.isEmpty()?"":terminal.substring(0,Math.min(terminal.length(),94))+"方面";
    }
}
