package com.omiyaplus.railx.research;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.station.*;
import com.omiyaplus.railx.station.client.StationRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.*;

@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class StationRailingCheck {
    private static final BlockPos A=new BlockPos(8,171,2), B=A.south(6), C=B.east(5).south(4).above();
    private static int ticks;
    private static int editorTick;
    private static final BlockPos SIGN = new BlockPos(1,174,15);
    private static volatile boolean ready;
    private static final boolean reload=Boolean.getBoolean("omiya.fenceReload");
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static void click(ServerPlayer player,BlockPos node,float yaw) {
        player.setYRot(yaw);
        var support=node.below();
        var hit=new BlockHitResult(Vec3.atBottomCenterOf(node),Direction.UP,support,false);
        check(player.getMainHandItem().useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)).consumesAction(),"click "+node);
    }
    private static void setup(ServerPlayer player){
        var level=player.serverLevel();
        player.setGameMode(GameType.CREATIVE);
        level.setDayTime(3500);level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false,player.server);
        level.setBlockAndUpdate(SIGN,com.omiyaplus.railx.board.BoardContent.GUIDE.block().get().defaultBlockState());
        player.teleportTo(level,2.5,174,13.5,-129,18);
        player.getAbilities().flying=true;player.onUpdateAbilities();
        if(!reload){
            for(int x=4;x<17;x++)for(int z=-1;z<16;z++)level.setBlockAndUpdate(new BlockPos(x,170,z),Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(C.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND,PlatformContent.TUBE_RAIL.toStack());
            click(player,A,0);click(player,B,0);
            player.setItemInHand(InteractionHand.MAIN_HAND,PlatformContent.PICKET_RAIL.toStack());
            click(player,B,0);click(player,C,-90);
            player.setYRot(-129);player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND,com.simibubi.create.AllItems.WRENCH.asStack());
        var index=PlatformData.get(level).stations;
        var links=index.links(B);
        check(links.size()==2,"shared node");
        var tube=links.stream().filter(s->s.kind()==StationSpan.Kind.TUBE_RAIL).findFirst().orElseThrow();
        var rail=links.stream().filter(s->s.kind()==StationSpan.Kind.PICKET_RAIL).findFirst().orElseThrow();
        check(tube.touches(A)&&rail.touches(C),"two-point endpoints");
        check(rail.at(.5).distanceTo(rail.a().lerp(rail.b(),.5))>.1,"curved grade");
        var point=rail.at(.5);
        var pieces=new ArrayList<VoxelShape>();
        index.collisions(new AABB(point,point.add(.03,.6,.03)).inflate(.03),pieces);
        check(!pieces.isEmpty(),"collision on fence");
        pieces.clear();index.collisions(new AABB(point,point.add(.1,.2,.1)).move(0,2,0),pieces);check(pieces.isEmpty(),"clear above fence");
        var probe=new StationIndex();probe.load(index.save());probe.remove(rail.control());
        check(probe.links(B).size()==1 && !probe.hasNode(C),"unlink retains neighbour");
        ready=true;
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();
        if(!Boolean.getBoolean("omiya.fenceCheck")||mc.player==null||mc.getSingleplayerServer()==null)return;
        try {
            if(++ticks==4){
                var server=mc.getSingleplayerServer();var id=mc.player.getUUID();
                server.execute(()->{try{setup(server.getPlayerList().getPlayer(id));}catch(Throwable e){e.printStackTrace();System.out.println("FENCE_SETUP_FAILED");mc.execute(mc::stop);}});
            }
            if(ticks<85||!ready)return;
            check(PlatformClientState.stations.links(B).size()==2,"sync");
            var tab=BuiltInRegistries.CREATIVE_MODE_TAB.get(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_equipment"));
            CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(),true,mc.level.registryAccess());
            check(tab.getDisplayItems().size()==10+com.omiyaplus.railx.board.Fixture.NEW.size(),"creative entries "+tab.getDisplayItems().size());
            check(tab.contains(PlatformContent.PICKET_RAIL.toStack())&&tab.contains(PlatformContent.SCREEN_DOOR_ITEM.toStack()),"tab contents");
            check(BuiltInRegistries.ITEM.getKey(tab.getIconItem().getItem()).getPath().equals("station_equipment_icon"),"station tab icon");
            if(StationRenderer.draws==0 && ticks<200)return;
            check(StationRenderer.draws>0,"station VBO draws");
            if(ticks<100)return;
            int step=++editorTick;
            if(step==1){
                Screenshot.grab(mc.gameDirectory,"station-railings.png",mc.getMainRenderTarget(),ignored->{});
                var gui=new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player,mc.level.enabledFeatures(),true);
                mc.setScreen(gui);
                var pages=gui.getClass().getDeclaredField("pages");pages.setAccessible(true);
                for(Object o:(List<?>)pages.get(gui)){
                    var page=(net.neoforged.neoforge.client.gui.CreativeTabsScreenPage)o;
                    if(page.getVisibleTabs().contains(tab)){gui.setCurrentPage(page);break;}
                }
                var select=gui.getClass().getDeclaredMethod("selectTab",CreativeModeTab.class);select.setAccessible(true);select.invoke(gui,tab);
                for(var stack:tab.getDisplayItems())check(mc.getItemRenderer().getModel(stack,mc.level,null,0)!=mc.getModelManager().getMissingModel(),"missing item "+stack);
            }
            if(step==8)Screenshot.grab(mc.gameDirectory,"station-equipment-tab.png",mc.getMainRenderTarget(),ignored->{});
            if(step==10){
                mc.player.closeContainer();
                mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(SIGN.getCenter(),Direction.SOUTH,SIGN,false));
            }
            if(step==22){
                check(mc.screen instanceof com.omiyaplus.railx.board.client.BoardScreen,"wrench opened guide editor");
                mc.screen.onFilesDrop(List.of(mc.gameDirectory.toPath().resolve("exported-board.png")));
            }
            if(step==28){
                mc.screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().equals("应用"))
                    .map(net.minecraft.client.gui.components.Button.class::cast).findFirst().orElseThrow().onPress();
            }
            if(step==48){
                var board=(com.omiyaplus.railx.board.BoardEntity)mc.level.getBlockEntity(SIGN);
                var hash=com.omiyaplus.railx.platform.door.DoorAssets.hash(java.nio.file.Files.readAllBytes(mc.gameDirectory.toPath().resolve("exported-board.png")));
                check(board.design().front().stream().anyMatch(t->t.image().equals(hash)),"exported PNG echoed from server");
                System.out.println("STATION_RAILINGS_PASS reload="+reload+" draws="+StationRenderer.draws);mc.stop();}
        }catch(Throwable e){e.printStackTrace();System.out.println("FENCE_CHECK_FAILED");mc.stop();}
    }
}
