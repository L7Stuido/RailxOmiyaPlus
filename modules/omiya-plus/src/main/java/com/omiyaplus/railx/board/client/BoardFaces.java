package com.omiyaplus.railx.board.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.omiyaplus.railx.board.*;
import com.omiyaplus.railx.platform.door.DoorAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

final class BoardFaces {
    private static final List<BoardDesign.Row> LED_SAMPLE=List.of(sample("21:55","各駅停車","大船","Ofuna"),sample("22:14","各駅停車","大船","Ofuna"));
    private static final List<BoardDesign.Row> LCD_SAMPLE=List.of(sample("10:14","北陸新幹線","長野","Nagano"),sample("10:42","北陸新幹線","金沢","Kanazawa"),
        sample("10:14","上越新幹線","新潟","Niigata"),sample("10:42","上越新幹線","越後湯沢","Echigo-Yuzawa"),
        sample("10:14","東北新幹線","仙台","Sendai"),sample("10:42","東北新幹線","盛岡","Morioka"));
    private static BoardDesign.Row sample(String time,String service,String ja,String en){return new BoardDesign.Row(time,service,ja,en,"",0);}
    private record Key(int panel,int width,BoardDesign.Kind kind,List<BoardDesign.Tile> tiles,List<BoardDesign.Row> rows,String notice,boolean en,boolean details,Map<String,String> fonts){}
    private static final class Cached {
        final ResourceLocation texture;
        final DynamicTexture image;
        final StopTicker ticker;
        long lastFrame;
        Cached(ResourceLocation texture,DynamicTexture image,StopTicker ticker){
            this.texture=texture;
            this.image=image;
            this.ticker=ticker;
        }
        ResourceLocation show(long now,long tick){
            lastFrame=now;
            if(ticker!=null)ticker.update(image,tick);
            return texture;
        }
    }
    private static final Map<Key,Cached> faces=new LinkedHashMap<>(64,.75f,true);
    private record Manual(List<BoardDesign.Row> platform,List<BoardDesign.Row> hall){}
    private static final Map<BoardDesign,Manual> manual=new WeakHashMap<>();
    private static final Map<String,Long> pending=new HashMap<>();
    static Path folder(){return Minecraft.getInstance().gameDirectory.toPath().resolve("railxomiyaplus/signs");}
    static void reset(){
        if(!faces.isEmpty()){
            var tm=Minecraft.getInstance().getTextureManager();
            faces.values().forEach(c->tm.release(c.texture));
        }
        faces.clear();pending.clear();manual.clear();FixtureArtwork.clear();
        VehicleSignFonts.invalidate();
    }
    static String importIcon(Path file,BlockPos pos)throws IOException{
        if(Files.size(file)>BoardNetwork.MAX_ICON)throw new IOException("PNG 最大 24 KiB");
        byte[] bytes=Files.readAllBytes(file); String hash=DoorAssets.hash(bytes);
        if(!BoardNetwork.valid(bytes,hash)||ImageIO.read(new ByteArrayInputStream(bytes))==null)throw new IOException("PNG 须为 1 至 128 像素");
        receive(new BoardNetwork.Icon(pos,hash,bytes));
        PacketDistributor.sendToServer(new BoardNetwork.Icon(pos,hash,bytes));return hash;
    }
    static void receive(BoardNetwork.Icon icon){
        if(!BoardNetwork.valid(icon.bytes(),icon.hash()))return;
        try{var cache=folder().resolve("cache");Files.createDirectories(cache);Files.write(cache.resolve(icon.hash()+".png"),icon.bytes());reset();}
        catch(IOException e){com.mojang.logging.LogUtils.getLogger().warn("Could not cache sign icon",e);}
    }
    static ResourceLocation face(BoardDesign design,BoardDesign.Kind kind,BoardFeed feed,boolean back,boolean en,BlockPos pos){
        return face(design,kind,feed,back,en,pos,-1);
    }
    static ResourceLocation face(BoardDesign design,BoardDesign.Kind kind,BoardFeed feed,boolean back,boolean en,BlockPos pos,int panel){
        boolean guide=kind==BoardDesign.Kind.GUIDE;
        List<BoardDesign.Row> rows=feed.rows();
        if(!guide&&!feed.linked()&&!design.manual().isEmpty()){
            var ordered=manual.computeIfAbsent(design,d->{
                var list=d.manual().stream().sorted(Comparator.comparing(BoardDesign.Row::time)).limit(6).toList();
                return new Manual(list.subList(0,Math.min(2,list.size())),list);
            });
            rows=kind==BoardDesign.Kind.CONCOURSE?ordered.hall:ordered.platform;
        }
        if(panel>=0)rows=rows.subList(Math.min(rows.size(),panel*2),Math.min(rows.size(),panel*2+2));
        var level=Minecraft.getInstance().level;
        long tick=level==null?0:level.getGameTime();
        if(feed.rows().isEmpty() && design.station().isEmpty() && design.manual().isEmpty() && !guide){
            var samples=kind==BoardDesign.Kind.PLATFORM?LED_SAMPLE:LCD_SAMPLE;
            rows=panel<0?samples:samples.subList(panel*2,panel*2+2);
        }
        boolean stops=!guide && feed.notice().isBlank() && !rows.isEmpty() && !rows.getFirst().via().isBlank();
        boolean details=!stops && kind==BoardDesign.Kind.PLATFORM && tick%240>=160;
        var key=new Key(panel,panel>=0?2:design.width(),kind,guide?(back?design.back():design.front()):List.of(),rows,feed.notice(),!guide&&en,details,design.displayFonts());
        long now=System.nanoTime();var cached=faces.get(key);
        if(cached!=null)return cached.show(now,tick);
        int h=guide?64:kind==BoardDesign.Kind.CONCOURSE?149:38,w=guide?(int)Math.round((design.width()-.056)*64/.53):kind==BoardDesign.Kind.CONCOURSE?275:193;
        var img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);var g=img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if(guide)guide(g,key.tiles,w,h,pos);else if(kind==BoardDesign.Kind.CONCOURSE)lcd(g,key,w,h);else led(g,key,w,h);
        boolean platform=kind==BoardDesign.Kind.PLATFORM;
        var ticker=stops?new StopTicker(img,g,rows.getFirst().via(),key.fonts.get("notice"),platform,platform&&rows.size()>1):null;
        g.dispose();
        int scale=platform?3:1;
        var nativeImage=new NativeImage(w*scale,h*scale,false);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)putCell(nativeImage,x,y,img.getRGB(x,y),platform);
        var tm=Minecraft.getInstance().getTextureManager();
        var image=new DynamicTexture(nativeImage);
        cached=new Cached(tm.register("omiya_board",image),image,ticker);
        faces.put(key,cached);
        var it=faces.values().iterator();
        while(faces.size()>64&&it.hasNext()){
            var old=it.next();if(now-old.lastFrame<TimeUnit.SECONDS.toNanos(2))break;
            tm.release(old.texture);it.remove();
        }
        return cached.show(now,tick);
    }
    static void putCell(NativeImage image,int x,int y,int argb,boolean led){
        int color=(argb&0xff00ff00)|((argb>>16)&255)|((argb&255)<<16);
        if(!led){
            image.setPixelRGBA(x,y,color);
            return;
        }
        // Dim the rim of each 3x3 LED instead of losing a stroke when only its rim is sampled.
        int rim=0xff000000 | ((color & 0x00fefefe) >>> 1);
        int px=x*3,py=y*3;
        for(int dy=0;dy<3;dy++){
            int lit=dy==2?rim:color;
            image.setPixelRGBA(px,py+dy,lit);
            image.setPixelRGBA(px+1,py+dy,lit);
            image.setPixelRGBA(px+2,py+dy,rim);
        }
    }
    private static void text(Graphics2D g,String s,int x,int y,int width,int size,Color color,boolean bold,boolean light,String typeface){
        if(s.isEmpty()||width<2)return;
        Font font=SignFonts.select(s,Fixture.Lettering.AUTO,bold?Font.BOLD:Font.PLAIN,size,light);
        font=SignFonts.override(typeface,font);
        int measured=g.getFontMetrics(font).stringWidth(s);
        if(measured>width)font=font.deriveFont(Math.max(5f,size*(float)width/measured));
        g.setFont(font);g.setColor(color);SignFonts.draw(g,s,x,y);
    }
    private static void guide(Graphics2D g,List<BoardDesign.Tile> tiles,int w,int h,BlockPos pos){
        var navy=new Color(34,48,58);g.setColor(new Color(236,235,222));g.fillRect(0,0,w,h);
        int total=tiles.stream().mapToInt(BoardDesign.Tile::span).sum(),used=0;
        for(var tile:tiles){
            int x=3+(w-6)*used/total;used+=tile.span();int width=(w-6)*used/total+3-x;
            var accent=Color.decode("#"+tile.color());var symbol=tile.symbol();String name=tile.ja();
            if(symbol==BoardDesign.Symbol.SPACE)continue;
            if(symbol==BoardDesign.Symbol.IMAGE){
                var icon=icon(tile.image(),pos);
                if(icon!=null){double z=Math.min((width-4d)/icon.getWidth(),(h-6d)/icon.getHeight());
                    int iw=(int)(icon.getWidth()*z),ih=(int)(icon.getHeight()*z);g.drawImage(icon,x+(width-iw)/2,(h-ih)/2,iw,ih,null);}
                continue;
            }
            if(symbol==BoardDesign.Symbol.LINE||symbol==BoardDesign.Symbol.PLATFORM){
                g.setColor(symbol==BoardDesign.Symbol.LINE?accent:navy);g.fillRoundRect(x+2,8,width-4,45,8,8);
                text(g,name.isEmpty()?"1":name,x+6,40,width-12,29,Color.WHITE,true,tile.light(),tile.mainFont());continue;
            }
            if(symbol==BoardDesign.Symbol.EXIT){g.setColor(new Color(244,191,53));g.fillRect(x,0,width,h);if(name.isEmpty())name="出口";}
            String mark=switch(symbol){
                case LEFT->"←";case RIGHT->"→";case UP->"↑";case DOWN->"↓";case LIFT->"↕";case STAIRS->"階";case ACCESS->"♿";case WC->"WC";case CHANGE->"⇄";default->"";
            };
            if(!mark.isEmpty()&&name.isEmpty()){text(g,mark,x+3,47,width-6,42,navy,true,tile.light(),tile.mainFont());continue;}
            if(!mark.isEmpty())name=mark+" "+name;
            text(g,name,x+4,32,width-8,26,navy,true,tile.light(),tile.mainFont());text(g,tile.en(),x+4,50,width-8,13,navy,false,tile.light(),tile.englishFont());
            if(symbol==BoardDesign.Symbol.TEXT){g.setColor(accent);g.fillRect(x+3,h-5,width-6,3);}
        }
    }
    static BufferedImage icon(String id,BlockPos pos){
        if(id.isEmpty())return null;
        try{
            if(id.indexOf(':')>=0){
                var res=Minecraft.getInstance().getResourceManager().getResource(ResourceLocation.parse(id));
                if(res.isPresent())try(var in=res.get().open()){return ImageIO.read(in);}
            }else{
                var file=folder().resolve("cache").resolve(id+".png");
                if(Files.isRegularFile(file))return ImageIO.read(file.toFile());
                long now=System.currentTimeMillis();
                if(pos!=null&&now-pending.getOrDefault(id,0L)>5000){pending.put(id,now);PacketDistributor.sendToServer(new BoardNetwork.Icon(pos,id,new byte[0]));}
            }
        }catch(IOException|RuntimeException ignored){}
        return null;
    }
    private static void displayText(Graphics2D g,String value,int x,int baseline,int width,int size,Color color,String typeface){
        if(value.isEmpty())return;
        Font font=SignFonts.screen(typeface,size);
        float measured=SignFonts.layout(g,value,font).getAdvance();
        if(measured>width)font=font.deriveFont(size*width/measured);
        g.setFont(font);g.setColor(color);SignFonts.draw(g,value,x,baseline);
    }
    private static void led(Graphics2D g,Key k,int w,int h){
        g.setColor(new Color(20,22,20));g.fillRect(0,0,w,h);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        var green=new Color(120,224,96);var amber=new Color(255,175,55);
        for(int i=0;i<k.rows.size() && i<2;i++){
            var r=k.rows.get(i);int y=15+18*i;
            displayText(g,r.service(),2,y,64,16,green,k.fonts.get("service"));
            displayText(g,(r.nextDay()?"+":"")+r.time(),68,y,45,16,green,k.fonts.get("time"));
            displayText(g,k.en&&!r.english().isEmpty()?r.english():r.destination(),115,y,w-117,16,amber,k.fonts.get(k.en&&!r.english().isEmpty()?"english":"destination"));
        }
        if(!k.notice.isBlank()||k.rows.isEmpty()){
            String label=k.notice.isBlank()?(k.en?"No departures":"発車予定なし"):k.notice;
            g.setColor(new Color(20,22,20));g.fillRect(0,18,w,20);
            displayText(g,label,2,34,w-4,14,amber,k.fonts.get("notice"));
        }else if((k.details || k.rows.size()==1) && k.rows.getFirst().via().isBlank()){
            var first=k.rows.getFirst();
            String info=first.platform()+(first.cars()>0?"  "+first.cars()+"両":"");
            if(!info.isBlank()){
                g.setColor(new Color(20,22,20));g.fillRect(0,18,w,20);
                displayText(g,info,2,34,w-4,14,amber,k.fonts.get("notice"));
            }
        }
    }
    private static void lcd(Graphics2D g,Key k,int w,int h){
        g.setColor(new Color(11,20,32));g.fillRect(0,0,w,h);
        String heading=k.en?"Departures":"発車ご案内";
        if(!k.rows.isEmpty() && !k.rows.getFirst().service().isBlank()){
            String service=k.rows.getFirst().service();
            if(k.rows.stream().allMatch(row->row.service().equals(service)))heading=service;
        }
        displayText(g,heading,10,22,w-20,19,Color.WHITE,k.fonts.get("header"));
        for(int i=0;i<2;i++){int y=31+i*45;
            g.setColor(new Color(32,56,87));g.fillRect(8,y,w-16,38);
            g.setColor(new Color(54,119,88));g.fillRect(8,y,10,38);
            if(i>=k.rows.size())continue;
            var r=k.rows.get(i);displayText(g,(r.nextDay()?"+":"")+r.time(),23,y+27,61,22,Color.WHITE,k.fonts.get("time"));
            displayText(g,r.service(),91,y+15,94,12,new Color(186,219,224),k.fonts.get("service"));
            displayText(g,k.en&&!r.english().isBlank()?r.english():r.destination(),91,y+33,120,20,Color.WHITE,k.fonts.get(k.en&&!r.english().isEmpty()?"english":"destination"));
            displayText(g,r.platform()+(r.cars()>0?" "+r.cars()+"両":""),215,y+27,45,14,Color.WHITE,k.fonts.get("platform"));
        }
        displayText(g,k.notice,9,h-7,w-18,15,new Color(223,228,213),k.fonts.get("notice"));
    }
}
