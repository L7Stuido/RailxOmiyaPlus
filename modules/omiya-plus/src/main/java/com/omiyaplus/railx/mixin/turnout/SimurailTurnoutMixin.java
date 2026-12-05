package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.TurnoutServer;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.crystaelix.simurail.content.bogey.PhysicsBogeyAxle", remap = false)
public abstract class SimurailTurnoutMixin {
    @Shadow protected TrackGraph trackGraph;
    @Shadow protected TravellingPoint trackPoint;
    @Unique private TrackEdge omiya$lastPhysicalEdge;
    @Inject(method = "updateGraph", at = @At("RETURN"))
    private void omiya$physicalRoute(boolean updatePosition, CallbackInfo ci) {
        com.omiyaplus.railx.switches.TurnoutLayoutServer.observePhysical(this,trackPoint);
        if (!updatePosition) return;
        TurnoutServer.physicalCrossed(trackGraph, omiya$lastPhysicalEdge, trackPoint.edge);
        omiya$lastPhysicalEdge = trackPoint.edge;
    }
}
