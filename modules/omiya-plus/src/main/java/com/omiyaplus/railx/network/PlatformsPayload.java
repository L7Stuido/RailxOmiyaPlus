package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.platform.PlatformClientState;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A bounded snapshot on edits/login only; never reuses RailX's graph packets. */
public record PlatformsPayload(String dimension,CompoundTag data) implements CustomPacketPayload {
    public static final Type<PlatformsPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"platforms"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PlatformsPayload> STREAM_CODEC=StreamCodec.of(
        (b,p)->{b.writeUtf(p.dimension,256);b.writeNbt(p.data);},b->{
            String dim=b.readUtf(256);Tag tag=b.readNbt(NbtAccounter.create(4*1024*1024));
            if(!(tag instanceof CompoundTag compound))throw new IllegalArgumentException("Missing platform snapshot");
            return new PlatformsPayload(dim,compound);
        });
    @Override public Type<PlatformsPayload> type(){return TYPE;}
    public static void handle(PlatformsPayload p,IPayloadContext context){context.enqueueWork(()->PlatformClientState.accept(p.dimension,p.data));}
}
