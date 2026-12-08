package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import com.omiyaplus.railx.platform.door.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

public record StationEdit(BlockPos node,BlockPos connection,UUID curve,String expected,String model,boolean reverse,boolean oldReverse) implements CustomPacketPayload {
    static final Type<StationEdit> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("railxomiyaplus","station_edit"));
    static final StreamCodec<RegistryFriendlyByteBuf,StationEdit> CODEC=StreamCodec.of((b,p)->{
        b.writeBlockPos(p.node);b.writeBlockPos(p.connection);b.writeOptional(java.util.Optional.ofNullable(p.curve),(buf,id)->buf.writeUUID(id));b.writeUtf(p.expected,64);
        b.writeUtf(p.model,64);b.writeBoolean(p.reverse);b.writeBoolean(p.oldReverse);
    },b->new StationEdit(b.readBlockPos(),b.readBlockPos(),b.readOptional(buf->buf.readUUID()).orElse(null),b.readUtf(64),b.readUtf(64),b.readBoolean(),b.readBoolean()));
    public Type<StationEdit> type(){return TYPE;}
    public static void register(RegisterPayloadHandlersEvent event){
        StationKeys.register(event);
        StationAdjust.register(event);
        event.registrar("railxomiyaplus").versioned("station-2").playToServer(TYPE,CODEC,(p,c)->c.enqueueWork(()->{if(c.player() instanceof ServerPlayer player)p.apply(player);}));
    }
    public void apply(ServerPlayer p){
        if(!StationModels.mayEdit(p,node))return;
        var level=p.serverLevel();var data=PlatformData.get(level);
        // After a restart, already referenced assets may only be present in the world store.
        if(!model.isEmpty() && model.equals(expected) && model.matches("[a-f0-9]{64}") && StationModels.referenced(level,model)){
            try{DoorAssets.load(DoorServer.assets(level),model,false);}catch(java.io.IOException|IllegalArgumentException ex){return;}
        }
        if(!model.isEmpty()&&(!model.matches("[a-f0-9]{64}")||!DoorAssets.validated(DoorServer.assets(level),model,false)||!StationModels.isFacility(model)))return;
        if(curve==null){
            var s=data.stations.get(connection);if(s==null||!s.touches(node)||!s.model().equals(expected)||s.reverse()!=oldReverse)return;
            data.stations.put(s.appearance(model,reverse));
        }else{
            var g=data.index.geometry(curve);if(g==null||!g.curve.touches(node)||!data.deckModels.getOrDefault(curve,"").equals(expected))return;
            if(model.isEmpty()){data.deckModels.remove(curve);data.deckWidths.remove(curve);}
            else{
                double width=DoorAssets.model(model).closedBounds.getXsize();
                if(width<.25||width>8){p.displayClientMessage(Component.literal("站台面模块宽度须为 0.25 至 8 格"),true);return;}
                data.deckModels.put(curve,model);data.deckWidths.put(curve,width);
            }
        }
        data.stationChanged(level);p.displayClientMessage(Component.literal("设施设置已保存"),true);
    }
}
