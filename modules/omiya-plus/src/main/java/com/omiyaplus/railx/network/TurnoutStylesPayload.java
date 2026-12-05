package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.switches.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

public record TurnoutStylesPayload(String dimension,long revision,int page,int pages,Map<String,TurnoutStyle> styles) implements CustomPacketPayload {
    public static final Type<TurnoutStylesPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"turnout_styles"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TurnoutStylesPayload> STREAM_CODEC=StreamCodec.of(TurnoutStylesPayload::write,TurnoutStylesPayload::read);
    @Override public Type<TurnoutStylesPayload> type(){return TYPE;}
    private static void write(RegistryFriendlyByteBuf b,TurnoutStylesPayload p){b.writeUtf(p.dimension,256);b.writeVarLong(p.revision);b.writeVarInt(p.page);b.writeVarInt(p.pages);
        b.writeVarInt(p.styles.size());p.styles.forEach((id,style)->{b.writeUtf(id,512);b.writeByte(style.ordinal());});}
    private static TurnoutStylesPayload read(RegistryFriendlyByteBuf b){String dimension=b.readUtf(256);long revision=b.readVarLong();int page=b.readVarInt(),pages=b.readVarInt(),size=b.readVarInt();
        if(pages<1||pages>256||page<0||page>=pages||size<0||size>64)throw new IllegalArgumentException("Invalid turnout style snapshot");
        Map<String,TurnoutStyle> values=new HashMap<>();for(int i=0;i<size;i++){String id=b.readUtf(512);int style=b.readUnsignedByte();if(style>2)throw new IllegalArgumentException("Invalid turnout style");values.put(id,TurnoutStyle.of(style));}
        return new TurnoutStylesPayload(dimension,revision,page,pages,Map.copyOf(values));}
    public static void handle(TurnoutStylesPayload p,IPayloadContext context){context.enqueueWork(()->TurnoutStyleInbox.receive(p.dimension,p.revision,p.page,p.pages,p.styles));}
}
