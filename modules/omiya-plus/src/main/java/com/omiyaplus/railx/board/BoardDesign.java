package com.omiyaplus.railx.board;

import com.google.gson.Gson;
import com.omiyaplus.railx.placement.FineHeading;
import java.util.*;

public record BoardDesign(int heading, int width, Mount mount, List<Tile> front, List<Tile> back,
                          String station, String track, List<Row> manual, boolean bilingual,Map<String,String> displayFonts) {
    public BoardDesign(int heading,int width,Mount mount,List<Tile> front,List<Tile> back,String station,String track,List<Row> manual,boolean bilingual){
        this(heading,width,mount,front,back,station,track,manual,bilingual,Map.of());
    }
    public static final Gson JSON = new Gson();
    public static final int STEPS = FineHeading.DIVISIONS * 2;
    public enum Kind { GUIDE, PLATFORM, CONCOURSE }
    public enum Mount { HANGING, WALL, POST }
    public enum Symbol { TEXT, LEFT, RIGHT, UP, DOWN, EXIT, LIFT, STAIRS, ACCESS, WC, CHANGE, LINE, PLATFORM, SPACE, IMAGE }
    public record Tile(Symbol symbol, String ja, String en, String color, int span, String image, boolean light,String mainFont,String englishFont) {
        public Tile(Symbol symbol,String ja,String en,String color,int span,String image,boolean light){this(symbol,ja,en,color,span,image,light,"","");}
        public Tile(Symbol symbol,String ja,String en,String color,int span,String image){this(symbol,ja,en,color,span,image,false);}
        public Tile {
            mainFont=fontName(mainFont);englishFont=fontName(englishFont);
            Objects.requireNonNull(symbol);
            ja = clean(ja,48); en = clean(en,64);
            if(color==null || !color.matches("[a-fA-F0-9]{6}")) throw new IllegalArgumentException("颜色须为六位十六进制");
            if(span < 1 || span > 8) throw new IllegalArgumentException("图块宽度为 1 至 8");
            image = clean(image,160);
            if(!image.isEmpty() && !image.matches("[a-f0-9]{64}|[a-z0-9_.-]+:[a-z0-9_/.-]+") || image.contains(".."))
                throw new IllegalArgumentException("无效的图标标识");
        }
        public static Tile of(Symbol s,String a,String b,int span) {return new Tile(s,a,b,"23836B",span,"");}
    }
    // Six rows share one UTF-encoded NBT string, including JSON escapes.
    static final int MAX_STOPS_TEXT = 1536;

    public record Row(String time,String service,String destination,String english,String platform,int cars,String via,boolean nextDay) {
        public Row(String time,String service,String destination,String english,String platform,int cars){
            this(time,service,destination,english,platform,cars,"",false);
        }
        public Row {
            time=clean(time,5);
            if(!time.matches("(?:[0-3][0-9]|4[0-7]):[0-5][0-9]") && !time.equals("--:--"))throw new IllegalArgumentException("时刻使用 00:00 至 47:59");
            service=clean(service,16); destination=clean(destination,32); english=clean(english,48); platform=clean(platform,24);
            via=clean(Objects.requireNonNullElse(via,""),MAX_STOPS_TEXT);
            if(cars<0 || cars>32) throw new IllegalArgumentException("编组为 0 至 32");
        }
    }
    public BoardDesign {
        displayFonts=displayFonts==null?Map.of():Map.copyOf(displayFonts);
        if(!Set.of("header","service","time","destination","english","platform","notice").containsAll(displayFonts.keySet()))throw new IllegalArgumentException("未知电显字栏");
        displayFonts.values().forEach(BoardDesign::fontName);
        heading=Math.floorMod(heading,STEPS);
        if(width<1 || width>5) throw new IllegalArgumentException("牌宽为 1 至 5 格");
        Objects.requireNonNull(mount);
        front=face(front); back=face(back);
        station=id(station); track=id(track);
        manual=List.copyOf(manual);
        if(manual.size()>16)throw new IllegalArgumentException("最多 16 条班次");
    }
    public static String fontName(String name){return clean(Objects.requireNonNullElse(name,""),128);}
    public static String clean(String text,int max){
        if(text==null || text.length()>max || text.chars().anyMatch(Character::isISOControl))throw new IllegalArgumentException("文字过长或包含控制字符");
        return text;
    }
    private static String id(String s){return clean(s,36).isEmpty()?"":UUID.fromString(s).toString();}
    private static List<Tile> face(List<Tile> t){
        if(t.size()>12)throw new IllegalArgumentException("每面最多 12 个图块");
        return List.copyOf(t);
    }
    public static BoardDesign initial(int heading){
        var front=List.of(Tile.of(Symbol.LEFT,"","",1),Tile.of(Symbol.LINE,"JK","",1),Tile.of(Symbol.TEXT,"京浜東北線","Keihin-Tohoku Line",3),
                Tile.of(Symbol.SPACE,"","",1),Tile.of(Symbol.EXIT,"東口","East Exit",2));
        var back=new ArrayList<>(front); back.set(0,Tile.of(Symbol.RIGHT,"","",1));
        return new BoardDesign(heading,3,Mount.HANGING,front,back,"","",List.of(),true);
    }
    public BoardDesign bind(String stationId, String trackId){
        return new BoardDesign(heading,width,mount,front,back,stationId,trackId,manual,bilingual,displayFonts);
    }
    public BoardDesign rotate(int angle){return new BoardDesign(angle,width,mount,front,back,station,track,manual,bilingual,displayFonts);}
    public static BoardDesign parse(String json){
        if(json.length()>16384) throw new IllegalArgumentException("牌面数据过大");
        return Objects.requireNonNull(JSON.fromJson(json,BoardDesign.class));
    }
    public String json(){return JSON.toJson(this);}
    public boolean references(String hash){return java.util.stream.Stream.concat(front.stream(),back.stream()).anyMatch(t->t.image.equals(hash));}
}
