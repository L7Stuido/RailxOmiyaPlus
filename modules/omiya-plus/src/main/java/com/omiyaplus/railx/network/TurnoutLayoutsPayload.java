package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.switches.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TurnoutLayoutsPayload(String dimension,long revision,int page,int pages,CompoundTag component) implements CustomPacketPayload {
    public static final Type<TurnoutLayoutsPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"turnout_layouts"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TurnoutLayoutsPayload> STREAM_CODEC=StreamCodec.of((b,p)->{b.writeUtf(p.dimension,256);b.writeVarLong(p.revision);b.writeVarInt(p.page);b.writeVarInt(p.pages);b.writeNbt(p.component);},b->{
        String dimension=b.readUtf(256);long revision=b.readVarLong();int page=b.readVarInt(),pages=b.readVarInt();if(pages<1||pages>4096||page<0||page>=pages)throw new IllegalArgumentException("Invalid layout page");
        var tag=b.readNbt();if(tag==null)throw new IllegalArgumentException("Missing layout");return new TurnoutLayoutsPayload(dimension,revision,page,pages,tag);});
    @Override public Type<TurnoutLayoutsPayload> type(){return TYPE;}
    public static void handle(TurnoutLayoutsPayload p,IPayloadContext context){context.enqueueWork(()->TurnoutLayoutInbox.receive(p.dimension,p.revision,p.page,p.pages,p.component));}
}
