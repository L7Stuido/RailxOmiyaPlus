package com.omiyaplus.railx.research;

import com.google.gson.*;
import com.omiyaplus.railx.board.*;
import com.omiyaplus.railx.board.client.BoardScreen;
import com.simibubi.create.AllItems;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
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
public final class PassengerBoardCheck {
    private static final BlockPos GUIDE=new BlockPos(0,162,0), LED=GUIDE.east(4), HALL=GUIDE.west(4);
    private static final UUID ST=UUID.fromString("1fa93241-b70d-4c0e-bdbf-56015a5f0001"),TR=UUID.fromString("1fa93241-b70d-4c0e-bdbf-56015a5f0002");
    private static int tick,heading;
    private static boolean failed;
    private static final boolean OS=Boolean.getBoolean("omiya.boardsOS"),RELOAD=Boolean.getBoolean("omiya.boardsReload");
    private static Object get(String type,MinecraftServer server)throws Exception{return Class.forName(type).getMethod("get",MinecraftServer.class).invoke(null,server);}
    private static JsonObject json(String s){return JsonParser.parseString(s).getAsJsonObject();}
    private static void schedule(MinecraftServer server)throws Exception{
        var signals=get("jp.omiyalab.omiyasignals.data.DispatchSavedData",server);
        var zone=Class.forName("jp.omiyalab.omiyasignals.model.StationZone");
        var station=json("{'name':'大宮','color':'#337755','group':'','dimension':'minecraft:overworld','minX':0,'maxX':5,'minZ':0,'maxZ':5,'polygon':[],'approaches':[],'tracks':[{'name':'2番線','edgeIds':[],'endpointIds':[],'spans':[],'matchPattern':''}]}");
        station.addProperty("id",ST.toString());station.getAsJsonArray("tracks").get(0).getAsJsonObject().addProperty("id",TR.toString());
        signals.getClass().getMethod("putStation",zone).invoke(signals,BoardDesign.JSON.fromJson(station,zone));
        var ops=get("com.shanhaii.omiyadashpanels.operations.RailwayOperations",server);
        var route=json("{'name':'大宮－東京','steps':[{'action':'ORIGIN','station':'大宮','offsetSeconds':0},{'action':'PASS','station':'浦和','offsetSeconds':150},{'action':'STOP','station':'上野','offsetSeconds':600},{'action':'TERMINATE','station':'東京','offsetSeconds':900}]}");
        var first=route.getAsJsonArray("steps").get(0).getAsJsonObject();first.addProperty("stationId",ST.toString());first.addProperty("trackId",TR.toString());
        var r=ops.getClass().getMethod("putRoute",JsonObject.class).invoke(ops,route);
        var id=(UUID)r.getClass().getMethod("id").invoke(r);int rev=(int)r.getClass().getMethod("revision").invoke(r);
        ops.getClass().getMethod("publish",UUID.class,int.class).invoke(ops,id,rev);
        var svc=json("{'trainNumber':'1542M','departureSecond':29520,'daily':true}");
        svc.addProperty("route",id.toString());ops.getClass().getMethod("putService",JsonObject.class).invoke(ops,svc);
    }
    private static void place(ServerPlayer p,BlockPos pos,BoardContent.Entry type){
        var level=p.serverLevel();var support=pos.below();level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());level.setBlockAndUpdate(support,Blocks.STONE.defaultBlockState());
        p.setItemInHand(InteractionHand.MAIN_HAND,type.item().toStack());
        var result=p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,new BlockHitResult(support.getCenter().add(0,.5,0),Direction.UP,support,false)));
        if(!result.consumesAction()||!(level.getBlockEntity(pos) instanceof BoardEntity))throw new AssertionError("Item placement "+type);
    }
    private static void setup(ServerPlayer p)throws Exception{
        var l=p.serverLevel();p.setGameMode(GameType.CREATIVE);p.teleportTo(l,.5,160.8,4.1f,180,0);p.getAbilities().flying=true;p.onUpdateAbilities();
        l.setDayTime(3000);l.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,p.server);
        if(RELOAD){if(OS&&Boolean.getBoolean("omiya.boardsDispatch"))PassengerRouteCheck.check(l);return;}
        if(OS)schedule(p.server);
        p.setYRot(171.5f);place(p,GUIDE,BoardContent.GUIDE);place(p,LED,BoardContent.PLATFORM);place(p,HALL,BoardContent.CONCOURSE);
        for(var pos:List.of(LED,HALL)){
            var b=(BoardEntity)l.getBlockEntity(pos);var d=b.design();
            b.edit(new BoardDesign(0,3,d.mount(),d.front(),d.back(),OS?ST.toString():"",OS?TR.toString():"",
                List.of(new BoardDesign.Row("08:12","快速","東京","Tokyo","2番線",10)),true));
        }
        p.setYRot(180);p.setItemInHand(InteractionHand.MAIN_HAND,AllItems.WRENCH.asStack());
    }
    private static void require(boolean ok,String detail){if(!ok)throw new AssertionError(detail);}
    private static void fail(Minecraft mc,Throwable ex){failed=true;ex.printStackTrace();System.out.println("PASSENGER_BOARDS_FAIL");mc.execute(mc::stop);}
    @SubscribeEvent public static void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();if(!Boolean.getBoolean("omiya.boards")||Boolean.getBoolean("omiya.boardsLoad")||failed||mc.player==null||mc.getSingleplayerServer()==null)return;
        var server=mc.getSingleplayerServer();var id=mc.player.getUUID();int at=++tick;
        mc.options.pauseOnLostFocus=false;if(mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen)mc.setScreen(null);
        try{
            if(at==1)server.execute(()->{try{setup(server.getPlayerList().getPlayer(id));}catch(Throwable ex){fail(mc,ex);}});
            if(at==65){
                for(var entry:List.of(BoardContent.GUIDE,BoardContent.PLATFORM,BoardContent.CONCOURSE)){
                    var model=mc.getItemRenderer().getModel(entry.item().toStack(),mc.level,null,0);
                    require(model.isGui3d()&&model!=mc.getModelManager().getMissingModel(),"item model");
                }
                for(var pos:List.of(LED,HALL)){
                    var b=(BoardEntity)mc.level.getBlockEntity(pos);require(b!=null,"client board");
                    if(OS){
                        var rows=b.feed().rows();System.out.println("OS_BOARD "+pos+" "+rows);
                        require(b.feed().linked()&&!rows.isEmpty()&&rows.getFirst().via().equals("上野・東京")&&rows.getFirst().destination().equals("東京")&&rows.getFirst().time().endsWith(":12")
                            &&rows.getFirst().platform().equals("2番線")&&rows.getFirst().service().equals("1542M"),"actual OS passenger feed");
                    }else require(!b.feed().linked()&&b.design().manual().size()==1,"manual fallback");
                }
                var g=(BoardEntity)mc.level.getBlockEntity(GUIDE);heading=g.design().heading();require(heading==(RELOAD?7:6),"persisted fine angle "+heading);
                if(RELOAD){
                    var hash=g.design().front().getLast().image();require(hash.matches("[a-f0-9]{64}"),"persisted icon");
                    require(java.nio.file.Files.isRegularFile(mc.gameDirectory.toPath().resolve("railxomiyaplus/signs/cache/"+hash+".png")),"cold client icon download");
                }
                if(!RELOAD){
                    var hit=new BlockHitResult(GUIDE.getCenter(),Direction.SOUTH,GUIDE,false);
                    mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);
                }
            }
            if(at==87&&!RELOAD){
                require(mc.screen instanceof BoardScreen,"wrench editor");
                var screen=mc.screen;
                FixtureWorldCheck.button((BoardScreen)screen,"属性");
                var plus=screen.children().stream().filter(w->w instanceof Button b&&b.getMessage().getString().equals("+角")).map(Button.class::cast).findFirst().orElseThrow();
                plus.onPress();
                FixtureWorldCheck.button((BoardScreen)screen,"图块");FixtureWorldCheck.button((BoardScreen)screen,"←");
                screen.children().stream().filter(w->w instanceof Button b&&b.getMessage().getString().contains("東口")).map(Button.class::cast).findFirst().orElseThrow().onPress();
                var png=mc.gameDirectory.toPath().resolve("test-icon.png");
                var icon=new java.awt.image.BufferedImage(24,24,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                var paint=icon.createGraphics();paint.setColor(java.awt.Color.decode("#eab642"));paint.fillRect(0,0,24,24);
                paint.setColor(java.awt.Color.BLACK);paint.drawString("A1",4,16);paint.dispose();javax.imageio.ImageIO.write(icon,"png",png.toFile());
                screen.onFilesDrop(List.of(png));
            }
            if(at==95&&!RELOAD){
                Screenshot.grab(mc.gameDirectory,"passenger-editor.png",mc.getMainRenderTarget(),ignored->{});
                var screen=mc.screen;
                screen.children().stream().filter(w->w instanceof Button b&&b.getMessage().getString().equals("应用")).map(Button.class::cast).findFirst().orElseThrow().onPress();
            }
            if(at==102)server.execute(()->{var p=server.getPlayerList().getPlayer(id);p.teleportTo(p.serverLevel(),.5,160.8,7.5,180,0);});
            if(at==118)Screenshot.grab(mc.gameDirectory,"passenger-world.png",mc.getMainRenderTarget(),ignored->{});
            if(at==125){
                require(((BoardEntity)mc.level.getBlockEntity(GUIDE)).design().heading()==7,"network edit");
                var b=(BoardEntity)mc.level.getBlockEntity(LED);
                mc.setScreen(new BoardScreen(b,OS?BoardDesign.JSON.toJson(List.of(new SignalsReader.Choice(ST.toString(),"大宮",List.of(new SignalsReader.Choice(TR.toString(),"2番線",List.of()))))):"[]"));
            }
            if(at==137)Screenshot.grab(mc.gameDirectory,"passenger-timetable-editor.png",mc.getMainRenderTarget(),ignored->{});
            if(at==141){
                var b=(BoardEntity)mc.level.getBlockEntity(GUIDE);mc.setScreen(new BoardScreen(b,"[]"));
                mc.screen.init(mc,320,240);
                require(mc.screen.children().stream().anyMatch(w->w instanceof Button btn&&btn.getMessage().getString().equals("属性")),"compact layout");
                mc.screen.children().stream().filter(w->w instanceof Button btn&&btn.getMessage().getString().equals("属性")).map(Button.class::cast).findFirst().orElseThrow().onPress();
                require(mc.screen.children().stream().anyMatch(w->w instanceof Button btn&&btn.getMessage().getString().equals("+角")),"compact inspector");
            }
            if(at==145){System.out.println("PASSENGER_BOARDS_PASS os="+OS+" reload="+RELOAD);mc.stop();
            }
        }catch(Throwable ex){fail(mc,ex);}
    }
}
