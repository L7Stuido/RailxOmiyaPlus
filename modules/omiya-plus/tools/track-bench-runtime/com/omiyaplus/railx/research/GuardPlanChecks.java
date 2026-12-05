package com.omiyaplus.railx.research;
import net.minecraft.client.*;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
@EventBusSubscriber(modid="omiyatrackchecks",value=Dist.CLIENT)
public final class GuardPlanChecks {
    static int ticks, view;
    static final double[][] cameras={{-412.5,-58,-8.5,-90,80},{-412.5,-60,.5,0,26}};
    static com.omiyaplus.railx.client.TurnoutPlanScreen screen;
    static com.omiyaplus.railx.switches.client.TurnoutScene.GuardRow chosen;
    static net.minecraft.core.BlockPos anchor;
    static java.util.Set<String> nodes;
    static double originalLength; static int retries;
    static void press(String text,int index) {
        var buttons=screen.children().stream().filter(w->w instanceof net.minecraft.client.gui.components.Button).map(w->(net.minecraft.client.gui.components.Button)w)
            .filter(b->b.getMessage().getString().equals(text)).toList();
        buttons.get(index).onPress();
    }
    static double length(com.omiyaplus.railx.switches.client.TurnoutScene.GuardRow row){
        double d=0;for(int i=1;i<row.points().size();i++)d+=row.points().get(i-1).distanceTo(row.points().get(i));return d;
    }
    @SubscribeEvent public static void sample(ClientTickEvent.Post e) throws Exception {
        if(!Boolean.getBoolean("omiya.guardPlanChecks"))return;
        var mc=Minecraft.getInstance();var server=mc.getSingleplayerServer();
        if(mc.player==null || mc.level==null || server==null || view>=cameras.length)return;
        mc.options.pauseOnLostFocus=false;mc.options.hideGui=true;ticks++;
        if(ticks==1){var id=mc.player.getUUID();var v=cameras[view];server.execute(()->{
            var p=server.getPlayerList().getPlayer(id);p.serverLevel().setDayTime(6000);server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL,true);p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(p.serverLevel(),v[0],v[1],v[2],(float)v[3],(float)v[4]);});}
        var packs=mc.getResourceManager().listPacks().map(x->x.packId()).toList();
        if(packs.stream().noneMatch(x->x.contains("Neo_PH")))throw new AssertionError("PH resource pack missing");
        if(view==0 && ticks==150){
            var id=mc.player.getUUID();server.execute(()->{var sp=server.getPlayerList().getPlayer(id);
                sp.setGameMode(GameType.CREATIVE);sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("create:wrench"))));
                sp.teleportTo(sp.serverLevel(),-412.5,-59,-30.5,0,70);});
        }
        if(view==0 && ticks==250){
            anchor=new net.minecraft.core.BlockPos(-413,-60,-32);
            var end=com.omiyaplus.railx.switches.TurnoutEndpoints.find(mc.level,anchor);
            nodes=com.omiyaplus.railx.switches.TurnoutEndpoints.group(end);
            var rows=com.omiyaplus.railx.switches.client.TurnoutClient.guards(nodes);
            if(rows.isEmpty() && ++retries<60){ticks=241;return;}
            chosen=rows.stream().filter(row->!row.closed()).findFirst().orElseThrow();
            originalLength=length(chosen);
            screen=new com.omiyaplus.railx.client.TurnoutPlanScreen(anchor,end);
            mc.setScreen(screen);mc.options.hideGui=false;
            for(int i=0;i<rows.indexOf(chosen);i++)press("›",0);
            System.out.println("PH_EDITOR rows="+rows.size()+" id="+chosen.id()+" length="+originalLength);
        }
        if(view==0 && ticks==258){
            Screenshot.grab(mc.gameDirectory,"v39-plan.png",mc.getMainRenderTarget(),x->{});
            press("+",0);press("+",1);press("+",1);
            for(int index:new int[]{7,8,9,10})((net.minecraft.client.gui.components.Button)screen.children().get(index)).onPress();
            mc.options.hideGui=true;
        }
        if(view==0 && ticks==375){
            var plan=com.omiyaplus.railx.network.GuardPlanPackets.client(chosen.node());
            var edit=plan.guard(chosen.id());
            var row=com.omiyaplus.railx.switches.client.TurnoutClient.guards(nodes).stream().filter(q->q.id()==chosen.id()).findFirst().orElseThrow();
            System.out.println("PH_APPLY "+plan+" length="+length(row));
            if(!plan.modelWidth()||edit.start()!=1||edit.end()!=2||edit.joinStart()||edit.joinEnd()||Math.abs(length(row)-originalLength)<.01)throw new AssertionError(plan);
            var id=mc.player.getUUID();server.execute(()->{var sp=server.getPlayerList().getPlayer(id);sp.setGameMode(GameType.SPECTATOR);sp.teleportTo(sp.serverLevel(),-412.5,-58,-8.5,-90,80);});
        }
        if(ticks==480){var f=com.omiyaplus.railx.switches.client.TurnoutClient.class.getDeclaredField("active");f.setAccessible(true);
            var active=(java.util.List<com.omiyaplus.railx.switches.client.TurnoutBinding>)f.get(null);
            System.out.println("V39_CAMERA "+view+" "+active.stream().filter(b->!b.crossingOnly && b.bounds.distanceToSqr(mc.player.position())<100).map(b->b.nodeId+"/"+b.style).toList());
            Screenshot.grab(mc.gameDirectory,"v39-view-"+view+".png",mc.getMainRenderTarget(),x->{});}
        if(ticks==500){ticks=0;view++;if(view==cameras.length)mc.stop();}
    }
}