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

public class FixtureScreen extends Screen {
    final BoardEntity board;
    final FixtureGizmo gizmo=new FixtureGizmo();
    final int[] axes;
    boolean rotate;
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
        var values=new HashMap<>(a.fields());values.putIfAbsent(field,Fixture.mesh(board.fixture()).slots().get(sid()).get(field).text());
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
        var p=board.placement();panels=new HashMap<>(p.panels());axes=new int[]{p.x(),p.y(),p.z(),p.pitch(),p.yaw(),p.roll()};
        slots=board.fixture().isEmpty()?List.of():Fixture.mesh(board.fixture()).slots().keySet().stream().filter(s->!Fixture.live(s)).sorted().toList();
    }
    BoardDesign design(){return board.design();}
    Fixture.Placement draft(){return new Fixture.Placement(axes[0],axes[1],axes[2],axes[3],axes[4],axes[5],panels);}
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
        if(value.equals(f.text()) && !a.fonts().containsKey(field) && !a.light().contains(field) && !a.typefaces().containsKey(field))values.remove(field);else values.put(field,value);
        storeArt(values,"",a.fonts(),a.light(),a.lineColor());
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
            y+=20;var edit=input(x,y,w,art().fields().getOrDefault(field,source.text()),96,"牌面文字",this::setText);
            y+=20;var language=art().fonts().getOrDefault(field,Fixture.Lettering.AUTO);
            button(x,y,half,"字体 "+switch(language){case AUTO->"自动";case ZH->"中文";case JA->"日文";},NORMAL,()->{
                var a=art();var fonts=new HashMap<>(a.fonts());var next=Fixture.Lettering.values()[(language.ordinal()+1)%3];
                if(next==Fixture.Lettering.AUTO)fonts.remove(field);else fonts.put(field,next);
                var values=new HashMap<>(a.fields());values.put(field,edit.getValue());
                storeArt(values,"",fonts,a.light(),a.lineColor());
            });
            button(x+half+2,y,w-half-2,"中文 "+(art().light().contains(field)?"细体":"粗体"),NORMAL,()->{
                var a=art();var weights=new HashSet<>(a.light());if(!weights.remove(field))weights.add(field);
                var values=new HashMap<>(a.fields());values.put(field,edit.getValue());
                storeArt(values,"",a.fonts(),weights,a.lineColor());
            });
            y+=20;
        }
        String stripe=FixtureArtwork.stripe(board.fixture(),sid());
        if(!stripe.isEmpty()){
            String color=art().lineColor().isEmpty()?stripe:art().lineColor();
            button(x,y,w,"线路色　#"+color,NORMAL,()->chooseColor(color,s->{var a=art();storeArt(a.fields(),a.image(),a.fonts(),a.light(),s);}));
            y+=20;
        }
        if(!opposite().isEmpty()){
            button(x,y,w,"本面应用到双面",NORMAL,()->{
                var other=opposite();if(panels.containsKey(sid()))panels.put(other,art());else panels.remove(other);
                status="已复制到另一面，应用后保存";
            });y+=20;
        }
        button(x,y,w,"恢复本面",NORMAL,()->panels.remove(sid()));
        if(!fields.isEmpty() && y+28<bottom-34)label(x,y+22,"中文字体　"+SignFonts.chineseFamily());
    }
    @Override protected void init(){
        clearWidgets();captions.clear();board.previewInWorld(true);
        leftWidth=Math.min(132,Math.max(82,width/5));panelWidth=Math.min(208,Math.max(145,(width-120)/2));
        right=width-panelWidth-3;top=Math.max(2,(height-268)/2);bottom=Math.min(height-2,top+268);
        int x=right+5,w=panelWidth-10,y=top+22;
        button(5,top+20,leftWidth/2-2,"位移",rotate?NORMAL:SELECTED,()->{rotate=false;gizmo.release();});
        button(5+leftWidth/2,top+20,leftWidth/2-2,"旋转",rotate?SELECTED:NORMAL,()->{rotate=true;gizmo.release();});
        button(5,top+65,leftWidth-3,"复位六轴",NORMAL,()->Arrays.fill(axes,0));
        if(hasContent()||!slots.isEmpty()){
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
            PacketDistributor.sendToServer(new BoardNetwork.Adjust(board.getBlockPos(),revision,BoardDesign.JSON.toJson(draft()),design().json()));onClose();
        });
    }
    @Override public void removed(){board.previewInWorld(false);gizmo.release();super.removed();}
    @Override public void onFilesDrop(List<Path> paths){
        if(paths.isEmpty())return;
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
        boolean overLeft=x<=leftWidth+5 && y>=top && y<=top+105;
        boolean overRight=x>=right && ((y>=top && y<=(collapsed?top+17:bottom)) || y>=bottom-20 && y<=bottom);
        if(btn==0 && !overLeft && !overRight && gizmo.press(this,x,y))return true;
        return super.mouseClicked(x,y,btn);
    }
    @Override public boolean mouseDragged(double x,double y,int btn,double dx,double dy){return gizmo.move(this,x,y)||super.mouseDragged(x,y,btn,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int btn){gizmo.release();return super.mouseReleased(x,y,btn);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float dt){}
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        gizmo.draw(this,g);g.fill(2,top,leftWidth+5,top+104,0xf0202428);g.drawString(font,title,5,top+5,-1,false);
        double unit=rotate?360d/256:1d/16;
        for(int i=0;i<3;i++)g.drawString(font,"XYZ".substring(i,i+1)+String.format(Locale.ROOT,rotate?" %.1f°":" %.2f",axes[i+(rotate?3:0)]*unit),5+i*(leftWidth/3),top+47,0xffdce0de,false);
        if(!collapsed && (hasContent()||!slots.isEmpty()))g.fill(right,top,right+panelWidth,bottom,0xf0202428);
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
