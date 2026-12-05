package com.omiyaplus.railx.platform.door;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class DoorPackets {
    public static java.util.function.Consumer<EditResult> editResultReceiver=p->{};
    static ResourceLocation id(String path){return ResourceLocation.fromNamespaceAndPath("railxomiyaplus",path);}
    public record State(String dimension,long tick,int action,CompoundTag tag) implements CustomPacketPayload{
        public static final Type<State> TYPE=new Type<>(id("door_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf,State> CODEC=StreamCodec.of(
            (b,p)->{b.writeUtf(p.dimension,256);b.writeLong(p.tick);b.writeByte(p.action);b.writeNbt(p.tag);},
            b->new State(b.readUtf(256),b.readLong(),b.readUnsignedByte(),compound(b,2*1024*1024)));
        @Override public Type<State> type(){return TYPE;}
    }
    public record Edit(BlockPos node,int action,long revision,CompoundTag config) implements CustomPacketPayload{
        public static final Type<Edit> TYPE=new Type<>(id("door_edit"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Edit> CODEC=StreamCodec.of(
            (b,p)->{b.writeBlockPos(p.node);b.writeByte(p.action);b.writeLong(p.revision);b.writeNbt(p.config);},
            b->new Edit(b.readBlockPos(),b.readUnsignedByte(),b.readLong(),compound(b,8192)));
        @Override public Type<Edit> type(){return TYPE;}
    }
    public record EditResult(BlockPos node,long request,boolean accepted,String message) implements CustomPacketPayload {
        public static final Type<EditResult> TYPE=new Type<>(id("door_edit_result"));
        public static final StreamCodec<RegistryFriendlyByteBuf,EditResult> CODEC=StreamCodec.of(
            (b,p)->{b.writeBlockPos(p.node);b.writeLong(p.request);b.writeBoolean(p.accepted);b.writeUtf(p.message,2048);},
            b->new EditResult(b.readBlockPos(),b.readLong(),b.readBoolean(),b.readUtf(2048)));
        @Override public Type<EditResult> type(){return TYPE;}
    }
    /** 0 missing request, 1 content fragment. Same hash protocol in either direction. */
    public record Asset(BlockPos node,int action,String hash,boolean sound,int offset,int total,byte[] data) implements CustomPacketPayload{
        public static final Type<Asset> TYPE=new Type<>(id("door_asset"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Asset> CODEC=StreamCodec.of(
            (b,p)->{b.writeBlockPos(p.node);b.writeByte(p.action);b.writeUtf(p.hash,64);b.writeBoolean(p.sound);
                b.writeVarInt(p.offset);b.writeVarInt(p.total);b.writeByteArray(p.data);},
            b->{var pos=b.readBlockPos();int a=b.readUnsignedByte();String hash=b.readUtf(64);boolean sound=b.readBoolean();
                int o=b.readVarInt(),n=b.readVarInt();byte[] bytes=b.readByteArray(DoorAssets.CHUNK);
                if(!hash.matches("[a-f0-9]{64}")||n<0||n>DoorAssets.MAX_BYTES||o<0||o>n||bytes.length>n-o||a>2)
                    throw new IllegalArgumentException("Invalid door asset fragment");return new Asset(pos,a,hash,sound,o,n,bytes);});
        @Override public Type<Asset> type(){return TYPE;}
    }
    static CompoundTag compound(RegistryFriendlyByteBuf b,int max){
        var t=b.readNbt(NbtAccounter.create(max));if(!(t instanceof CompoundTag c))throw new IllegalArgumentException("Missing door data");return c;
    }
    public static void register(RegisterPayloadHandlersEvent event){
        var r=event.registrar("railxomiyaplus").versioned("doors-6");
        r.playToServer(Edit.TYPE,Edit.CODEC,(p,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player)DoorServer.edit(player,p);}));
        r.playToClient(State.TYPE,State.CODEC,(p,c)->c.enqueueWork(()->DoorClientState.accept(p)));
        r.playToClient(EditResult.TYPE,EditResult.CODEC,(p,c)->c.enqueueWork(()->editResultReceiver.accept(p)));
        r.playBidirectional(Asset.TYPE,Asset.CODEC,(p,c)->c.enqueueWork(()->{
            if(c.player() instanceof ServerPlayer player)DoorTransfer.server(player,p);
            else DoorTransfer.clientReceiver.accept(p);
        }));
    }
}


