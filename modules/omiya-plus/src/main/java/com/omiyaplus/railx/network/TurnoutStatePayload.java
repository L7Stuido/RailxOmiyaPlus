package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.switches.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

/** Separate protocol; never changes Create/RailX TrackNodeLocation serialization. */
public record TurnoutStatePayload(String dimension, long revision, int page, int pages, Map<String, TurnoutState> states) implements CustomPacketPayload {
    public static final Type<TurnoutStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID, "turnout_states_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TurnoutStatePayload> STREAM_CODEC = StreamCodec.of(TurnoutStatePayload::write, TurnoutStatePayload::read);
    @Override public Type<TurnoutStatePayload> type() { return TYPE; }
    private static void write(RegistryFriendlyByteBuf b, TurnoutStatePayload p) {
        b.writeUtf(p.dimension, 256); b.writeVarLong(p.revision); b.writeVarInt(p.page); b.writeVarInt(p.pages);
        b.writeVarInt(p.states.size());
        p.states.forEach((id, s) -> { b.writeUtf(id, 512); b.writeUtf(s.route(), 2048); strings(b, s.selected()); strings(b, s.blocked()); b.writeUtf(s.lastRoute(), 2048); });
    }
    private static void strings(RegistryFriendlyByteBuf b, List<String> values) { b.writeVarInt(values.size()); values.forEach(s -> b.writeUtf(s, 1024)); }
    private static List<String> strings(RegistryFriendlyByteBuf b) {
        int size = bounded(b.readVarInt(), 32); List<String> result = new ArrayList<>();
        for (int i = 0; i < size; i++) result.add(b.readUtf(1024));
        return List.copyOf(result);
    }
    private static int bounded(int value, int max) { if (value < 0 || value > max) throw new IllegalArgumentException("Invalid turnout packet size"); return value; }
    private static TurnoutStatePayload read(RegistryFriendlyByteBuf b) {
        String dimension = b.readUtf(256); long revision = b.readVarLong(); int page = bounded(b.readVarInt(), 255), pages = bounded(b.readVarInt(), 256);
        int size = bounded(b.readVarInt(), 64); Map<String, TurnoutState> states = new HashMap<>();
        for (int i = 0; i < size; i++) states.put(b.readUtf(512), new TurnoutState(b.readUtf(2048), strings(b), strings(b), b.readUtf(2048)));
        return new TurnoutStatePayload(dimension, revision, page, pages, Map.copyOf(states));
    }
    public static void handle(TurnoutStatePayload p, IPayloadContext context) {
        context.enqueueWork(() -> TurnoutStateInbox.receive(p.dimension, p.revision, p.page, p.pages, p.states));
    }
}
