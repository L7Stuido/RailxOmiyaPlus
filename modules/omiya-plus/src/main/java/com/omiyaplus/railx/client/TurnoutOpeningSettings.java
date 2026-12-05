package com.omiyaplus.railx.client;

import com.omiyaplus.railx.network.TurnoutLayoutPayload;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.foundation.blockEntity.behaviour.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.List;

public final class TurnoutOpeningSettings {
    public static TurnoutOpening value(BlockPos pos){var mc=Minecraft.getInstance();if(mc.level==null)return TurnoutOpening.CROSSOVER;var end=com.omiyaplus.railx.switches.client.TurnoutClient.endpoint(pos);
        return end!=null&&SlipRegistry.toe(mc.level.dimension().location().toString(),TurnoutIds.node(end.node().getLocation()),true)>=0?TurnoutOpening.DOUBLE_SLIP:TurnoutOpening.CROSSOVER;}
    public static boolean available(BlockPos pos){var mc=Minecraft.getInstance();if(mc.level==null)return false;var end=TurnoutEndpoints.find(mc.level,pos);if(end==null)return false;
        return value(pos)==TurnoutOpening.DOUBLE_SLIP||FourEndTurnout.available(end);}
    public static ValueSettingsBoard board(){return new ValueSettingsBoard(Component.translatable("railxomiyaplus.turnout.opening"),20,20,List.of(Component.translatable("railxomiyaplus.turnout.opening")),new ValueSettingsFormatter(s->TurnoutOpening.values()[s.value()<10?0:1].label()));}
    public static ValueSettingsScreen screen(BlockPos pos,ValueSettingsBoard board,ValueSettingsBehaviour.ValueSettings settings,int netId){
        return new TurnoutValueSettingsScreen(pos,board,settings,s->{},netId,new int[][]{{0,20}}){@Override protected void saveAndClose(double x,double y){var mc=Minecraft.getInstance();
            if(mc.getConnection()!=null&&mc.getConnection().hasChannel(TurnoutLayoutPayload.TYPE))PacketDistributor.sendToServer(new TurnoutLayoutPayload(pos,getClosestCoordinate((int)x,(int)y).value()<10?0:1));
            else if(mc.player!=null)mc.player.displayClientMessage(Component.translatable("railxomiyaplus.turnout.layout_server_required"),true);onClose();}};
    }
}
