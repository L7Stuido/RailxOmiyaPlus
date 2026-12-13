package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.gui.components.EditBox;
import static com.omiyaplus.railx.board.client.InspectorButton.Style.*;

public final class BoardScreen extends FixtureScreen {
    private final List<SignalsReader.Choice> catalog;
    private final List<BoardDesign.Tile> front=new ArrayList<>(),back=new ArrayList<>();
    private final Map<String,String> displayFonts=new HashMap<>();
    private final List<BoardDesign.Row> rows=new ArrayList<>();
    private int heading,boardWidth,index,page,choicePage;
    private BoardDesign.Mount mount;
    private String station,track,template="default",picker="";
    private boolean reverse,bilingual,dirty;
    private EditBox[] rowInputs;
    private EditBox imageInput;
    private BoardDesign snapshot;
    private static final String[] SYMBOLS={"文字","←","→","↑","↓","出口","电梯","楼梯","无障碍","洗手间","换乘","线路","番线","留白","图案"};

    public BoardScreen(BoardEntity board,String json){
        super(board,json);
        var data=com.google.gson.JsonParser.parseString(json);
        catalog=List.of(BoardDesign.JSON.fromJson(data.isJsonObject()?data.getAsJsonObject().get("catalog"):data,SignalsReader.Choice[].class));
        load(board.design());content=true;
    }
    @Override boolean hasContent(){return true;}
    private void load(BoardDesign d){
        snapshot=d;displayFonts.clear();displayFonts.putAll(d.displayFonts());front.clear();front.addAll(d.front());back.clear();back.addAll(d.back());rows.clear();rows.addAll(d.manual());
        heading=d.heading();boardWidth=d.width();mount=d.mount();station=d.station();track=d.track();bilingual=d.bilingual();index=0;
    }
    @Override BoardDesign design(){return snapshot;}
    private void refresh(){snapshot=new BoardDesign(heading,boardWidth,mount,front,back,station,track,rows,bilingual,displayFonts);}
    @Override protected void init(){rowInputs=null;imageInput=null;dirty=false;refresh();super.init();}
    private static final List<String> DISPLAY_KEYS=List.of("header","service","time","destination","english","platform","notice");
    @Override List<String> fontTargets(){
        if(!content)return super.fontTargets();
        if(guide())return face().isEmpty()?List.of():List.of("当前图块主文","当前图块英文");
        return List.of("标题","种别／车次","时刻","行先","英文行先","番线／编组","停站／通知");
    }
    @Override String currentFont(int target){
        if(!content)return super.currentFont(target);
        if(!guide())return displayFonts.getOrDefault(DISPLAY_KEYS.get(target),"");
        var tile=face().get(index);return target==0?tile.mainFont():tile.englishFont();
    }
    @Override void changeFont(int target,String name){
        if(!content){super.changeFont(target,name);return;}
        if(!guide()){
            var key=DISPLAY_KEYS.get(target);if(name.isEmpty())displayFonts.remove(key);else displayFonts.put(key,name);
        }else{
            var a=face().get(index);
            face().set(index,new BoardDesign.Tile(a.symbol(),a.ja(),a.en(),a.color(),a.span(),a.image(),a.light(),target==0?name:a.mainFont(),target==1?name:a.englishFont()));
        }
        refresh();
    }
    private boolean guide(){return board.fixture().isEmpty();}
    private List<BoardDesign.Tile> face(){return reverse?back:front;}
    private String activeStation(){
        return station.isEmpty() && followSignals && rows.isEmpty()?board.signData().stationId():station;
    }
    private SignalsReader.Choice selected(){return catalog.stream().filter(s->s.id().equals(activeStation())).findFirst().orElse(null);}
    @Override void contentPanel(int x,int y,int w){
        if(!picker.isEmpty()){choices(x,y,w);return;}
        String[] tabs={guide()?"图块":"班次","属性","模板"};
        for(int i=0;i<3;i++){int tab=i;button(x+w*i/3,y,w*(i+1)/3-w*i/3-1,tabs[i],page==i?SELECTED:NORMAL,()->page=tab);}
        y+=22;
        if(page==2){
            label(x,y,"本地模板名");input(x,y+13,w,template,32,"模板名",s->template=s);
            button(x,y+34,w/2-1,"存模板",NORMAL,()->template(true));
            button(x+w/2+1,y+34,w/2-1,"读模板",NORMAL,()->template(false));return;
        }
        if(page==1){
            button(x,y,28,"−角",NORMAL,()->heading=Math.floorMod(heading-1,256));
            label(x+32,y+5,String.format(Locale.ROOT,"%.2f°",heading*360d/256));
            button(x+w-28,y,28,"+角",NORMAL,()->heading=(heading+1)%256);y+=20;
            button(x,y,w/2-1,"牌面尺寸",NORMAL,this::showDimensions);
            button(x+w/2+1,y,w/2-1,new String[]{"吊挂","壁挂","立柱"}[mount.ordinal()],NORMAL,()->mount=BoardDesign.Mount.values()[(mount.ordinal()+1)%3]);y+=20;
            if(!guide()){
                var st=selected();
                button(x,y,w,st!=null?"OS  "+st.name():station.isEmpty()?"数据源　手动输入":"OS 车站离线",NORMAL,()->open("车站"));y+=20;
                if(st!=null && board.kind()==BoardDesign.Kind.PLATFORM){
                    String name=st.tracks().stream().filter(t->(track.isEmpty() && followSignals?board.signData().trackId():track).equals(t.id())).map(SignalsReader.Choice::name).findFirst().orElse("选择番线");
                    button(x,y,w,"番线　"+name,NORMAL,()->open("番线"));y+=20;
                }
                button(x,y,w,bilingual?"日英轮播　开":"日英轮播　关",NORMAL,()->bilingual=!bilingual);
            }
            return;
        }
        if(guide()){
            int part=w/4;
            button(x,y,part-1,"正面",reverse?NORMAL:SELECTED,()->{reverse=false;index=0;});
            button(x+part,y,part-1,"背面",reverse?SELECTED:NORMAL,()->{reverse=true;index=0;});
            button(x+2*part,y,w-2*part,"本面应用到双面",NORMAL,()->{var target=reverse?front:back;target.clear();target.addAll(face());status="已复制到另一面，应用后保存";});
            y+=20;
        }
        var shown=activeStation().isEmpty()?rows:board.feed().rows();
        int size=guide()?face().size():shown.size();
        index=Math.clamp(index,0,Math.max(0,size-1));
        boolean writable=guide()||activeStation().isEmpty();int listW=w-(writable?42:0);
        String title=size==0?(guide()?"尚无图块":"尚无班次"):guide()?SYMBOLS[face().get(index).symbol().ordinal()]+" "+face().get(index).ja():shown.get(index).time()+" "+shown.get(index).destination();
        button(x,y,listW,title+"　▾",NORMAL,()->open("条目"));
        if(writable){
            button(x+listW+2,y,19,"+",NORMAL,this::addEntry);
            button(x+listW+23,y,19,"−",NORMAL,()->{if(size>0){if(guide())face().remove(index);else rows.remove(index);}});
        }
        y+=21;
        if(size==0){label(x,y+3,writable?"用 + 添加第一项":"等待 OS 发车数据");return;}
        if(guide())tile(x,y,w);
        else if(activeStation().isEmpty())row(x,y,w);
        else{var row=shown.get(index);label(x,y+4,row.service()+"  "+row.platform());label(x,y+20,font.plainSubstrByWidth(row.via(),w));}
    }
    private void tile(int x,int y,int w){
        var t=face().get(index);
        button(x,y,w/2-1,SYMBOLS[t.symbol().ordinal()]+"　▾",NORMAL,()->open("图块类型"));
        button(x+w/2+1,y,w/2-1,"跨度 "+t.span(),NORMAL,()->{var a=face().get(index);update(a.symbol(),a.ja(),a.en(),a.color(),a.span()%8+1,a.image(),a.light());});y+=19;
        label(x,y+4,"主文");input(x+27,y,w-27,t.ja(),48,"主文字",s->{var a=face().get(index);update(a.symbol(),s,a.en(),a.color(),a.span(),a.image(),a.light());});y+=18;
        label(x,y+4,"英文");input(x+27,y,w-27,t.en(),64,"英文",s->{var a=face().get(index);update(a.symbol(),a.ja(),s,a.color(),a.span(),a.image(),a.light());});y+=18;
        button(x,y,w/2-1,"线路色 #"+t.color(),NORMAL,()->chooseColor(face().get(index).color(),s->{var a=face().get(index);update(a.symbol(),a.ja(),a.en(),s,a.span(),a.image(),a.light());}));
        button(x+w/2+1,y,w/2-1,"中文 "+(t.light()?"细体":"粗体"),NORMAL,()->{var a=face().get(index);update(a.symbol(),a.ja(),a.en(),a.color(),a.span(),a.image(),!a.light());});y+=19;
        button(x,y,w/2-1,"向左移",NORMAL,()->move(-1));button(x+w/2+1,y,w/2-1,"向右移",NORMAL,()->move(1));y+=19;
        if(t.symbol()==BoardDesign.Symbol.IMAGE)imageInput=input(x,y,w,t.image(),160,"素材标识或拖入 PNG",s->{var a=face().get(index);try{update(a.symbol(),a.ja(),a.en(),a.color(),a.span(),s,a.light());status="";}catch(IllegalArgumentException ex){status=ex.getMessage();}});
    }
    private void move(int delta){int n=index+delta;if(n>=0&&n<face().size()){Collections.swap(face(),index,n);index=n;}}
    private void update(BoardDesign.Symbol symbol,String ja,String en,String color,int span,String image,boolean light){
        var old=face().get(index);face().set(index,new BoardDesign.Tile(symbol,ja,en,color,span,image,light,old.mainFont(),old.englishFont()));refresh();
    }
    private void row(int x,int y,int w){
        var r=rows.get(index);rowInputs=new EditBox[6];
        String[] names={"时刻","种别","行先","英文","番线","辆数"};
        String[] values={r.time(),r.service(),r.destination(),r.english(),r.platform(),""+r.cars()};
        int[] limits={5,16,32,48,24,2};
        for(int i=0;i<6;i++){int xx=x+(i%2)*(w/2+1),yy=y+(i/2)*29;
            label(xx,yy,names[i]);rowInputs[i]=input(xx,yy+10,w/2-2,values[i],limits[i],names[i],s->{dirty=true;try{commitFields();status="";}catch(IllegalArgumentException ex){status=ex.getMessage();}});
        }
    }
    @Override void commitFields(){
        if(imageInput!=null && !imageInput.getValue().equals(face().get(index).image()))throw new IllegalArgumentException("请输入完整素材标识或拖入 PNG");
        if(!dirty||rowInputs==null)return;
        var s=rowInputs;var old=rows.get(index);int cars;
        try{cars=Integer.parseInt(s[5].getValue());}catch(NumberFormatException ex){throw new IllegalArgumentException("辆数须为 0 至 32");}
        rows.set(index,new BoardDesign.Row(s[0].getValue(),s[1].getValue(),s[2].getValue(),s[3].getValue(),s[4].getValue(),cars,old.via(),old.nextDay()));
        refresh();dirty=false;
    }
    private void addEntry(){
        if(guide()){if(face().size()>=12)throw new IllegalArgumentException("每面最多 12 块");index=face().isEmpty()?0:index+1;face().add(index,BoardDesign.Tile.of(BoardDesign.Symbol.TEXT,"駅","Station",2));}
        else{if(rows.size()>=16)throw new IllegalArgumentException("最多 16 条");rows.add(new BoardDesign.Row("08:00","普通","東京","Tokyo","1番線",0));index=rows.size()-1;}
    }
    private void open(String kind){picker=kind;choicePage=0;}
    private void choices(int x,int y,int w){
        label(x,y+4,picker);button(x+w-40,y,40,"返回",NORMAL,()->picker="");y+=20;
        List<String> names=new ArrayList<>();List<SignalsReader.Choice> options=new ArrayList<>();
        switch(picker){
            case "图块类型"->names.addAll(List.of(SYMBOLS));
            case "车站"->{options.add(new SignalsReader.Choice("","手动输入",List.of()));
                if(StationSignData.supports(board.fixture()))options.add(new SignalsReader.Choice("auto","自动识别站界",List.of()));
                options.addAll(catalog);}
            case "番线"->{if(selected()!=null)options.addAll(selected().tracks());}
            default->{if(guide())face().forEach(t->names.add(SYMBOLS[t.symbol().ordinal()]+" "+t.ja()));else (activeStation().isEmpty()?rows:board.feed().rows()).forEach(r->names.add(r.time()+" "+r.destination()));}
        }
        options.forEach(o->names.add(o.name()));
        int limit=Math.max(1,(bottom-58-y)/18);choicePage=Math.min(choicePage,Math.max(0,(names.size()-1)/limit));
        for(int i=choicePage*limit;i<Math.min(names.size(),(choicePage+1)*limit);i++){
            int choice=i;button(x,y,w,names.get(i),LIST,()->{
                switch(picker){
                    case "图块类型"->{var a=face().get(index);update(BoardDesign.Symbol.values()[choice],a.ja(),a.en(),a.color(),a.span(),a.image(),a.light());}
                    case "车站"->{clearFace();var o=options.get(choice);if(o.id().equals("auto")||o.id().isEmpty()){
                            followSignals=o.id().equals("auto");station="";track="";
                        }else{station=o.id();track=o.tracks().size()==1?o.tracks().getFirst().id():"";}index=0;}
                    case "番线"->{clearFace();track=options.get(choice).id();}
                    default->index=choice;
                }
                picker="";
            });y+=18;
        }
        if(names.size()>limit){button(x,y,w/2-1,"上一页",NORMAL,()->choicePage=Math.max(0,choicePage-1));button(x+w/2+1,y,w/2-1,"下一页",NORMAL,()->choicePage++);}
    }
    private void template(boolean save){
        try{
            String name=template.strip();if(!name.matches("[\\p{L}\\p{N}_ -]{1,32}"))throw new IllegalArgumentException("模板名包含无效字符");
            var dir=BoardFaces.folder().resolve("templates");Files.createDirectories(dir);var path=dir.resolve(name+".json");
            if(save)Files.writeString(path,design().json());else{
                load(BoardDesign.parse(Files.readString(path)).rotate(heading));
                for(var t:java.util.stream.Stream.concat(front.stream(),back.stream()).distinct().toList())if(t.image().matches("[a-f0-9]{64}")){
                    var png=BoardFaces.folder().resolve("cache/"+t.image()+".png");if(Files.isRegularFile(png))BoardFaces.importIcon(png,board.getBlockPos());}
            }
            status=save?"模板已保存":"模板已载入";
        }catch(java.io.IOException ex){throw new IllegalArgumentException("模板读写失败");}
    }
    @Override public void onFilesDrop(List<Path> paths){
        if((!paths.isEmpty() && SignFonts.accepts(paths.getFirst())) || !content || !guide()){super.onFilesDrop(paths);return;}
        if(paths.isEmpty()||face().isEmpty())return;
        try{var a=face().get(index);String hash=BoardFaces.importIcon(paths.getFirst(),board.getBlockPos());
            update(BoardDesign.Symbol.IMAGE,a.ja(),a.en(),a.color(),a.span(),hash,a.light());status="已导入 PNG";init();
        }catch(Exception ex){status=ex.getMessage();}
    }
}
