package com.omiyaplus.railx.station;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.WeakHashMap;

public record StationKeys(boolean fine) implements CustomPacketPayload {
    private static final Type<StationKeys> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_keys"));
    private static final WeakHashMap<Player,Boolean> keys=new WeakHashMap<>();
    public static Runnable send=()->{};
    public Type<StationKeys> type(){return TYPE;}
    public static boolean precise(Player player){return Boolean.TRUE.equals(keys.remove(player));}
    static void register(RegisterPayloadHandlersEvent e){
        e.registrar("railxomiyaplus").playToServer(TYPE,StreamCodec.of((b,p)->b.writeBoolean(p.fine()),b->new StationKeys(b.readBoolean())),
            (p,c)->c.enqueueWork(()->keys.put(c.player(),p.fine())));
    }
}
