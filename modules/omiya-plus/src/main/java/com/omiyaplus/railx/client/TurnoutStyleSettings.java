package com.omiyaplus.railx.client;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.network.TurnoutStylePayload;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import com.simibubi.create.foundation.blockEntity.behaviour.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.List;
import java.util.function.Consumer;

@EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID,value=Dist.CLIENT)
public final class TurnoutStyleSettings {
    private static net.minecraft.world.level.Level cachedLevel;private static BlockPos cachedPos;
    private static long cachedTick=-100,cachedRevision=-1;private static TurnoutStyle cachedStyle=TurnoutStyle.BLADES;
    public static TurnoutStyle value(BlockPos pos){
        var level=Minecraft.getInstance().level;if(level==null)return TurnoutStyle.BLADES;
        long revision=TurnoutStyleInbox.get().revision();
        if(level==cachedLevel&&pos.equals(cachedPos)&&level.getGameTime()-cachedTick<10&&cachedRevision==revision)return cachedStyle;
        var end=com.omiyaplus.railx.switches.client.TurnoutClient.endpoint(pos);cachedLevel=level;cachedPos=pos;cachedTick=level.getGameTime();cachedRevision=revision;
        return cachedStyle=end==null?TurnoutStyle.BLADES:TurnoutStyleInbox.style(TurnoutIds.node(end.node().getLocation()));
    }
    public static int slider(TurnoutStyle style){return style.ordinal()*20;}
    public static TurnoutStyle fromSlider(int value){return TurnoutStyle.of(Math.clamp((value+10)/20,0,2));}
    public static ValueSettingsBoard board(){return new ValueSettingsBoard(Component.translatable("railxomiyaplus.turnout.appearance"),40,20,
        List.of(Component.translatable("railxomiyaplus.turnout.appearance")),new ValueSettingsFormatter(s->fromSlider(s.value()).label()));}
    public static ValueSettingsScreen screen(BlockPos pos,ValueSettingsBoard board,ValueSettingsBehaviour.ValueSettings settings,
        Consumer<ValueSettingsBehaviour.ValueSettings> hover,int netId){
        return new TurnoutValueSettingsScreen(pos,board,settings,hover,netId,new int[][]{{0,20,40}}){
            @Override protected void saveAndClose(double x,double y){
                var mc=Minecraft.getInstance();
                if(mc.getConnection()!=null&&mc.getConnection().hasChannel(TurnoutStylePayload.TYPE))
                    PacketDistributor.sendToServer(new TurnoutStylePayload(pos,fromSlider(getClosestCoordinate((int)x,(int)y).value()).ordinal()));
                else if(mc.player!=null)mc.player.displayClientMessage(Component.translatable("railxomiyaplus.turnout.server_required"),true);
                onClose();
            }
        };
    }
    @SubscribeEvent public static void ordinaryWrench(PlayerInteractEvent.RightClickBlock event){
        if(!event.getLevel().isClientSide||event.getEntity().isShiftKeyDown()||event.getEntity().isSpectator()
            ||event.getLevel().getBlockEntity(event.getPos()) instanceof com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity
            ||!(event.getItemStack().getItem() instanceof WrenchItem))return;
        var end=TurnoutEndpoints.find(event.getLevel(),event.getPos());if(end==null)return;
        event.setCanceled(true);event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        if(TurnoutOpeningSettings.available(event.getPos())){
            var board=new ValueSettingsBoard(Component.translatable("railxomiyaplus.turnout.appearance"),40,20,List.of(Component.translatable("railxomiyaplus.turnout.appearance"),Component.translatable("railxomiyaplus.turnout.opening")),
                new ValueSettingsFormatter(s->s.row()==0?fromSlider(s.value()).label():TurnoutOpening.values()[s.value()<20?0:1].label()));
            Minecraft.getInstance().setScreen(new TurnoutValueSettingsScreen(event.getPos(),board,new ValueSettingsBehaviour.ValueSettings(0,slider(value(event.getPos()))),s->{},0,new int[][]{{0,20,40},{0,40}}){
                @Override protected void saveAndClose(double x,double y){var chosen=getClosestCoordinate((int)x,(int)y);var mc=Minecraft.getInstance();
                    if(chosen.row()==1){if(mc.getConnection()!=null&&mc.getConnection().hasChannel(com.omiyaplus.railx.network.TurnoutLayoutPayload.TYPE))PacketDistributor.sendToServer(new com.omiyaplus.railx.network.TurnoutLayoutPayload(event.getPos(),chosen.value()<20?0:1));
                        else if(mc.player!=null)mc.player.displayClientMessage(Component.translatable("railxomiyaplus.turnout.layout_server_required"),true);}
                    else if(mc.getConnection()!=null&&mc.getConnection().hasChannel(TurnoutStylePayload.TYPE))PacketDistributor.sendToServer(new TurnoutStylePayload(event.getPos(),fromSlider(chosen.value()).ordinal()));
                    onClose();}
            });
        }else Minecraft.getInstance().setScreen(screen(event.getPos(),board(),new ValueSettingsBehaviour.ValueSettings(0,slider(TurnoutStyleInbox.style(TurnoutIds.node(end.node().getLocation())))),s->{},0));
    }
}
