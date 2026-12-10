package com.omiyaplus.railx.research;

import com.omiyaplus.railx.board.*;
import com.omiyaplus.railx.board.client.*;
import com.simibubi.create.AllItems;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationFixtureCheck {
    private static final boolean RELOAD=Boolean.getBoolean("omiya.fixtureReload");
    private static final BlockPos START=new BlockPos(0,161,4);
    private static final List<BoardContent.Entry> entries=new ArrayList<>();
    private static volatile boolean ready;
    private static int tick;
    private static BlockPos pos(int i){return START.offset(i%5*4,0,-(i/5)*4);}
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void setup(ServerPlayer p) {
        var level=p.serverLevel();
        p.setGameMode(GameType.CREATIVE);p.teleportTo(level,1,162.4,7.1,180,16);p.getAbilities().flying=true;p.onUpdateAbilities();level.setDayTime(3800);
        for(int x=-1;x<3;x++)for(int z=-2;z<2;z++)level.getChunk(x,z);
        entries.addAll(BoardContent.FIXTURES);entries.add(BoardContent.PLATFORM);entries.add(BoardContent.CONCOURSE);
        if(!RELOAD){
            for(int x=-4;x<21;x++)for(int z=-15;z<11;z++)level.setBlockAndUpdate(new BlockPos(x,160,z),Blocks.SMOOTH_STONE.defaultBlockState());
        }
        for(int i=0;i<entries.size();i++){
            var at=pos(i);var entry=entries.get(i);
            if(!RELOAD){
                // Place at oblique look angles in all four quadrants.
                p.setYRot(163f+(i>=2 && i<=5?(i-2)*90:0));
                level.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());p.setItemInHand(InteractionHand.MAIN_HAND,entry.item().toStack());
                var hit=new BlockHitResult(Vec3.atBottomCenterOf(at),Direction.UP,at.below(),false);
                require(p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,hit)).consumesAction(),"place "+i);
            }
            require(level.getBlockState(at).is(entry.block().get()),"block "+i);var be=(BoardEntity)level.getBlockEntity(at);
            require(be!=null&&!be.outline().isEmpty(),"outline "+i);
            if(!RELOAD && Fixture.display(be.fixture())){
                var d=be.design();be.edit(new BoardDesign(d.heading(),d.width(),d.mount(),d.front(),d.back(),"","",List.of(
                    new BoardDesign.Row("10:15","快速","東京","Tokyo","2",10,"浦和・赤羽・上野",false),
                    new BoardDesign.Row("10:18","各駅停車","大船","Ofuna","1",10),
                    new BoardDesign.Row("10:22","上越新幹線","新潟","Niigata","13",12),
                    new BoardDesign.Row("10:38","上越新幹線","越後湯沢","Echigo-Yuzawa","14",12),
                    new BoardDesign.Row("10:45","東北新幹線","仙台","Sendai","15",10),
                    new BoardDesign.Row("10:51","東北新幹線","盛岡","Morioka","16",10)),true));
            }
            if(Fixture.gate(be.fixture())&&!RELOAD){be.setOpen(true);require(be.isOpen(),"gate");be.setOpen(false);}
        }
        var home=p.position();
        for(int i=0;i<entries.size();i++){
            var loc=pos(i);var be=(BoardEntity)level.getBlockEntity(loc);var state=be.getBlockState();
            if(Set.of("bench","priority","shelter").contains(be.fixture())){
                p.teleportTo(level,loc.getX()+.5,loc.getY()+1,loc.getZ()+1,180,0);
                state.useWithoutItem(level,p,new BlockHitResult(loc.getCenter(),Direction.UP,loc,false));
                require(p.getVehicle() instanceof FixtureSeat,"sit "+be.fixture());p.stopRiding();
            }
            if(be.fixture().equals("gate")||be.fixture().equals("wide-gate")){
                p.teleportTo(level,loc.getX()+.5,loc.getY(),loc.getZ()+1,0,0);be.senseGate(level);require(be.isOpen(),"proximity open");
                p.teleportTo(level,loc.getX()+4,loc.getY(),loc.getZ()+4,0,0);be.senseGate(level);require(!be.isOpen(),"proximity close");
            }
        }
        for(String name:List.of("gate","wide-gate","shelter")){
            var loc=pos(Fixture.NEW.indexOf(name));var b=(BoardEntity)level.getBlockEntity(loc);
            var matrix=Fixture.transform(name,b.design(),b.placement());
            if(Fixture.gate(name))b.setOpen(true);
            for(double z=-1.4;z<(name.equals("shelter")?.01:.21);z+=.1){
                var center=matrix.transformPosition(new org.joml.Vector3f(name.equals("shelter")?.58f:0,.05f,(float)z));
                var feet=Vec3.atLowerCornerOf(loc).add(new Vec3(center));
                var playerBox=new AABB(feet.x-.3,feet.y,feet.z-.3,feet.x+.3,feet.y+1.8,feet.z+.3);
                require(level.noCollision(p,playerBox),"blocked passage "+name+" at "+z);
            }
            if(Fixture.gate(name))b.setOpen(false);
            System.out.println("FIXTURE_PASSAGE "+name);
        }
        p.teleportTo(level,home.x,home.y,home.z,180,16);
        {
            p.teleportTo(level,START.getX()+2.25,START.getY()+.65,START.getZ()+3.1,146,33);
            p.getAbilities().flying=true;p.onUpdateAbilities();
        }
        p.setItemInHand(InteractionHand.MAIN_HAND,AllItems.WRENCH.asStack());ready=true;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(!Boolean.getBoolean("omiya.fixtureCheck")||mc.player==null||mc.getSingleplayerServer()==null)return;
        try{
            mc.options.pauseOnLostFocus=false;if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
            if(tick==0){
                tick++;var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
                server.execute(()->{try{setup(server.getPlayerList().getPlayer(id));}catch(Throwable ex){ex.printStackTrace();mc.execute(mc::stop);}});return;
            }
            if(!ready)return;
            int at=++tick;
            if(at>=54 && at<272){
                var be=(BoardEntity)mc.level.getBlockEntity(START);
                if(at==55){
                    FixtureWorldCheck.font(mc);
                    for(var entry:entries){int i=entries.indexOf(entry);var b=(BoardEntity)mc.level.getBlockEntity(pos(i));
                        int expected=i>=2 && i<=5?Math.floorMod(-(i-2)*64,256):0;
                        if(RELOAD && i==23)expected=1; // The inspector test advances the platform display by one heading step.
                        require(b.design().heading()==expected,"cardinal "+i);
                        require(Fixture.selection(b.fixture(),b.design()).size()<=9,"outline parts "+b.fixture());
                    }
                    if(RELOAD){
                        var panels=be.placement().panels();var face=panels.get("station_north");
                        require(be.placement().x()!=0 && face!=null && face.equals(panels.get("station_south"))
                            && face.lineColor().equals("B04736") && face.light().contains(0) && face.typefaces().get(0).contains("BIZ"),"restored world edit and paired artwork");
                    }
                }
                if(at==68)FixtureWorldCheck.shot(mc,RELOAD?"reloaded":"original");
                if(at==70 && RELOAD){System.out.println("FIXTURE_WORLD_PASS reload");System.out.println("JR_STATION_FIXTURES_PASS reload=true");mc.stop();return;}
                if(at==75){require(mc.screen instanceof FixtureScreen,"wrench screen");}
                if(at==78||at==84||at==90||at==106||at==112||at==118) {
                    int axis=switch(at){case 78->0;case 84->1;case 90->2;case 106->3;case 112->4;default->5;};
                    FixtureWorldCheck.drag((FixtureScreen)mc.screen,axis);
                }
                if(at==96){FixtureWorldCheck.shot(mc,"translate");FixtureWorldCheck.button((FixtureScreen)mc.screen,"旋转");}
                if(at==121){
                    var ui=(FixtureScreen)mc.screen;ui.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow().setValue("开往广州南站");
                }
                if(at==122){var ui=(FixtureScreen)mc.screen;FixtureWorldCheck.button(ui,"中文 粗体");FixtureWorldCheck.button(ui,"线路色");}
                if(at==124){
                    var ui=(FixtureScreen)mc.screen;
                    for(var widget:ui.children())if(widget instanceof net.minecraft.client.gui.components.AbstractWidget sw && sw.getClass().getSimpleName().equals("LinePalette")){
                        ui.mouseClicked(sw.getX()+16,sw.getY()+28,0);ui.mouseDragged(sw.getX()+71,sw.getY()+19,0,55,-9);ui.mouseReleased(sw.getX()+71,sw.getY()+19,0);
                    }
                    ui.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow().setValue("B04736");
                }
                if(at==126)FixtureWorldCheck.shot(mc,"line-palette");
                if(at==127){
                    var ui=(FixtureScreen)mc.screen;FixtureWorldCheck.button(ui,"完成调色");FixtureWorldCheck.button(ui,"字库导入");
                    FixtureWorldCheck.importFont(ui,"biz_udp_gothic_regular.ttf");FixtureWorldCheck.button(ui,"返回编辑");FixtureWorldCheck.button(ui,"本面应用到双面");
                }
                if(at==132){FixtureWorldCheck.shot(mc,"rotate");}
                if(at==134)FixtureWorldCheck.button((FixtureScreen)mc.screen,"应用");
                if(at==153){require(be.placement().x()!=0 && be.placement().yaw()!=0 && be.placement().panels().size()==2,"saved transform");
                    var front=be.placement().panels().get("station_north");require(front.equals(be.placement().panels().get("station_south")) && front.typefaces().get(0).contains("BIZ") && front.light().contains(0) && front.lineColor().equals("B04736"),"persisted paired artwork");FixtureWorldCheck.shot(mc,"applied");}
                if(at==155)mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(START.getCenter(),Direction.SOUTH,START,false));
                if(at==167){
                    var screen=(FixtureScreen)mc.screen;
                    FixtureWorldCheck.drag(screen,0);
                    var file=mc.gameDirectory.toPath().resolve("fixture-check-icon.png");
                    javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(16,16,java.awt.image.BufferedImage.TYPE_INT_ARGB),"png",file.toFile());
                    screen.onFilesDrop(List.of(file));
                    FixtureWorldCheck.button(screen,"取消");
                }
                if(at==177)require(be.placement().x()==3 && be.placement().panels().values().stream().noneMatch(a->!a.image().isEmpty()),"cancel restored placement and artwork");
                if(at>=156 && at<214 && (at-156)%2==0){
                    int i=(at-156)/2;if(i<entries.size()){var b=(BoardEntity)mc.level.getBlockEntity(pos(i));
                        require(b!=null && !Fixture.boxes(b.fixture(),b.design(),b.placement(),b.isOpen()).isEmpty(),"physical "+i);
                        FixtureWorldCheck.pickModel(mc,b);FixtureWorldCheck.checkArtworkAspect(mc,b);
                    }
                }
                if(at==214){var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->{var p=server.getPlayerList().getPlayer(id);
                    var loc=pos(23);p.teleportTo(p.serverLevel(),loc.getX()+.5,loc.getY()-.70,loc.getZ()+2.4,180,6);p.getAbilities().flying=true;p.onUpdateAbilities();});}
                if(at==222){
                    var loc=pos(23);mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(loc.getCenter(),Direction.SOUTH,loc,false));
                }
                if(at==228){
                    var ui=(BoardScreen)mc.screen;
                    var fields=ui.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
                    require(fields.size()==6 && fields.getFirst().getX()>ui.width/2,"right-side content editor");
                    FixtureWorldCheck.button(ui,"字库导入");
                    for(int i=0;i<3;i++)FixtureWorldCheck.button(ui,"应用于");
                    FixtureWorldCheck.importFont(ui,"source_han_bold.otf");FixtureWorldCheck.button(ui,"返回编辑");
                    fields=ui.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
                    fields.get(2).setValue("横浜");fields.get(3).setValue("Yokohama");
                    FixtureWorldCheck.button(ui,"属性");FixtureWorldCheck.button(ui,"+角");FixtureWorldCheck.button(ui,"班次");
                }
                if(at==230){FixtureWorldCheck.button((BoardScreen)mc.screen,"字库导入");}
                if(at==231){FixtureWorldCheck.shot(mc,"font-library");FixtureWorldCheck.button((BoardScreen)mc.screen,"返回编辑");}
                if(at==232){FixtureWorldCheck.shot(mc,"departures-inspector");FixtureWorldCheck.button((BoardScreen)mc.screen,"应用");}
                if(at==235){var led=(BoardEntity)mc.level.getBlockEntity(pos(23));require(led.design().displayFonts().get("destination").contains("Source Han") && led.design().manual().getFirst().destination().equals("横浜") && !led.design().manual().getFirst().via().isEmpty(),"saved service and stops");FixtureWorldCheck.shot(mc,"led");}
                if(at==238){var server=mc.getSingleplayerServer();var id=mc.player.getUUID();server.execute(()->{var p=server.getPlayerList().getPlayer(id);
                    var loc=pos(24);p.teleportTo(p.serverLevel(),loc.getX()+.5,loc.getY()-.71,loc.getZ()+2.7,180,5);p.getAbilities().flying=true;p.onUpdateAbilities();});}
                if(at==258)FixtureWorldCheck.shot(mc,"lcd");
                if(at==266)System.out.println("FIXTURE_WORLD_PASS");return;
            }
            if(at==50){
                CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(),true,mc.level.registryAccess());
                var tab=BuiltInRegistries.CREATIVE_MODE_TAB.get(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_equipment"));
                require(tab.getDisplayItems().size()==33,"expected 33 tab entries "+tab.getDisplayItems().size());
                for(int i=0;i<entries.size();i++){
                    var stack=entries.get(i).item().toStack();require(tab.contains(stack),"in tab "+i);
                    var model=mc.getItemRenderer().getModel(stack,mc.level,null,0);
                    require(model!=mc.getModelManager().getMissingModel()&&!model.getRenderPasses(stack,false).stream().allMatch(pass->pass.getQuads(null,null,mc.level.random).isEmpty()),"item model "+i);
                    var be=(BoardEntity)mc.level.getBlockEntity(pos(i));require(be!=null,"sync "+i);
                    var block=mc.getBlockRenderer().getBlockModel(be.getBlockState());
                    var quads=block.getQuads(be.getBlockState(),null,mc.level.random,be.getModelData(),net.minecraft.client.renderer.RenderType.cutout());
                    require(!quads.isEmpty() && quads.stream().noneMatch(q->q.getSprite().contents().name().getPath().equals("missingno")),"world texture "+be.fixture());
                }
                System.out.println("JR_FIXTURES_LOAD 25 block items, world models and atlas bindings");
                if(RELOAD)return;
                mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(START.getCenter(),Direction.SOUTH,START,false));
            }
            if(at==272){
                var tab=BuiltInRegistries.CREATIVE_MODE_TAB.get(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_equipment"));
                var gui=new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player,mc.level.enabledFeatures(),true);mc.setScreen(gui);
                var pages=gui.getClass().getDeclaredField("pages");pages.setAccessible(true);
                for(Object o:(List<?>)pages.get(gui)){
                    var page=(net.neoforged.neoforge.client.gui.CreativeTabsScreenPage)o;
                    if(page.getVisibleTabs().contains(tab)){gui.setCurrentPage(page);break;}
                }
                var select=gui.getClass().getDeclaredMethod("selectTab",CreativeModeTab.class);select.setAccessible(true);select.invoke(gui,tab);
            }
            if(at==277)Screenshot.grab(mc.gameDirectory,"fixture-tab.png",mc.getMainRenderTarget(),ignored->{});
            if(at==279)mc.player.closeContainer();
            if(at==282)Screenshot.grab(mc.gameDirectory,"jr-equipment-yard.png",mc.getMainRenderTarget(),ignored->{});
            if(at==286 || at==310){
                boolean post=at==310;
                var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
                server.execute(()->{
                    var player=server.getPlayerList().getPlayer(id);var level=player.serverLevel();
                    var loc=pos(post?1:Fixture.NEW.indexOf("priority"));
                    var b=(BoardEntity)level.getBlockEntity(loc);
                    if(post)b.placeFixture(new Fixture.Placement(0,0,32,0,64,0,Map.of("station_north",new Fixture.Art(Map.of(0,"さいたま新駅"),""))));
                    var m=Fixture.transform(b.fixture(),b.design(),b.placement());
                    var local=post?new Vec3(.93,1.15,-.07):new Vec3(.05,.39,-.1);
                    var target=new Vec3(m.transformPosition(local.toVector3f())).add(Vec3.atLowerCornerOf(loc));
                    var delta=new Vec3(m.transformDirection(new org.joml.Vector3f(.4f,.75f,-2.2f)));
                    var eye=target.add(delta);
                    player.teleportTo(level,eye.x,eye.y-player.getEyeHeight(),eye.z,(float)Math.toDegrees(Math.atan2(delta.x,-delta.z)),(float)Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance())));
                    player.getAbilities().flying=true;player.onUpdateAbilities();
                });
            }
            if(at==305||at==330){
                boolean post=at==330;var loc=pos(post?1:Fixture.NEW.indexOf("priority"));
                mc.gameRenderer.pick(1);
                require(mc.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK && h.getBlockPos().equals(loc),"camera missed "+loc+" got "+mc.hitResult);
                FixtureWorldCheck.shot(mc,post?"edited-post":"priority-outline");
                if(post){
                    var center=Vec3.atBottomCenterOf(loc).add(0,1.1,0);
                    var miss=FixtureWorldCheck.cast(mc,center.add(0,1.5,0),center);
                    require(miss==null||miss.getType()!=HitResult.Type.BLOCK||!miss.getBlockPos().equals(loc),"stale outline at former site");
                    mc.gameRenderer.pick(1);mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
                }
            }
            if(at==344){require(mc.screen instanceof FixtureScreen,"wrench outside moved anchor");mc.screen.onClose();}
            if(at>=346 && at<416 && (at-346)%14==0){
                int width=(at-346)/14+1;var server=mc.getSingleplayerServer();
                server.execute(()->{for(int j=23;j<=24;j++){
                    var display=(BoardEntity)server.overworld().getBlockEntity(pos(j));var d=display.design();
                    display.edit(new BoardDesign(d.heading(),width,d.mount(),d.front(),d.back(),d.station(),d.track(),d.manual(),d.bilingual()));
                }});
            }
            if(at>=355 && at<=411 && (at-355)%14==0){
                int width=(at-355)/14+1;
                for(int j=23;j<=24;j++){
                    var display=(BoardEntity)mc.level.getBlockEntity(pos(j));
                    require(display.design().width()==width,"display width round trip");
                    FixtureWorldCheck.checkArtworkAspect(mc,display);
                }
                System.out.println("FIXTURE_TEXT_ASPECT width="+width+" guide/LED/LCD");
            }
            if(at==416){
                var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
                server.execute(()->{
                    var p=server.getPlayerList().getPlayer(id);var loc=START.offset(0,0,4);
                    p.serverLevel().setBlockAndUpdate(loc,BoardContent.GUIDE.block().get().defaultBlockState());
                    p.teleportTo(p.serverLevel(),loc.getX()+.5,loc.getY(),loc.getZ()+2.8,180,19);
                });
            }
            if(at==434){
                var loc=START.offset(0,0,4);mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(loc.getCenter(),Direction.SOUTH,loc,false));
            }
            if(at==445){
                var ui=(BoardScreen)mc.screen;
                FixtureWorldCheck.button(ui,"←");FixtureWorldCheck.button(ui,"线路 JK");
                FixtureWorldCheck.button(ui,"线路色");var hex=ui.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow();
                hex.setValue("25895B");FixtureWorldCheck.button(ui,"完成调色");FixtureWorldCheck.button(ui,"中文 粗体");
                FixtureWorldCheck.button(ui,"字库导入");FixtureWorldCheck.button(ui,"应用于");ui.onFilesDrop(List.of(java.nio.file.Path.of("C:/Windows/Fonts/msyh.ttc")));
                FixtureWorldCheck.button(ui,"返回编辑");FixtureWorldCheck.button(ui,"本面应用到双面");FixtureWorldCheck.button(ui,"应用");
            }
            if(at==459){
                var g=(BoardEntity)mc.level.getBlockEntity(START.offset(0,0,4));
                require(g.design().front().equals(g.design().back()) && g.design().front().get(1).color().equals("25895B") && g.design().front().get(1).light() && !g.design().front().get(1).englishFont().isEmpty(),"guide palette and paired tiles");
                System.out.println("JR_STATION_FIXTURES_PASS reload="+RELOAD);mc.stop();
            }
        }catch(Throwable ex){ex.printStackTrace();System.out.println("JR_STATION_FIXTURES_FAILED");mc.stop();}
    }
}
