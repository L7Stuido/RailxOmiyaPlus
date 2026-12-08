package com.omiyaplus.railx.station;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.WeakHashMap;

public record StationKeys(boolean fine,boolean subBlock) implements CustomPacketPayload {
    private static final Type<StationKeys> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_keys"));
    private static final WeakHashMap<Player,StationKeys> keys=new WeakHashMap<>();
    public static Runnable send=()->{};
    public Type<StationKeys> type(){return TYPE;}
    public static StationKeys consume(Player player){
        var mode=keys.remove(player);return mode==null?new StationKeys(false,false):mode;
    }
    static void register(RegisterPayloadHandlersEvent e){
        e.registrar("railxomiyaplus").versioned("station-2").playToServer(TYPE,StreamCodec.of((b,p)->{b.writeBoolean(p.fine());b.writeBoolean(p.subBlock());},b->new StationKeys(b.readBoolean(),b.readBoolean())),
            (p,c)->c.enqueueWork(()->keys.put(c.player(),p)));
    }
}
