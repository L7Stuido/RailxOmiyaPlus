package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TurnoutStylePayload(BlockPos pos,int style) implements CustomPacketPayload {
    public static final Type<TurnoutStylePayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"set_turnout_style"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TurnoutStylePayload> STREAM_CODEC=StreamCodec.composite(BlockPos.STREAM_CODEC,TurnoutStylePayload::pos,ByteBufCodecs.VAR_INT,TurnoutStylePayload::style,TurnoutStylePayload::new);
    @Override public Type<TurnoutStylePayload> type(){return TYPE;}
    public static void handle(TurnoutStylePayload payload,IPayloadContext context){context.enqueueWork(()->{
        if(!(context.player() instanceof ServerPlayer player)||player.isSpectator()||!player.mayBuild()||payload.style<0||payload.style>2
            ||!player.canInteractWithBlock(payload.pos,2)||!player.serverLevel().mayInteract(player,payload.pos)
            ||!(player.getMainHandItem().getItem() instanceof WrenchItem||player.getOffhandItem().getItem() instanceof WrenchItem))return;
        var end=TurnoutEndpoints.find(player.level(),payload.pos);if(end==null)return;
        var value=TurnoutStyle.of(payload.style);TurnoutStyles.get(player.serverLevel()).set(TurnoutEndpoints.group(end),value);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("railxomiyaplus.turnout.changed",value.label()),true);
    });}
}
