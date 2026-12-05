package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.switches.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TurnoutLayoutPayload(BlockPos pos,int opening) implements CustomPacketPayload {
    public static final Type<TurnoutLayoutPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"set_turnout_layout"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TurnoutLayoutPayload> STREAM_CODEC=StreamCodec.composite(BlockPos.STREAM_CODEC,TurnoutLayoutPayload::pos,ByteBufCodecs.VAR_INT,TurnoutLayoutPayload::opening,TurnoutLayoutPayload::new);
    @Override public Type<TurnoutLayoutPayload> type(){return TYPE;}
    public static void handle(TurnoutLayoutPayload p,IPayloadContext context){context.enqueueWork(()->{
        if(context.player() instanceof net.minecraft.server.level.ServerPlayer player)TurnoutLayoutServer.change(player,p.pos,p.opening);
    });}
}
