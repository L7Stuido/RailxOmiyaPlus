package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.omiyaplus.railx.switches.TurnoutServer;
import net.createmod.catnip.data.Couple;
import java.util.List;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle", remap = false)
public abstract class SimurailTurnoutMixin {
    @Shadow protected TrackGraph trackGraph;
    @Shadow protected TravellingPoint trackPoint;
    @Unique private TrackEdge omiya$lastPhysicalEdge;
    // At a double slip, all outgoing candidates share their first node. Simurail 0.1.6
    // accepts a single matching endpoint, making the chosen route depend on graph order.
    @Inject(method = "navigate", at = @At("RETURN"), cancellable = true)
    private void omiya$plannedSlip(TravellingPoint point, List<Couple<TrackNode>> path,
            CallbackInfoReturnable<TravellingPoint.ITrackSelector> result) {
        if (path.isEmpty()) return;
        var original = result.getReturnValue();
        result.setReturnValue((graph, junction) -> {
            for (var planned : path) {
                for (var candidate : junction.getSecond()) {
                    var edge = candidate.getValue();
                    boolean forward = edge.node1 == planned.getFirst() && edge.node2 == planned.getSecond();
                    boolean reverse = edge.node2 == planned.getFirst() && edge.node1 == planned.getSecond();
                    if ((forward || reverse) && edge.isTurn() && SlipRegistry.curve(edge.getTurn()) != null)
                        return candidate;
                }
            }
            return original.apply(graph, junction);
        });
    }

    @Inject(method = "updateGraph", at = @At("RETURN"))
    private void omiya$physicalRoute(boolean updatePosition, CallbackInfo ci) {
        com.omiyaplus.railx.switches.TurnoutLayoutServer.observePhysical(this,trackPoint);
        if (!updatePosition) return;
        TurnoutServer.physicalCrossed(trackGraph, omiya$lastPhysicalEdge, trackPoint.edge);
        omiya$lastPhysicalEdge = trackPoint.edge;
    }
}
