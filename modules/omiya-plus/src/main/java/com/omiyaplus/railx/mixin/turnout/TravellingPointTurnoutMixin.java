package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.TurnoutServer;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TravellingPoint.class, remap = false)
public abstract class TravellingPointTurnoutMixin {
    @Shadow public TrackEdge edge;
    @Unique private TrackEdge omiya$lastTraversed;
    @Inject(method = "travel(Lcom/simibubi/create/content/trains/graph/TrackGraph;DLcom/simibubi/create/content/trains/entity/TravellingPoint$ITrackSelector;Lcom/simibubi/create/content/trains/entity/TravellingPoint$IEdgePointListener;Lcom/simibubi/create/content/trains/entity/TravellingPoint$ITurnListener;Lcom/simibubi/create/content/trains/entity/TravellingPoint$IPortalListener;)D", at = @At("HEAD"))
    private void omiya$begin(CallbackInfoReturnable<Double> cir) { omiya$lastTraversed = edge; }
    @Inject(method = "edgeTraversedFrom", at = @At("HEAD"))
    private void omiya$committed(TrackGraph graph, boolean forward, TravellingPoint.IEdgePointListener points,
        TravellingPoint.ITurnListener turns, double previous, double total, CallbackInfoReturnable<Double> cir) {
        TurnoutServer.crossed((TravellingPoint) (Object) this, graph, omiya$lastTraversed, edge);
        omiya$lastTraversed = edge;
    }
}
