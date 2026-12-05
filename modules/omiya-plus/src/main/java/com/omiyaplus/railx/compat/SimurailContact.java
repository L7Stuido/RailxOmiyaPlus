package com.omiyaplus.railx.compat;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.height.*;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.util.thread.EffectiveSide;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** No Simurail classes are linked here; the mod remains optional. */
public final class SimurailContact {
    private SimurailContact() {}

    public interface CurveNodes {
        TrackEdge omiya$repairEdge(TrackGraph graph);
    }

    public static TrackNodeLocation loadedEnd(ResourceKey<Level> dimension, BezierConnection curve, boolean first) {
        Level level = level(dimension);
        var owner = curve.bePositions.get(first);
        if (level == null || !level.hasChunkAt(owner)
            || !(level.getBlockEntity(owner) instanceof FlexiTrackBlockEntity flexi)) return null;
        var start = curve.starts.get(first);
        return FlexiTrackNodes.curveEnd(dimension, start,
            FlexiTrackNodes.heightPixels(FlexiTrackHeight.get(flexi)), curve.yOffsetAt(start));
    }

    public static TrackNodeLocation[] candidateKeys(ResourceKey<Level> dimension, BezierConnection curve, boolean reversed) {
        var start = curve.starts.get(!reversed);
        var keys = new TrackNodeLocation[33];
        for (int pixels = -16; pixels <= 16; pixels++)
            keys[pixels + 16] = FlexiTrackNodes.curveEnd(dimension, start, pixels, curve.yOffsetAt(start));
        return keys;
    }

    /** Only legal height encodings and their incident edges; never scan graph nodes. */
    public static TrackEdge findCurveEdge(TrackGraph graph, BezierConnection curve, boolean reversed,
                                          TrackNodeLocation[] keys) {
        var start = curve.starts.get(!reversed);
        for (var key : keys) {
            var node = graph.locateNode(key);
            if (node == null) continue;
            var adjacent = graph.getConnectionsFrom(node);
            if (adjacent == null) continue;
            for (var edge : adjacent.values()) {
                if (!edge.isTurn()) continue;
                var turn = edge.getTurn();
                // Check orientation and actual curve ownership, not just physical proximity.
                if (!turn.starts.getFirst().equals(start)) continue;
                var primary = turn.isPrimary() ? turn : turn.secondary();
                if (primary.bePositions.equals(curve.bePositions) && primary.starts.equals(curve.starts)
                    && primary.axes.equals(curve.axes) && primary.getMaterial() == curve.getMaterial()) return edge;
            }
        }
        return null;
    }

    private static Level level(ResourceKey<Level> dimension) {
        if (EffectiveSide.get().isServer()) {
            var server = ServerLifecycleHooks.getCurrentServer();
            return server == null ? null : server.getLevel(dimension);
        }
        return FMLEnvironment.dist == Dist.CLIENT ? ClientLevelAccess.get(dimension) : null;
    }

    private static final class ClientLevelAccess {
        static Level get(ResourceKey<Level> dimension) {
            var level = net.minecraft.client.Minecraft.getInstance().level;
            return level != null && level.dimension().equals(dimension) ? level : null;
        }
    }
}
