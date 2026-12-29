package com.omiyaplus.railx.mixin.performance;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.performance.CurveIntersectionSolver;
import com.omiyaplus.railx.performance.RailRebuild;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

@Mixin(value = TrackGraph.class, remap = false)
public abstract class TrackGraphIntersectionMixin {
    @Inject(method = "connectNodes", at = @At("HEAD"))
    private void omiya$countConnection(CallbackInfo ci) {
        var rebuild = RailRebuild.current();
        if (rebuild != null) rebuild.connecting();
    }

    // Only narrow the inner graph.nodes.values() iterator. The outer loop must still
    // visit other networks, including crossings of two disconnected lines.
    @ModifyExpressionValue(method = "connectNodes", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;values()Ljava/util/Collection;", ordinal = 1))
    private Collection<TrackNode> omiya$nearbyOrigins(Collection<TrackNode> nodes,
            @Local(ordinal = 1) TrackGraph graph, @Local(ordinal = 0) TrackEdge edge) {
        var rebuild = RailRebuild.current();
        return rebuild == null ? nodes : rebuild.candidates(graph, nodes, edge);
    }

    @WrapOperation(method = "connectNodes", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/graph/TrackEdge;getIntersection(" +
                    "Lcom/simibubi/create/content/trains/graph/TrackNode;Lcom/simibubi/create/content/trains/graph/TrackNode;" +
                    "Lcom/simibubi/create/content/trains/graph/TrackEdge;Lcom/simibubi/create/content/trains/graph/TrackNode;" +
                    "Lcom/simibubi/create/content/trains/graph/TrackNode;)Ljava/util/Collection;"))
    private Collection<double[]> omiya$intersections(TrackEdge edge, TrackNode from, TrackNode to,
            TrackEdge other, TrackNode otherFrom, TrackNode otherTo, Operation<Collection<double[]>> original) {
        if (edge.isTurn() && other.isTurn() && edge.node1 == from && edge.node2 == to
                && other.node1 == otherFrom && other.node2 == otherTo) {
            var rebuild = RailRebuild.current();
            long started = rebuild == null ? 0 : System.nanoTime();
            var result = CurveIntersectionSolver.intersect(edge, other, rebuild);
            if (rebuild != null) rebuild.recordTime(System.nanoTime() - started);
            if (result != null) return result;
        }
        return original.call(edge, from, to, other, otherFrom, otherTo);
    }

    @Inject(method = "putConnection", at = @At("HEAD"))
    private void omiya$connectionChanged(TrackNode from, TrackNode to, TrackEdge edge, CallbackInfoReturnable<Boolean> cir) {
        var rebuild = RailRebuild.current();
        if (rebuild != null) rebuild.changed((TrackGraph) (Object) this, from);
    }

    @Inject(method = {"transfer", "transferAll", "disconnectNodes", "addNode"}, at = @At("HEAD"))
    private void omiya$invalidateTopology(CallbackInfo ci) {
        var rebuild = RailRebuild.current();
        if (rebuild != null) rebuild.invalidate();
    }

    @Inject(method = "removeNode", at = @At("HEAD"))
    private void omiya$invalidateRemovedNode(CallbackInfoReturnable<Boolean> cir) {
        var rebuild = RailRebuild.current();
        if (rebuild != null) rebuild.invalidate();
    }
}
