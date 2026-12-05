package com.omiyaplus.railx.switches;

import com.omiyaplus.railx.network.TurnoutStatePayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutPayloadTest {
    @Test void appearanceSnapshotAndWrenchRequestRoundTrip(){
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try{
            var request=new com.omiyaplus.railx.network.TurnoutStylePayload(new net.minecraft.core.BlockPos(-123,64,456),2);
            com.omiyaplus.railx.network.TurnoutStylePayload.STREAM_CODEC.encode(buffer,request);
            assertEquals(request,com.omiyaplus.railx.network.TurnoutStylePayload.STREAM_CODEC.decode(buffer));
            var snapshot=new com.omiyaplus.railx.network.TurnoutStylesPayload("minecraft:overworld",123,0,1,Map.of("a",TurnoutStyle.NORMAL,"b",TurnoutStyle.MOVABLE));
            com.omiyaplus.railx.network.TurnoutStylesPayload.STREAM_CODEC.encode(buffer,snapshot);
            assertEquals(snapshot,com.omiyaplus.railx.network.TurnoutStylesPayload.STREAM_CODEC.decode(buffer));assertEquals(0,buffer.readableBytes());
        }finally{buffer.release();}
    }
    @Test void invalidAppearancePacketsAreRejected(){
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try{
            buffer.writeUtf("minecraft:overworld");buffer.writeVarLong(1);buffer.writeVarInt(0);buffer.writeVarInt(1);buffer.writeVarInt(1);buffer.writeUtf("a");buffer.writeByte(3);
            assertThrows(IllegalArgumentException.class,()->com.omiyaplus.railx.network.TurnoutStylesPayload.STREAM_CODEC.decode(buffer));
        }finally{buffer.release();}
    }
    @Test void routeRestrictionsSurviveTheActualNetworkCodec() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            String node = "minecraft:overworld@-42,128,84,16";
            var state = new TurnoutState("approach|right", List.of("right"), List.of("left"), "approach|left");
            var payload = new TurnoutStatePayload("minecraft:overworld", 417, 0, 1, Map.of(node, state));
            TurnoutStatePayload.STREAM_CODEC.encode(buffer, payload);
            var decoded = TurnoutStatePayload.STREAM_CODEC.decode(buffer);
            assertEquals(payload, decoded);
            assertEquals(1, decoded.states().get(node).select("left", "right"));
            assertEquals(0, buffer.readableBytes());
        } finally { buffer.release(); }
    }
    @Test void decoderRejectsAnUnboundedPageBeforeAllocatingEntries() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            buffer.writeUtf("minecraft:overworld"); buffer.writeVarLong(1); buffer.writeVarInt(0); buffer.writeVarInt(1); buffer.writeVarInt(Integer.MAX_VALUE);
            assertThrows(IllegalArgumentException.class, () -> TurnoutStatePayload.STREAM_CODEC.decode(buffer));
        } finally { buffer.release(); }
    }
}
