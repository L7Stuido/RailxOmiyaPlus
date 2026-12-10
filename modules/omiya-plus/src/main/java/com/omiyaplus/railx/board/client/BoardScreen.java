package com.omiyaplus.railx.board.client;

import com.mojang.math.Axis;
import com.omiyaplus.railx.board.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.*;
import java.util.*;
import static com.omiyaplus.railx.board.client.InspectorButton.Style.*;

public final class BoardScreen extends Screen {
    private final BoardEntity board;
    private final int revision;
    private final List<SignalsReader.Choice> catalog;
    private ArrayList<BoardDesign.Tile> front,back;
    private ArrayList<BoardDesign.Row> rows;
    private BoardDesign.Mount mount;
    private boolean reverse,english;
    private int heading,boardWidth,index,left,top;
    private String station,track,notice="",template="default";
    private EditBox ja,en,color,image;
    private EditBox[] serviceFields;
    private int winW,winH,split,viewBottom,page,startEntry,choicePage;
    private boolean compact,dragging,fieldsDirty;
    private String picker="";
    private record Caption(int x,int y,String text,int color){}
    private record Field(int x,int y,int width,EditBox input){}
    private final List<Caption> captions=new ArrayList<>();
    private final List<Field> fields=new ArrayList<>();
    private static final int INK=0xffdfe3e9, MUTED=0xffa0a7b2, BLUE=0xff9abcf5;
    private float previewAngle;
    private static final String[] SYMBOLS={"文字","←","→","↑","↓","出口","电梯","楼梯","无障碍","洗手间","换乘","线路","番线","留白","图案"};
    public BoardScreen(BoardEntity board,String json){
        super(Component.literal("车站牌面"));this.board=board;revision=board.revision();
        catalog=List.of(BoardDesign.JSON.fromJson(json,SignalsReader.Choice[].class));load(board.design());
    }
    private void load(BoardDesign d){
        front=new ArrayList<>(d.front());back=new ArrayList<>(d.back());rows=new ArrayList<>(d.manual());
        heading=d.heading();boardWidth=d.width();mount=d.mount();english=d.bilingual();station=d.station();track=d.track();index=0;
    }
    private BoardDesign design(){return new BoardDesign(heading,boardWidth,mount,front,back,station,track,rows,english);}
    private List<BoardDesign.Tile> face(){return reverse?back:front;}
    private boolean guide(){return board.kind()==BoardDesign.Kind.GUIDE;}
    private void label(int x,int y,String text,int color){captions.add(new Caption(x,y,text,color));}
    private void button(int x,int y,int w,String name,InspectorButton.Style style,Runnable action){
        addRenderableWidget(new InspectorButton(left+x,top+y,w,17,name,style,b->{
            try{acceptFields();action.run();if(minecraft.screen==this)init();}
            catch(Exception ex){notice=Objects.toString(ex.getMessage(),"输入无效");}
        }));
    }
    private EditBox box(int x,int y,int w,String value,int limit,String hint){
        var input=new EditBox(font,left+x+4,top+y+4,w-8,12,Component.literal(hint));
        input.setMaxLength(limit);input.setValue(value);input.setBordered(false);input.setTextColor(INK);
        input.setTooltip(Tooltip.create(Component.literal(hint)));input.setResponder(v->fieldsDirty=true);
        fields.add(new Field(x,y,w,input));return addRenderableWidget(input);
    }
    @Override protected void init(){
        clearWidgets();captions.clear();fields.clear();ja=en=color=image=null;serviceFields=null;fieldsDirty=false;
        winW=Math.min(780,width-12);winH=Math.min(390,height-10);left=(width-winW)/2;top=(height-winH)/2;
        compact=winW<458||winH<278;split=compact?winW:winW-Math.clamp(winW*37/100,188,260);
        viewBottom=Math.clamp(winH/2+2,85,210);
        if(compact){
            int tabW=Math.min(67,winW/7);
            button(winW-2*tabW-6,3,tabW,"牌面",page==0?SELECTED:NORMAL,()->{page=0;picker="";});
            button(winW-tabW-5,3,tabW,"属性",page==1?SELECTED:NORMAL,()->page=1);
        }
        if(!compact||page==0)workspace();
        if(!compact||page==1)inspector(compact?0:split,compact?winW:winW-split);
        button(6,3,70,"设施与牌面",NORMAL,()->minecraft.setScreen(new FixtureScreen(board,BoardDesign.JSON.toJson(catalog))));
        int footer=winH-23;
        button(winW-63,footer,57,"应用",PRIMARY,()->{
            PacketDistributor.sendToServer(new BoardNetwork.Edit(board.getBlockPos(),revision,design().json()));onClose();
        });
        button(winW-116,footer,48,"关闭",NORMAL,this::onClose);
        int templateW=Math.min(115,Math.max(50,winW-258));
        var file=box(7,footer,templateW,template,32,"本地模板名");
        file.setResponder(v->template=v);
        button(11+templateW,footer,46,"存模板",NORMAL,()->template(true));
        button(60+templateW,footer,46,"读模板",NORMAL,()->template(false));
    }
    private void workspace(){
        label(11,31,"模型预览",MUTED);
        button(split-101,26,45,guide()?"正面":"日文",!reverse?SELECTED:NORMAL,()->{reverse=false;index=0;startEntry=0;});
        button(split-53,26,45,guide()?"背面":"英文",reverse?SELECTED:NORMAL,()->{reverse=true;index=0;startEntry=0;});
        int y=viewBottom+6;
        label(11,y+4,guide()?"牌面图块":station.isEmpty()?"手动班次":"OS 班次",INK);
        boolean writable=guide()||station.isEmpty();
        if(writable){
            button(split-79,y,33,"新增",NORMAL,()->{
                if(guide()){if(face().size()>=12)throw new IllegalArgumentException("每面最多 12 块");index=face().isEmpty()?0:index+1;face().add(index,BoardDesign.Tile.of(BoardDesign.Symbol.TEXT,"駅","Station",2));}
                else{if(rows.size()>=16)throw new IllegalArgumentException("最多 16 条");rows.add(new BoardDesign.Row("08:00","普通","東京","Tokyo","1番線",0));index=rows.size()-1;}
                startEntry=index/2*2;
            });
            button(split-43,y,35,"删除",NORMAL,()->{if(guide()&&!face().isEmpty())face().remove(index);else if(!guide()&&!rows.isEmpty())rows.remove(index);});
        }
        var shown=station.isEmpty()?rows:board.feed().rows();int count=guide()?face().size():shown.size();
        index=Math.clamp(index,0,Math.max(0,count-1));
        int visible=Math.max(1,(winH-32-y-24)/19),columns=guide()?2:1,limit=visible*columns;
        startEntry=Math.clamp(startEntry,0,Math.max(0,count-limit));
        int cell=(split-20)/columns;
        for(int i=startEntry;i<Math.min(count,startEntry+limit);i++){
            final int selected=i;int n=i-startEntry;
            String title;
            if(guide()){var t=face().get(i);title=SYMBOLS[t.symbol().ordinal()]+(t.ja().isBlank()?"":"   "+t.ja());}
            else{var r=shown.get(i);title=(r.nextDay()?"翌 ":"")+r.time()+"   "+r.service()+"   "+r.destination()+"   "+r.platform();}
            button(8+(n%columns)*cell,y+22+n/columns*19,cell-2,title,i==index?SELECTED:LIST,()->{index=selected;picker="";});
        }
        if(count==0)label(12,y+31,writable?"暂无条目":"暂无本站发车班次",MUTED);
    }
    private void inspector(int origin,int panel){
        int x=origin+9,w=panel-18,y=27;
        if(!picker.isEmpty()){choices(x,y,w);return;}
        if(compact){
            button(x,y,28,"−角",NORMAL,()->heading=Math.floorMod(heading-1,BoardDesign.STEPS));
            label(x+32,y+5,String.format(Locale.ROOT,"%.2f°",heading*360d/BoardDesign.STEPS),INK);
            button(x+80,y,28,"+角",NORMAL,()->heading=(heading+1)%BoardDesign.STEPS);
            button(x+111,y,(w-115)/2,"宽 "+boardWidth+" 格",NORMAL,()->boardWidth=boardWidth%5+1);
            button(x+114+(w-115)/2,y,(w-115)/2,new String[]{"吊挂","壁挂","立柱"}[mount.ordinal()],NORMAL,()->mount=BoardDesign.Mount.values()[(mount.ordinal()+1)%3]);y+=23;
        }else{
        label(x,y+3,"牌体",INK);y+=16;
        label(x,y+4,"朝向",MUTED);
        button(x+38,y,25,"−角",NORMAL,()->heading=Math.floorMod(heading-1,BoardDesign.STEPS));
        label(x+69,y+4,String.format(Locale.ROOT,"%.3f°",heading*360d/BoardDesign.STEPS),INK);
        button(x+w-26,y,26,"+角",NORMAL,()->heading=(heading+1)%BoardDesign.STEPS);y+=20;
        button(x,y,w/2-2,"宽度  "+boardWidth+" 格",NORMAL,()->boardWidth=boardWidth%5+1);
        button(x+w/2+1,y,w-w/2-1,new String[]{"吊挂","壁挂","立柱"}[mount.ordinal()],NORMAL,()->mount=BoardDesign.Mount.values()[(mount.ordinal()+1)%3]);y+=24;
        }
        if(guide()){
            if(face().isEmpty()){label(x,y+4,"选择或新增图块",MUTED);return;}
            var t=face().get(index);label(x,y,"图块属性",INK);y+=13;
            button(x,y,w/2-2,SYMBOLS[t.symbol().ordinal()]+"  ▾",NORMAL,()->{picker="图块类型";choicePage=0;});
            button(x+w/2+1,y,w-w/2-1,"横跨  "+t.span()+" 格",NORMAL,()->{var cur=face().get(index);face().set(index,new BoardDesign.Tile(cur.symbol(),cur.ja(),cur.en(),cur.color(),cur.span()%8+1,cur.image()));});y+=21;
            label(x,y+4,"主文字",MUTED);ja=box(x+43,y,w-43,t.ja(),48,"主文字");y+=20;
            label(x,y+4,"英文",MUTED);en=box(x+43,y,w-43,t.en(),64,"英文");y+=20;
            label(x,y+4,"线路色",MUTED);color=box(x+43,y,w-43,t.color(),6,"六位 RGB 颜色");y+=20;
            if(t.symbol()==BoardDesign.Symbol.IMAGE){label(x,y+4,"素材",MUTED);image=box(x+43,y,w-43,t.image(),160,"拖入 PNG 或输入资源纹理路径");y+=20;}
            button(x,y,w/2-2,"向左移",NORMAL,()->{if(index>0){Collections.swap(face(),index,index-1);index--;}});
            button(x+w/2+1,y,w-w/2-1,"复制到另一面",NORMAL,()->{var target=reverse?front:back;target.clear();target.addAll(face());});
        }else{
            var st=selectedStation();label(x,y,"数据来源",INK);y+=13;
            button(x,y,w,st==null?(station.isEmpty()?"手动输入  ▾":"OS 车站离线  ▾"):"OS  /  "+st.name()+"  ▾",NORMAL,()->{picker="选择车站";choicePage=0;});y+=19;
            if(st!=null&&board.kind()==BoardDesign.Kind.PLATFORM){
                String name=st.tracks().stream().filter(t->t.id().equals(track)).map(SignalsReader.Choice::name).findFirst().orElse("选择番线");
                button(x,y,w,name+"  ▾",NORMAL,()->{picker="选择番线";choicePage=0;});y+=19;
            }
            button(x,y,w,english?"日英轮播 · 开":"日英轮播 · 关",NORMAL,()->english=!english);y+=20;
            if(!station.isEmpty()){label(x,y+3,"时刻、行先与停站由 OS 发布",MUTED);return;}
            if(rows.isEmpty())return;
            var r=rows.get(index);serviceFields=new EditBox[6];
            String[] names={"时刻","种别 / 车次","行先","英文","番线","辆数"};
            String[] vals={r.time(),r.service(),r.destination(),r.english(),r.platform(),""+r.cars()};int[] limits={5,16,32,48,24,2};
            for(int i=0;i<6;i++){int cx=x+(i%2)*(w/2+1),cy=y+(i/2)*30;label(cx,cy,names[i],MUTED);serviceFields[i]=box(cx,cy+11,w/2-2,vals[i],limits[i],names[i]);}
        }
    }
    private SignalsReader.Choice selectedStation(){return catalog.stream().filter(s->s.id().equals(station)).findFirst().orElse(null);}
    private void choices(int x,int y,int w){
        label(x,y+3,picker,INK);button(x+w-37,y-2,37,"返回",NORMAL,()->picker="");y+=23;
        if(picker.equals("图块类型")){
            var values=BoardDesign.Symbol.values();int cell=w/3;
            for(int i=0;i<values.length;i++){
                final int n=i;button(x+i%3*cell,y+i/3*20,cell-2,SYMBOLS[i],face().get(index).symbol()==values[i]?SELECTED:NORMAL,()->{
                    var a=face().get(index);face().set(index,new BoardDesign.Tile(values[n],a.ja(),a.en(),a.color(),a.span(),a.image()));picker="";
                });
            }
            return;
        }
        boolean stations=picker.equals("选择车站");
        var options=new ArrayList<SignalsReader.Choice>();
        if(stations){options.add(new SignalsReader.Choice("","手动输入",List.of()));options.addAll(catalog);}
        else if(selectedStation()!=null)options.addAll(selectedStation().tracks());
        int size=Math.max(1,(winH-y-60)/19);choicePage=Math.clamp(choicePage,0,Math.max(0,(options.size()-1)/size));
        for(int i=choicePage*size;i<Math.min(options.size(),(choicePage+1)*size);i++){
            var opt=options.get(i);button(x,y+(i%size)*19,w,opt.name(),opt.id().equals(stations?station:track)?SELECTED:LIST,()->{
                if(stations){station=opt.id();track=opt.tracks().isEmpty()?"":opt.tracks().getFirst().id();}
                else track=opt.id();picker="";index=startEntry=0;
            });
        }
        if(options.size()>size){
            int bottom=winH-51;button(x,bottom,w/2-2,"上一页",NORMAL,()->choicePage--);button(x+w/2,bottom,w/2,"下一页",NORMAL,()->choicePage++);
        }
    }
    private void acceptFields(){
        if(!fieldsDirty)return;
        if(ja!=null){var a=face().get(index);face().set(index,new BoardDesign.Tile(a.symbol(),ja.getValue(),en.getValue(),color.getValue(),a.span(),image==null?a.image():image.getValue()));}
        if(serviceFields!=null){var s=serviceFields;rows.set(index,new BoardDesign.Row(s[0].getValue(),s[1].getValue(),s[2].getValue(),s[3].getValue(),s[4].getValue(),Integer.parseInt(s[5].getValue())));}
        fieldsDirty=false;
    }
    private void template(boolean save){
        try{
            String name=template.strip();if(!name.matches("[\\p{L}\\p{N}_ -]{1,32}"))throw new IllegalArgumentException("模板名仅限文字、数字、空格、横线或下划线");
            var dir=BoardFaces.folder().resolve("templates");Files.createDirectories(dir);var path=dir.resolve(name+".json");
            if(save)Files.writeString(path,design().json());else{
                var d=BoardDesign.parse(Files.readString(path));load(d.rotate(heading));
                for(var t:java.util.stream.Stream.concat(front.stream(),back.stream()).distinct().toList())if(t.image().matches("[a-f0-9]{64}")){
                    var png=BoardFaces.folder().resolve("cache/"+t.image()+".png");if(Files.isRegularFile(png))BoardFaces.importIcon(png,board.getBlockPos());}
            }
            notice=save?"模板已保存":"模板已载入";
        }catch(java.io.IOException ex){throw new IllegalArgumentException("模板读写失败");}
    }
    @Override public void onFilesDrop(List<Path> paths){
        if(!guide()||face().isEmpty()||paths.isEmpty())return;
        try{acceptFields();var a=face().get(index);String hash=BoardFaces.importIcon(paths.getFirst(),board.getBlockPos());
            face().set(index,new BoardDesign.Tile(BoardDesign.Symbol.IMAGE,a.ja(),a.en(),a.color(),a.span(),hash));notice="图案已导入";init();}
        catch(Exception ex){notice=Objects.toString(ex.getMessage(),"导入失败");}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float dt){}
    @Override public boolean mouseClicked(double x,double y,int button){
        dragging=button==0&&(!compact||page==0)&&x>=left&&x<left+split&&y>=top+46&&y<top+viewBottom;
        return dragging||super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseReleased(double x,double y,int button){dragging=false;return super.mouseReleased(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(dragging){previewAngle+=dx;return true;}return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(x>=left&&x<left+split&&y>=top+viewBottom&&y<top+winH-27){
            try{acceptFields();startEntry+=dy<0?2:-2;init();}catch(RuntimeException ignored){}return true;
        }return super.mouseScrolled(x,y,dx,dy);
    }
    private void preview(GuiGraphics g){
        int x=left+1,y=top+24,w=split-2,h=viewBottom-24;
        g.enableScissor(x,y,x+w,y+h);g.fill(x,y,x+w,y+h,0xff202226);
        for(int i=x+12;i<x+w;i+=16)for(int j=y+12;j<y+h;j+=16)g.fill(i,j,i+1,j+1,0xff393c43);
        var p=g.pose();p.pushPose();p.translate(x+w/2f,y+h*.57f,75);
        float scale=Math.min((h-21)*.98f,(w-44f)/boardWidth);
        p.scale(scale,-scale,scale);p.mulPose(Axis.XP.rotationDegrees(8));p.mulPose(Axis.YP.rotationDegrees(previewAngle+(guide()&&reverse?166:-14)));
        var feed=!station.isEmpty()&&station.equals(board.design().station())&&track.equals(board.design().track())?board.feed():BoardFeed.MANUAL;
        com.mojang.blaze3d.platform.Lighting.setupForFlatItems();
        if(!board.fixture().isEmpty()){
            p.mulPose(Axis.YP.rotationDegrees(180-design().heading()*360f/BoardDesign.STEPS));
            p.translate(-.5,-.6,-.5);
            FixtureArtwork.draw(board,design(),board.placement(),p,g.bufferSource(),LightTexture.FULL_BRIGHT,true);
        }else BoardRenderer.model(p,g.bufferSource(),design(),board.kind(),feed,LightTexture.FULL_BRIGHT,!guide()&&reverse,board.getBlockPos());g.flush();p.popPose();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        g.drawString(font,"拖动旋转",x+9,y+h-12,0xff9199a7,false);
        g.disableScissor();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        g.fill(0,0,width,height,0x920b0d10);
        g.fill(left,top,left+winW,top+winH,0xff24262b);
        g.fill(left,top,left+winW,top+23,0xff303239);
        g.fill(left+9,top+6,left+12,top+17,0xff86a9ec);
        g.drawString(font,guide()?"导向牌编辑器":board.kind()==BoardDesign.Kind.CONCOURSE?"检票口发车标编辑器":"站台发车标编辑器",left+18,top+8,INK,false);
        try{acceptFields();}catch(RuntimeException ignored){}
        if(!compact||page==0){preview(g);g.fill(left,top+viewBottom,left+split,top+viewBottom+1,0xff42454d);}
        if(!compact){g.fill(left+split,top+23,left+winW,top+winH-27,0xff292b31);g.fill(left+split,top+23,left+split+1,top+winH-27,0xff44464e);}
        for(var c:captions)g.drawString(font,c.text,left+c.x,top+c.y,c.color,false);
        g.fill(left,top+winH-27,left+winW,top+winH,0xff303239);
        for(var f:fields){g.fill(left+f.x,top+f.y,left+f.x+f.width,top+f.y+16,0xff1d1f24);
            g.renderOutline(left+f.x,top+f.y,f.width,16,f.input.isFocused()?0xff799bd2:0xff474a52);}
        super.render(g,mx,my,dt);g.renderOutline(left,top,winW,winH,0xff535761);
        if(!notice.isEmpty()){
            int sw=Math.min(font.width(notice)+10,winW-16);
            g.fill(left+6,top+winH-43,left+6+sw,top+winH-28,0xff343e50);
            g.drawString(font,font.plainSubstrByWidth(notice,sw-6),left+10,top+winH-39,0xffcfddf3,false);
        }
    }
}
