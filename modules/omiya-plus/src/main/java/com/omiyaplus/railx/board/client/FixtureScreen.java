package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import static com.omiyaplus.railx.board.client.InspectorButton.Style.*;

public class FixtureScreen extends Screen implements FixtureGizmo.Editor {
    public FixtureGizmo gizmo(){return gizmo;}
    public int[] axes(){return axes;}
    public boolean rotating(){return rotate;}
    public net.minecraft.world.phys.Vec3 pivot(){
        return net.minecraft.world.phys.Vec3.atLowerCornerOf(board.getBlockPos()).add(.5+axes[0]/16d,axes[1]/16d+(board.fixture().isEmpty()?.55:0),.5+axes[2]/16d);
    }
    public double yawRadians(){return (design().heading()+axes[4])*Math.PI/128+(board.fixture().isEmpty()?0:Math.PI);}
    final BoardEntity board;
    boolean followSignals;
    private final StationSignData suggested;
    private final List<StationSignData> faces;
    private final boolean hasFacesApi,moreFaces;
    Fixture.SignBinding binding;
    private final SignalsReader.Choice zone;
    private BoardDesign staticDesign;
    final FixtureGizmo gizmo=new FixtureGizmo();
    final int[] axes;
    boolean rotate;
    private boolean specifications;
    private int width16,height16,arrayCount=1,pitch16=24;
    private String gateModel;
    private EditBox widthInput,heightInput,countInput,pitchInput;
    private final int revision;
    private final Map<String,Fixture.Art> panels;
    final List<String> slots;
    private int slot,field;
    int right,panelWidth,top,bottom,leftWidth;
    boolean content;
    private boolean collapsed,fontList;
    private int fontPage,fontTarget;
    List<String> fontTargets(){return slots.isEmpty()||Fixture.mesh(board.fixture()).slots().get(sid()).isEmpty()?List.of():List.of("当前文字");}
    String currentFont(int target){return art().typefaces().getOrDefault(field,"");}
    void changeFont(int target,String name){
        var a=art();var fonts=new HashMap<>(a.typefaces());if(name.isEmpty())fonts.remove(field);else fonts.put(field,name);
        var values=new HashMap<>(a.fields());if(!followSignals)values.putIfAbsent(field,Fixture.mesh(board.fixture()).slots().get(sid()).get(field).text());
        panels.put(sid(),new Fixture.Art(values,a.image(),a.fonts(),a.light(),a.lineColor(),fonts));
    }
    private void fontPanel(int x,int y,int w){
        var targets=fontTargets();if(targets.isEmpty()){fontList=false;return;}
        fontTarget=Math.clamp(fontTarget,0,targets.size()-1);
        button(x,y,w,"应用于　"+targets.get(fontTarget),NORMAL,()->fontTarget=(fontTarget+1)%targets.size());y+=21;
        label(x,y,"拖入 TTF / OTF / TTC 导入");y+=14;
        String selected=currentFont(fontTarget);
        label(x,y,font.plainSubstrByWidth("当前　"+(selected.isEmpty()?"自动":selected),w));y+=13;
        var names=SignFonts.choices();int limit=Math.max(1,(bottom-78-y)/18);
        fontPage=Math.clamp(fontPage,0,Math.max(0,(names.size()-1)/limit));
        button(x,y,w,"自动字库",selected.isEmpty()?SELECTED:NORMAL,()->changeFont(fontTarget,""));y+=18;
        for(int i=fontPage*limit;i<Math.min(names.size(),(fontPage+1)*limit);i++){
            String n=names.get(i);button(x,y,w,n,selected.equals(n)?SELECTED:LIST,()->changeFont(fontTarget,n));y+=18;
        }
        if(names.size()>limit){button(x,y,w/2-1,"上一页",NORMAL,()->fontPage--);button(x+w/2+1,y,w/2-1,"下一页",NORMAL,()->fontPage++);}
    }
    String status="";
    private String paletteHex;
    private boolean validHex=true;
    private Consumer<String> applyColor;
    private final List<Caption> captions=new ArrayList<>();
    private record Caption(int x,int y,String text){}
    public FixtureScreen(BoardEntity board,String catalog){
        super(board.getBlockState().getBlock().getName());this.board=board;revision=board.revision();
        var payload=com.google.gson.JsonParser.parseString(catalog);
        var obj=payload.isJsonObject()?payload.getAsJsonObject():new com.google.gson.JsonObject();
        suggested=obj.has("sign")?BoardDesign.JSON.fromJson(obj.get("sign"),StationSignData.class):board.signData();
        zone=obj.has("zone")?BoardDesign.JSON.fromJson(obj.get("zone"),SignalsReader.Choice.class):null;
        hasFacesApi=obj.has("faces");moreFaces=obj.has("moreFaces");
        faces=hasFacesApi?List.of(BoardDesign.JSON.fromJson(obj.get("faces"),StationSignData[].class)):List.of();
        binding=board.placement().signBinding();
        followSignals=board.placement().followSignals();staticDesign=board.design();
        var p=board.placement();width16=p.width16();height16=p.height16();gateModel=p.gateModel();panels=new HashMap<>(p.panels());axes=new int[]{p.x(),p.y(),p.z(),p.pitch(),p.yaw(),p.roll()};
        slots=board.fixture().isEmpty()?List.of():Fixture.mesh(board.fixture()).slots().keySet().stream().filter(s->!Fixture.live(s)).sorted().toList();
    }
    BoardDesign design(){return staticDesign;}
    Fixture.Placement draft(){return new Fixture.Placement(axes[0],axes[1],axes[2],axes[3],axes[4],axes[5],panels,width16,height16,gateModel,followSignals,binding);}
    Fixture.Placement preview(BoardEntity b){return b==board?draft():null;}
    private String sid(){return slots.get(slot);}
    private Fixture.Art art(){return panels.getOrDefault(sid(),new Fixture.Art(Map.of(),""));}
    void commitFields(){}
    final void button(int x,int y,int w,String text,InspectorButton.Style style,Runnable action){
        addRenderableWidget(new InspectorButton(x,y,w,17,text,style,b->{
            try{commitFields();action.run();if(minecraft.screen==this)init();}
            catch(IllegalArgumentException ex){status=Objects.toString(ex.getMessage(),"输入无效");}
        }));
    }
    final EditBox input(int x,int y,int w,String value,int max,String name,Consumer<String> change){
        var edit=new EditBox(font,x,y,w,16,Component.literal(name));edit.setMaxLength(max);edit.setValue(value);
        edit.setResponder(change);addRenderableWidget(edit);return edit;
    }
    final void label(int x,int y,String s){captions.add(new Caption(x,y,s));}
    void contentPanel(int x,int y,int w){}
    boolean hasContent(){return false;}
    private void storeArt(Map<Integer,String> fields,String image,Map<Integer,Fixture.Lettering> fonts,Set<Integer> light,String line){
        if(art().typefaces().isEmpty() && fields.isEmpty() && image.isEmpty() && fonts.isEmpty() && light.isEmpty() && line.isEmpty())panels.remove(sid());
        else panels.put(sid(),new Fixture.Art(fields,image,fonts,light,line,art().typefaces()));
    }
    private void setText(String value){
        var a=art();var values=new HashMap<>(a.fields());var f=Fixture.mesh(board.fixture()).slots().get(sid()).get(field);
        if(!followSignals && value.equals(f.text()) && !a.fonts().containsKey(field) && !a.light().contains(field) && !a.typefaces().containsKey(field))values.remove(field);else values.put(field,value);
        storeArt(values,"",a.fonts(),a.light(),a.lineColor());
    }
    private Fixture.Art shownArt(){
        return previewArtwork(draft()).panels().getOrDefault(sid(),art());
    }
    private StationSignData selectedFace(){
        if(binding.face().isEmpty())return suggested;
        return faces.stream().filter(f->f.passenger().faceId().equals(binding.face()) && f.stationId().equals(binding.station()))
            .findFirst().orElse(board.signData());
    }
    Fixture.Placement previewArtwork(Fixture.Placement raw){return selectedFace().overlay(board.fixture(),raw,design());}
    void clearFace(){binding=new Fixture.SignBinding("","",binding.side(),binding.chinese());}
    private void faceOptions(int x,int y,int w){
        String caption=binding.face().isEmpty()?"自动（"+faces.size()+" 个候选）":"绑定已失效";
        int selected=-1;
        for(int i=0;i<faces.size();i++){
            var f=faces.get(i);
            if(f.passenger().faceId().equals(binding.face()) && f.stationId().equals(binding.station())){
                selected=i;
                caption=f.platform()+" "+f.line()+" "+f.passenger().direction()+" · "+binding.face().substring(0,6);break;
            }
        }
        int index=selected;
        button(x,y,w,font.plainSubstrByWidth("站台面　"+caption,w-5),NORMAL,()->{
            if(index+1>=faces.size()){clearFace();return;}
            var f=faces.get(index+1);
            binding=new Fixture.SignBinding(f.stationId(),f.passenger().faceId(),binding.side(),binding.chinese());
        });
        button(x,y+20,w,"站名／线路　"+(binding.chinese()?"中文":"本地文"),NORMAL,()->
            binding=new Fixture.SignBinding(binding.station(),binding.face(),binding.side(),!binding.chinese()));
        if(Fixture.stationSign(board.fixture())){
            button(x,y+40,w,"正面 A 端　"+switch(binding.side()){case -1->"左";case 1->"右";default->"按轨道方向";},NORMAL,()->
                binding=new Fixture.SignBinding(binding.station(),binding.face(),binding.side()==0?-1:binding.side()==-1?1:0,binding.chinese()));
        }
        if(moreFaces)label(x,y+62,"候选过多，请缩小股道范围");
    }
    private String opposite(){
        String id=sid();String other=id.endsWith("_north")?id.replace("_north","_south"):id.endsWith("_south")?id.replace("_south","_north"):"";
        return slots.contains(other)?other:"";
    }
    final void chooseColor(String initial,Consumer<String> change){paletteHex=initial;validHex=true;applyColor=change;}
    private void palette(int x,int y,int w){
        label(x,y+3,"线路色");
        var hex=input(x+29,y+98,w-29,paletteHex,7,"HEX",s->{});
        Consumer<String> change=s->{
            String value=s.replaceFirst("^#","").toUpperCase(Locale.ROOT);
            validHex=value.matches("[0-9A-F]{6}");
            if(!validHex){status="请输入六位 HEX 颜色";return;}
            status="";paletteHex=value;applyColor.accept(value);
        };
        var field=new LinePalette(x,y+19,w,paletteHex,s->{hex.setValue(s);});
        hex.setResponder(s->{change.accept(s);if(s.replaceFirst("^#","").matches("(?i)[0-9a-f]{6}"))field.set(paletteHex);});
        addRenderableWidget(field);label(x,y+103,"HEX");
        button(x,y+119,w,"完成调色",PRIMARY,()->{if(!hex.getValue().matches("#?[0-9a-fA-F]{6}"))throw new IllegalArgumentException("请输入六位 HEX 颜色");applyColor=null;});
    }
    private void artwork(int x,int y,int w){
        if(slots.isEmpty()){label(x,y+4,"此设施没有可编辑牌面");return;}
        var fields=Fixture.mesh(board.fixture()).slots().get(sid());
        int half=(w-2)/2;
        String side=sid().endsWith("_north")?"正面":sid().endsWith("_south")?"背面":"顶面";
        button(x,y,w,"牌面 "+(slot+1)+"/"+slots.size()+"　"+side,NORMAL,()->{slot=(slot+1)%slots.size();field=0;});
        y+=20;
        if(!fields.isEmpty()){
            var source=fields.get(field);button(x,y,22,"‹",NORMAL,()->field=Math.floorMod(field-1,fields.size()));
            button(x+24,y,w-48,"文字 "+(field+1)+"/"+fields.size()+"　"+source.text(),NORMAL,()->field=(field+1)%fields.size());
            button(x+w-22,y,22,"›",NORMAL,()->field=(field+1)%fields.size());
            y+=20;var edit=input(x,y,w,shownArt().fields().getOrDefault(field,source.text()),96,"牌面文字",this::setText);
            y+=20;var language=art().fonts().getOrDefault(field,Fixture.Lettering.AUTO);
            button(x,y,half,"字体 "+switch(language){case AUTO->"自动";case ZH->"中文";case JA->"日文";},NORMAL,()->{
                var a=art();var fonts=new HashMap<>(a.fonts());var next=Fixture.Lettering.values()[(language.ordinal()+1)%3];
                if(next==Fixture.Lettering.AUTO)fonts.remove(field);else fonts.put(field,next);
                var values=new HashMap<>(a.fields());if(!followSignals)values.put(field,edit.getValue());
                storeArt(values,"",fonts,a.light(),a.lineColor());
            });
            button(x+half+2,y,w-half-2,"中文 "+(art().light().contains(field)?"细体":"粗体"),NORMAL,()->{
                var a=art();var weights=new HashSet<>(a.light());if(!weights.remove(field))weights.add(field);
                var values=new HashMap<>(a.fields());if(!followSignals)values.put(field,edit.getValue());
                storeArt(values,"",a.fonts(),weights,a.lineColor());
            });
            y+=20;
        }
        String stripe=FixtureArtwork.stripe(board.fixture(),sid());
        if(!stripe.isEmpty()){
            String color=shownArt().lineColor().isEmpty()?stripe:shownArt().lineColor();
            button(x,y,w,"线路色　#"+color,NORMAL,()->chooseColor(color,s->{var a=art();storeArt(a.fields(),a.image(),a.fonts(),a.light(),s);}));
            y+=20;
        }
        if(!opposite().isEmpty()){
            button(x,y,w,"本面应用到双面",NORMAL,()->{
                var other=opposite();if(panels.containsKey(sid()))panels.put(other,art());else panels.remove(other);
                status="已复制到另一面，应用后保存";
            });y+=20;
        }
        if (followSignals && !fields.isEmpty()) {
            button(x,y,half,"此栏跟随 OS",NORMAL,()->{
                var a=art();var values=new HashMap<>(a.fields());values.remove(field);
                storeArt(values,a.image(),a.fonts(),a.light(),a.lineColor());
            });
            button(x+half+2,y,w-half-2,"恢复本面",NORMAL,()->panels.remove(sid()));
        } else button(x,y,w,"恢复本面",NORMAL,()->panels.remove(sid()));
        if(!fields.isEmpty() && y+28<bottom-34)label(x,y+22,"中文字体　"+SignFonts.chineseFamily());
    }
    private void specs(int x,int y,int w){
        if(Fixture.sign(board.fixture())){
            label(x,y,"牌面尺寸（格）　0 使用模型原尺寸");
            label(x,y+25,"宽");label(x,y+48,Fixture.floorSign(board.fixture())?"长":"高");
            widthInput=input(x+20,y+20,w-20,Double.toString(width16/16d),8,"宽度",s->{var n=dimension(s);if(n>=0)width16=n;});
            heightInput=input(x+20,y+43,w-20,Double.toString(height16/16d),8,"高度",s->{var n=dimension(s);if(n>=0)height16=n;});
            if(StationSignData.supports(board.fixture())){
                button(x,y+70,w,"跟随 OmiyaSignals　"+(followSignals?"开":"关"),followSignals?SELECTED:NORMAL,()->followSignals=!followSignals);
                if(hasFacesApi)faceOptions(x,y+92,w);
                else if(zone!=null && !zone.tracks().isEmpty()){
                    var tracks=zone.tracks();
                    String current=staticDesign.track();
                    String name=tracks.stream().filter(t->t.id().equals(current)).map(SignalsReader.Choice::name).findFirst().orElse("自动");
                    button(x,y+92,w,"番线　"+name,NORMAL,()->{
                        int index=-1;for(int i=0;i<tracks.size();i++)if(tracks.get(i).id().equals(current))index=i;
                        staticDesign=staticDesign.bind(staticDesign.station(),index+1==tracks.size()?"":tracks.get(index+1).id());
                    });
                }
            }
        }else{
            label(x,y,"横向排列（含当前闸机）");label(x,y+25,"台数");label(x,y+48,"间距／格");
            countInput=input(x+45,y+20,w-45,Integer.toString(arrayCount),2,"台数",s->{try{arrayCount=Integer.parseInt(s);}catch(NumberFormatException ignored){}});
            pitchInput=input(x+45,y+43,w-45,Double.toString(pitch16/16d),8,"间距",s->{var n=dimension(s);if(n>=0)pitch16=n;});
            label(x,y+72,"拖入 .bbmodel（open 动画）");
            button(x,y+92,w,gateModel.isEmpty()?"内置闸门":"恢复内置模型",NORMAL,()->gateModel="");
        }
    }
    int previewCount(){return specifications?Math.clamp(arrayCount,1,16):1;}
    float previewSpacing(){return Math.clamp(pitch16,16,128)/16f;}
    final void showDimensions(){specifications=true;collapsed=false;}
    private static int dimension(String text){
        try{double v=Double.parseDouble(text);return Double.isFinite(v)&&v>=0 && v<=32?(int)Math.round(v*16):-1;}
        catch(NumberFormatException ex){return -1;}
    }
    @Override protected void init(){
        widthInput=heightInput=countInput=pitchInput=null;
        clearWidgets();captions.clear();board.previewInWorld(true);
        leftWidth=Math.min(132,Math.max(82,width/5));panelWidth=Math.min(208,Math.max(145,(width-120)/2));
        right=width-panelWidth-3;top=Math.max(2,(height-268)/2);bottom=Math.min(height-2,top+268);
        int x=right+5,w=panelWidth-10,y=top+22;
        button(5,top+20,leftWidth/2-2,"位移",rotate?NORMAL:SELECTED,()->{rotate=false;gizmo.release();});
        button(5+leftWidth/2,top+20,leftWidth/2-2,"旋转",rotate?SELECTED:NORMAL,()->{rotate=true;gizmo.release();});
        button(5,top+65,leftWidth-3,"复位六轴",NORMAL,()->Arrays.fill(axes,0));
        boolean configurable=Fixture.sign(board.fixture())||Fixture.gate(board.fixture());
        if(configurable)button(5,top+106,leftWidth-3,specifications?"返回编辑":Fixture.sign(board.fixture())?"尺寸／数据源":"排列／模型",specifications?SELECTED:NORMAL,()->{specifications=!specifications;collapsed=false;});
        if(specifications)specs(x,y,w);
        else if(hasContent()||!slots.isEmpty()){
            boolean hasFonts=!fontTargets().isEmpty();
            if(hasFonts)button(right,top,55,fontList?"返回编辑":"字库导入",fontList?SELECTED:NORMAL,()->{fontList=!fontList;collapsed=false;applyColor=null;fontTarget=fontPage=0;});
            int offset=hasFonts?57:0;
            button(right+offset,top,panelWidth-offset,collapsed?"展开编辑　‹":"收起编辑　›",NORMAL,()->collapsed=!collapsed);
            if(!collapsed){
                if(fontList && hasFonts)fontPanel(x,y,w);
                else if(applyColor!=null)palette(x,y,w);
                else{
                    if(hasContent() && !slots.isEmpty()){
                        button(x,y,w/2-1,"内容",content?SELECTED:NORMAL,()->content=true);
                        button(x+w/2+1,y,w/2-1,"牌面",content?NORMAL:SELECTED,()->content=false);y+=20;
                    }
                    if(content && hasContent())contentPanel(x,y,w);else artwork(x,y,w);
                }
            }
        }
        int footer=bottom-20;
        addRenderableWidget(new InspectorButton(5,top+85,leftWidth-3,17,"取消",NORMAL,b->onClose()));
        button(x,footer,w,"应用",PRIMARY,()->{
            if(applyColor!=null && !validHex)throw new IllegalArgumentException("请输入六位 HEX 颜色");
            if(widthInput!=null && (dimension(widthInput.getValue())<0||dimension(heightInput.getValue())<0))
                throw new IllegalArgumentException("尺寸须为 0 至 32 格");
            if(countInput!=null && (!countInput.getValue().matches("[0-9]+") || arrayCount<1 || arrayCount>16 || dimension(pitchInput.getValue())<16 || pitch16>128))
                throw new IllegalArgumentException("台数须为 1 至 16，间距须为 1 至 8 格");
            PacketDistributor.sendToServer(new BoardNetwork.Adjust(board.getBlockPos(),revision,BoardDesign.JSON.toJson(draft()),design().json(),arrayCount,pitch16));onClose();
        });
    }
    @Override public void removed(){board.previewInWorld(false);gizmo.release();super.removed();}
    @Override public void onFilesDrop(List<Path> paths){
        if(paths.isEmpty())return;
        if(Fixture.gate(board.fixture()) && paths.getFirst().getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel")){
            com.omiyaplus.railx.platform.door.client.DoorClientAssets.importFile(board.getBlockPos(),paths.getFirst(),false,id->{
                if(minecraft.screen==this){gateModel=id;specifications=true;status="闸门模型已导入，应用后保存";init();}
            });return;
        }
        if(SignFonts.accepts(paths.getFirst())){
            try{
                var names=fontTargets();if(names.isEmpty())throw new IllegalArgumentException("先选择一个文字栏");
                var name=SignFonts.importFile(paths.getFirst());changeFont(Math.clamp(fontTarget,0,names.size()-1),name);
                status="已导入 "+name;init();
            }catch(Exception ex){status="导入失败 "+Objects.toString(ex.getMessage(),"无法读取字体");}
            return;
        }
        if(slots.isEmpty())return;
        try{String hash=BoardFaces.importIcon(paths.getFirst(),board.getBlockPos());var a=art();storeArt(a.fields(),hash,a.fonts(),a.light(),a.lineColor());status="已导入 PNG";init();}
        catch(Exception ex){status=ex.getMessage();}
    }
    @Override public boolean mouseClicked(double x,double y,int btn){
        boolean overLeft=x<=leftWidth+5 && y>=top && y<=top+125;
        boolean overRight=x>=right && ((y>=top && y<=(collapsed?top+17:bottom)) || y>=bottom-20 && y<=bottom);
        if(btn==0 && !overLeft && !overRight && gizmo.press(this,x,y))return true;
        return super.mouseClicked(x,y,btn);
    }
    @Override public boolean mouseDragged(double x,double y,int btn,double dx,double dy){return gizmo.move(this,x,y)||super.mouseDragged(x,y,btn,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int btn){gizmo.release();return super.mouseReleased(x,y,btn);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float dt){}
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        gizmo.draw(this,g);g.fill(2,top,leftWidth+5,top+((Fixture.sign(board.fixture())||Fixture.gate(board.fixture()))?125:104),0xf0202428);g.drawString(font,title,5,top+5,-1,false);
        double unit=rotate?360d/256:1d/16;
        for(int i=0;i<3;i++)g.drawString(font,"XYZ".substring(i,i+1)+String.format(Locale.ROOT,rotate?" %.1f°":" %.2f",axes[i+(rotate?3:0)]*unit),5+i*(leftWidth/3),top+47,0xffdce0de,false);
        if(!collapsed && (specifications||hasContent()||!slots.isEmpty()))g.fill(right,top,right+panelWidth,bottom,0xf0202428);
        for(var c:captions)g.drawString(font,c.text,c.x,c.y,0xffc3c9d2,false);
        if(!status.isEmpty()){
            var message=font.plainSubstrByWidth(status,panelWidth-8);
            g.fill(right+2,bottom-34,right+6+font.width(message),bottom-21,0xff24272a);
            g.drawString(font,message,right+4,bottom-32,0xffffcf84,false);
        }
        super.render(g,x,y,dt);
    }
    @Override public boolean isPauseScreen(){return false;}
}
