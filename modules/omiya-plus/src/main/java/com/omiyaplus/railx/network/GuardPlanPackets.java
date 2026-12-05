package com.omiyaplus.railx.network;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.switches.*;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class GuardPlanPackets {
    private static final Map<UUID,Map<String,GuardPlan>> sent = new HashMap<>();
    private static final Map<String,GuardPlan> received = new HashMap<>();
    public static long clientRevision;
    public static GuardPlan client(String node) { return received.getOrDefault(node, GuardPlan.DEFAULT); }
    public static void clearClient() { received.clear(); clientRevision++; }
    public static void forget(UUID id) { sent.remove(id); }
    public static void clearServer() { sent.clear(); }

    public record Update(String node, GuardPlan plan) implements CustomPacketPayload {
        public static final Type<Update> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID, "guard_plan"));
        public Type<Update> type() { return TYPE; }
    }
    // A compare-and-set per field prevents a stale editor overwriting another player's changes.
    public record Change(BlockPos pos, String node, boolean width, long guard, GuardPlan.Edit before, GuardPlan.Edit after) implements CustomPacketPayload {
        public static final Type<Change> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID, "edit_guard"));
        public Type<Change> type() { return TYPE; }
    }
    public record Machines(BlockPos pos,String node,List<GuardPlan.Machine> before,List<GuardPlan.Machine> after) implements CustomPacketPayload {
        public static final Type<Machines> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID,"edit_machines"));
        public Type<Machines> type(){return TYPE;}
    }
    private static void edit(RegistryFriendlyByteBuf b, GuardPlan.Edit e) {
        b.writeByte(e.start()); b.writeByte(e.end()); b.writeByte(e.flags());
    }
    private static GuardPlan.Edit edit(RegistryFriendlyByteBuf b) {
        return GuardPlan.Edit.unpack(b.readByte(), b.readByte(), b.readUnsignedByte());
    }
    public static void register(RegisterPayloadHandlersEvent event) {
        var reg = event.registrar(RailxOmiyaPlus.MOD_ID).versioned("guards-2").optional();
        reg.playToClient(Update.TYPE, StreamCodec.of((b,p) -> { b.writeUtf(p.node,512); p.plan.write(b); },
            b -> new Update(b.readUtf(512),GuardPlan.read(b))), (p,ctx) -> ctx.enqueueWork(() -> {
                if (p.plan.equals(GuardPlan.DEFAULT)) received.remove(p.node); else received.put(p.node,p.plan);
                clientRevision++;
            }));
        reg.playToServer(Machines.TYPE,StreamCodec.of((b,p)->{
            b.writeBlockPos(p.pos);b.writeUtf(p.node,512);GuardPlan.writeMachines(b,p.before);GuardPlan.writeMachines(b,p.after);
        },b->new Machines(b.readBlockPos(),b.readUtf(512),GuardPlan.readMachines(b),GuardPlan.readMachines(b))),
            (p,ctx)->ctx.enqueueWork(()->{
                if(!(ctx.player() instanceof ServerPlayer player) || !editableGroup(player,p.pos).contains(p.node))return;
                var store=TurnoutStyles.get(player.serverLevel());var plan=store.plan(p.node);
                if(plan.machines().equals(p.before))store.plan(p.node,plan.withMachines(p.after));
                sync(player);
            }));
        reg.playToServer(Change.TYPE, StreamCodec.of((b,p) -> {
            b.writeBlockPos(p.pos); b.writeUtf(p.node,512); b.writeBoolean(p.width); b.writeLong(p.guard); edit(b,p.before); edit(b,p.after);
        }, b -> new Change(b.readBlockPos(), b.readUtf(512), b.readBoolean(), b.readLong(), edit(b), edit(b))),
            (p,ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer player) apply(player,p); }));
    }
    private static Set<String> editableGroup(ServerPlayer player, BlockPos pos) {
        if (player.isSpectator() || !player.mayBuild() || !player.canInteractWithBlock(pos,2)
            || !player.serverLevel().mayInteract(player,pos) || !(player.getMainHandItem().getItem() instanceof WrenchItem
            || player.getOffhandItem().getItem() instanceof WrenchItem)) return Set.of();
        var end = TurnoutEndpoints.find(player.level(),pos);
        return end==null?Set.of():TurnoutEndpoints.group(end);
    }
    private static void apply(ServerPlayer player, Change p) {
        var group=editableGroup(player,p.pos);
        if (!group.contains(p.node)) return;
        var store = TurnoutStyles.get(player.serverLevel());
        var current = store.plan(p.node);
        if (p.width) {
            if (current.modelWidth() == p.before.visible())
                for (String node : group) store.plan(node,store.plan(node).withWidth(p.after.visible()));
        } else if (current.guard(p.guard).equals(p.before) &&
            (current.guards().containsKey(p.guard) || current.guards().size() < GuardPlan.MAX_GUARDS)) {
            store.plan(p.node,current.with(p.guard,p.after));
        }
        sync(player);
        PacketDistributor.sendToPlayer(player,new Update(p.node,store.plan(p.node)));
    }
    public static void sync(ServerPlayer player) {
        if (!player.connection.hasChannel(Update.TYPE)) return;
        var current = new HashMap<String, GuardPlan>();
        var dimension = player.level().dimension().location().toString();
        TurnoutStyles.get(player.serverLevel()).plans().forEach((node,plan) -> {
            if (TurnoutIds.near(node,dimension,player.position(),480)) current.put(node,plan);
        });
        var previous = sent.put(player.getUUID(),current);
        if (previous == null) previous = Map.of();
        for (var entry : current.entrySet()) if (!entry.getValue().equals(previous.get(entry.getKey())))
            PacketDistributor.sendToPlayer(player,new Update(entry.getKey(),entry.getValue()));
        for (String node : previous.keySet()) if (!current.containsKey(node))
            PacketDistributor.sendToPlayer(player,new Update(node,GuardPlan.DEFAULT));
    }
}
