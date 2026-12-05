package com.omiyaplus.railx.switches;

import com.mojang.logging.LogUtils;
import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.network.TurnoutStatePayload;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

@EventBusSubscriber(modid = RailxOmiyaPlus.MOD_ID)
public final class TurnoutServer {
    private record Controller(String node, String selected, List<String> blocked, long seen) {}
    private record Sent(String dimension, Map<String, TurnoutState> states) {}
    private static final Map<String, Controller> controllers = new HashMap<>();
    private static final Map<String, String> lastRoutes = new LinkedHashMap<>();
    private static final Map<UUID, Sent> sent = new HashMap<>();
    private record SentStyle(String dimension,Map<String,TurnoutStyle> styles){}
    private static final Map<UUID,SentStyle> sentStyles=new HashMap<>();
    private static final Set<TravellingPoint> realPoints = Collections.newSetFromMap(new IdentityHashMap<>());
    private static volatile MinecraftServer server;
    private record Crossing(String node, String route) {}
    private static final ConcurrentLinkedQueue<Crossing> physicalCrossings = new ConcurrentLinkedQueue<>();
    private static Method webSwitches;
    private static boolean webChecked, webFailed;
    private static long revision;
    private TurnoutServer() {}
    public static void observeSnr(Level level, BlockPos pos, TrackNodeLocation node, List<TrackNodeLocation> exits, int selected, boolean automatic) {
        if (level.isClientSide) return;
        String key = level.dimension().location() + ":" + pos.asLong();
        if (node == null || selected < 0 || selected >= exits.size()) { controllers.remove(key); return; }
        String id = TurnoutIds.node(node);
        List<String> blocked = new ArrayList<>();
        for (int i = 0; i < exits.size(); i++) if (!automatic && i != selected) blocked.add(TurnoutIds.edge(id, TurnoutIds.node(exits.get(i))));
        controllers.put(key, new Controller(id, TurnoutIds.edge(id, TurnoutIds.node(exits.get(selected))), List.copyOf(blocked), level.getServer().getTickCount()));
    }
    /** Called only for physical bogey points, never pathfinding probes or temporary look-ahead points. */
    public static void crossed(TravellingPoint point, TrackGraph graph, TrackEdge previous, TrackEdge next) {
        if (server == null || !server.isSameThread() || !realPoints.contains(point) || previous == null || next == null || previous == next) return;
        physicalCrossed(graph, previous, next);
    }
    /** SimuRail calls this after committing its physical track point, never for its probe. */
    public static void physicalCrossed(TrackGraph graph, TrackEdge previous, TrackEdge next) {
        if (server == null || graph == null || previous == null || next == null || previous == next) return;
        TrackNode shared = previous.node1 == next.node1 || previous.node1 == next.node2 ? previous.node1
            : previous.node2 == next.node1 || previous.node2 == next.node2 ? previous.node2 : null;
        if (shared == null || graph.getConnectionsFrom(shared).size() < 3) return;
        if (TurnoutIds.edge(previous).equals(TurnoutIds.edge(next))) return; // Reversing point orientation is not a switch throw.
        physicalCrossings.add(new Crossing(TurnoutIds.node(shared.getLocation()), TurnoutIds.route(TurnoutIds.edge(previous), TurnoutIds.edge(next))));
    }
    @SubscribeEvent public static void beforeTick(ServerTickEvent.Pre event) {
        server = event.getServer(); realPoints.clear();
        for (var train : Create.RAILWAYS.trains.values()) for (var carriage : train.carriages)
            for (var bogey : carriage.bogeys) if (bogey != null) { realPoints.add(bogey.leading()); realPoints.add(bogey.trailing()); }
    }
    @SuppressWarnings("unchecked") private static Map<String, String> webRoutes() {
        if (!webChecked) {
            webChecked = true;
            if (ModList.get().isLoaded("omiyasignals")) try {
                webSwitches = Class.forName("jp.omiyalab.omiyasignals.DispatchManager").getMethod("switches");
            } catch (ReflectiveOperationException e) { LogUtils.getLogger().warn("OmiyaPlus: OmiyaSignals route adapter unavailable", e); }
        }
        if (webSwitches == null || webFailed) return Map.of();
        try { return (Map<String, String>) webSwitches.invoke(null); }
        catch (ReflectiveOperationException e) { webFailed = true; LogUtils.getLogger().warn("OmiyaPlus: OmiyaSignals route snapshot failed", e); return Map.of(); }
    }
    @SubscribeEvent public static void afterTick(ServerTickEvent.Post event) {
        Crossing crossing;
        while ((crossing = physicalCrossings.poll()) != null) lastRoutes.put(crossing.node, crossing.route);
        while (lastRoutes.size() > 4096) lastRoutes.remove(lastRoutes.keySet().iterator().next());
        if ((event.getServer().getTickCount() & 1) != 0) return;
        controllers.values().removeIf(c -> c.seen < event.getServer().getTickCount() - 3);
        // Snapshot the effective map: station-route lock/release also mutates it directly.
        Map<String, String> routes = webRoutes();
        Map<String, List<Controller>> byNode = new HashMap<>();
        controllers.values().forEach(c -> byNode.computeIfAbsent(c.node, ignored -> new ArrayList<>()).add(c));
        Set<String> ids = new HashSet<>(routes.keySet()); ids.addAll(byNode.keySet()); ids.addAll(lastRoutes.keySet());
        Set<UUID> online = new HashSet<>();
        for (var player : event.getServer().getPlayerList().getPlayers()) {
            online.add(player.getUUID());
            if(event.getServer().getTickCount()%10==0||!sentStyles.containsKey(player.getUUID()))syncStyles(player);
            if (!player.connection.hasChannel(TurnoutStatePayload.TYPE)) continue;
            String dimension = player.level().dimension().location().toString();
            Map<String, TurnoutState> nearby = new TreeMap<>();
            for (String id : ids) {
                if (!TurnoutIds.near(id, dimension, player.position(), 256)) continue;
                List<Controller> cs = byNode.getOrDefault(id, List.of());
                nearby.put(id, new TurnoutState(routes.getOrDefault(id, ""), cs.stream().map(Controller::selected).distinct().sorted().toList(),
                    cs.stream().flatMap(c -> c.blocked.stream()).distinct().sorted().toList(), lastRoutes.getOrDefault(id, "")));
            }
            Sent next = new Sent(dimension, Map.copyOf(nearby));
            if (next.equals(sent.get(player.getUUID()))) continue;
            sent.put(player.getUUID(), next);
            List<Map.Entry<String, TurnoutState>> entries = new ArrayList<>(nearby.entrySet());
            int pages = Math.max(1, (entries.size() + 63) / 64);
            long epoch = ++revision;
            for (int page = 0; page < pages; page++) {
                Map<String, TurnoutState> values = new LinkedHashMap<>();
                entries.subList(page * 64, Math.min(entries.size(), (page + 1) * 64)).forEach(e -> values.put(e.getKey(), e.getValue()));
                PacketDistributor.sendToPlayer(player, new TurnoutStatePayload(dimension, epoch, page, pages, Map.copyOf(values)));
            }
        }
        sent.keySet().retainAll(online);
        sentStyles.keySet().retainAll(online);
    }
    private static void syncStyles(net.minecraft.server.level.ServerPlayer player){
        com.omiyaplus.railx.network.GuardPlanPackets.sync(player);
        if(!player.connection.hasChannel(com.omiyaplus.railx.network.TurnoutStylesPayload.TYPE))return;
        String dimension=player.level().dimension().location().toString();Map<String,TurnoutStyle> nearby=new TreeMap<>();
        TurnoutStyles.get(player.serverLevel()).values().forEach((id,style)->{if(TurnoutIds.near(id,dimension,player.position(),320))nearby.put(id,style);});
        var next=new SentStyle(dimension,Map.copyOf(nearby));if(next.equals(sentStyles.get(player.getUUID())))return;sentStyles.put(player.getUUID(),next);
        var values=new ArrayList<>(nearby.entrySet());int count=Math.max(1,(values.size()+63)/64);long epoch=++revision;
        for(int page=0;page<count;page++){Map<String,TurnoutStyle> part=new LinkedHashMap<>();values.subList(page*64,Math.min(values.size(),(page+1)*64)).forEach(e->part.put(e.getKey(),e.getValue()));
            PacketDistributor.sendToPlayer(player,new com.omiyaplus.railx.network.TurnoutStylesPayload(dimension,epoch,page,count,Map.copyOf(part)));}
    }
    @SubscribeEvent public static void ordinaryWrench(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event){
        if(event.getLevel().isClientSide||event.getEntity().isShiftKeyDown()||event.getEntity().isSpectator()
            ||event.getLevel().getBlockEntity(event.getPos()) instanceof com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity
            ||!(event.getItemStack().getItem() instanceof com.simibubi.create.content.equipment.wrench.WrenchItem))return;
        if(TurnoutEndpoints.find(event.getLevel(),event.getPos())!=null){event.setCanceled(true);event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);}
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        com.omiyaplus.railx.network.GuardPlanPackets.clearServer(); server = null; controllers.clear(); lastRoutes.clear(); physicalCrossings.clear(); sent.clear(); sentStyles.clear(); realPoints.clear(); revision = 0;
        webChecked = webFailed = false; webSwitches = null;
    }
    @SubscribeEvent public static void joined(PlayerEvent.PlayerLoggedInEvent event) { com.omiyaplus.railx.network.GuardPlanPackets.forget(event.getEntity().getUUID()); sent.remove(event.getEntity().getUUID());sentStyles.remove(event.getEntity().getUUID()); }
    @SubscribeEvent public static void left(PlayerEvent.PlayerLoggedOutEvent event) { com.omiyaplus.railx.network.GuardPlanPackets.forget(event.getEntity().getUUID()); sent.remove(event.getEntity().getUUID());sentStyles.remove(event.getEntity().getUUID()); }
}
