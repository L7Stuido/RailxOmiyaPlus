package com.omiyaplus.railx.board.client;

import com.omiyaplus.railx.board.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.nio.file.Path;
import java.util.*;
import static com.omiyaplus.railx.board.client.InspectorButton.Style.*;

public final class FixtureScreen extends Screen{
    final BoardEntity board;
    final FixtureGizmo gizmo=new FixtureGizmo();
    final int[] axes;
    boolean rotate;
    private final String catalog;
    private final int revision;
    private final Map<String,Fixture.Art> panels;
    private final List<String> slots;
    private int slot,field,top,w;
    private String status="";
    public FixtureScreen(BoardEntity board,String catalog){
        super(board.getBlockState().getBlock().getName());this.board=board;this.catalog=catalog;revision=board.revision();
        var p=board.placement();panels=new HashMap<>(p.panels());axes=new int[]{p.x(),p.y(),p.z(),p.pitch(),p.yaw(),p.roll()};
        slots=board.fixture().isEmpty()?List.of():Fixture.mesh(board.fixture()).slots().keySet().stream().filter(s->!Fixture.live(s)).toList();
    }
    Fixture.Placement draft(){return new Fixture.Placement(axes[0],axes[1],axes[2],axes[3],axes[4],axes[5],panels);}
    Fixture.Placement preview(BoardEntity b){return b==board?draft():null;}
    private String sid(){return slots.get(slot);}
    private Fixture.Art art(){return panels.getOrDefault(sid(),new Fixture.Art(Map.of(),""));}
    private void button(int x,int y,int width,String label,Runnable action){addRenderableWidget(new InspectorButton(x,y,width,17,label,NORMAL,b->action.run()));}
    @Override protected void init(){
        clearWidgets();board.previewInWorld(true);
        top=Math.max(2,(height-218)/2);w=Math.min(151,width/3);int x=6;
        button(x,top+18,w/2-1,"位移",()->{rotate=false;gizmo.release();});
        button(x+w/2,top+18,w-w/2,"旋转",()->{rotate=true;gizmo.release();});
        if(!slots.isEmpty()){
            button(x,top+54,w,"牌面 "+(slot+1)+"/"+slots.size()+" "+sid().replace("_north"," 正").replace("_south"," 背"),()->{slot=(slot+1)%slots.size();field=0;init();});
            var fields=Fixture.mesh(board.fixture()).slots().get(sid());
            if(!fields.isEmpty()){
                button(x,top+73,w,"文字 "+(field+1)+"/"+fields.size()+" "+fields.get(field).text(),()->{field=(field+1)%fields.size();init();});
                var edit=new EditBox(font,x,top+92,w,16,Component.literal("牌面文字"));edit.setMaxLength(96);
                edit.setValue(art().fields().getOrDefault(field,fields.get(field).text()));
                edit.setResponder(value->{var values=new HashMap<>(art().fields());if(value.equals(fields.get(field).text())&&!art().fonts().containsKey(field))values.remove(field);else values.put(field,value);
                    if(values.isEmpty())panels.remove(sid());else panels.put(sid(),new Fixture.Art(values,"",art().fonts()));});
                addRenderableWidget(edit);
                var language=art().fonts().getOrDefault(field,Fixture.Lettering.AUTO);
                button(x,top+111,w,"字体  "+switch(language){case AUTO->"自动";case ZH->"中文 · 微软雅黑";case JA->"日文 · JNR";},()->{
                    var fonts=new HashMap<>(art().fonts());var next=Fixture.Lettering.values()[(language.ordinal()+1)%3];
                    if(next==Fixture.Lettering.AUTO)fonts.remove(field);else fonts.put(field,next);
                    var values=new HashMap<>(art().fields());values.put(field,edit.getValue());panels.put(sid(),new Fixture.Art(values,"",fonts));init();
                });
            }
            button(x,top+130,w,"恢复本面",()->{panels.remove(sid());init();});
        }
        if(board.fixture().isEmpty()||Fixture.display(board.fixture())||board.fixture().equals("speaker"))
            button(x,top+151,w,"返回内容编辑",()->minecraft.setScreen(new BoardScreen(board,catalog)));
        button(x,top+171,w,"复位六轴",()->Arrays.fill(axes,0));
        button(x,top+192,w/2-1,"应用",()->{PacketDistributor.sendToServer(new BoardNetwork.Adjust(board.getBlockPos(),revision,BoardDesign.JSON.toJson(draft())));onClose();});
        button(x+w/2,top+192,w-w/2,"取消",this::onClose);
    }
    @Override public void removed(){board.previewInWorld(false);gizmo.release();super.removed();}
    @Override public void onFilesDrop(List<Path> paths){
        if(slots.isEmpty()||paths.isEmpty())return;
        try{String hash=BoardFaces.importIcon(paths.getFirst(),board.getBlockPos());panels.put(sid(),new Fixture.Art(art().fields(),hash,art().fonts()));status="已导入 PNG";init();}
        catch(Exception ex){status=ex.getMessage();}
    }
    @Override public boolean mouseClicked(double x,double y,int btn){
        if(btn==0 && (x>w+10 || y<top || y>top+215) && gizmo.press(this,x,y))return true;
        return super.mouseClicked(x,y,btn);
    }
    @Override public boolean mouseDragged(double x,double y,int btn,double dx,double dy){return gizmo.move(this,x,y)||super.mouseDragged(x,y,btn,dx,dy);}
    @Override public boolean mouseReleased(double x,double y,int btn){gizmo.release();return super.mouseReleased(x,y,btn);}
    @Override public void renderBackground(GuiGraphics g,int x,int y,float dt){}
    @Override public void render(GuiGraphics g,int x,int y,float dt){
        gizmo.draw(this,g);g.fill(2,top,w+10,top+214,0xef202428);g.drawString(font,title,6,top+4,-1,false);
        String values=String.format(Locale.ROOT,rotate?"X %.1f° Y %.1f° Z %.1f°":"X %.2f Y %.2f Z %.2f",axes[rotate?3:0]*(rotate?360d/256:1d/16),axes[rotate?4:1]*(rotate?360d/256:1d/16),axes[rotate?5:2]*(rotate?360d/256:1d/16));
        g.drawString(font,values,6,top+39,0xffdce0de,false);
        if(!status.isEmpty())g.drawString(font,status,6,top+216,-1,false);
        super.render(g,x,y,dt);
    }
    @Override public boolean isPauseScreen(){return false;}
}