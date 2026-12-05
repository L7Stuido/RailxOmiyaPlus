package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.compat.SimurailContact;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import net.createmod.catnip.data.Pair;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="com.crystaelix.simurail.api.track.TrackSegment", remap=false)
public abstract class SimurailTrackSegmentMixin {
    @Inject(method="graphConnection", at=@At("RETURN"), cancellable=true)
    private void omiya$unloadedCurveNodes(CallbackInfoReturnable<Pair<TrackGraph, TrackEdge>> cir) {
        if (cir.getReturnValue() != null || !((Object)this instanceof SimurailContact.CurveNodes curve)) return;
        // Upstream already searches the network collection here. This fallback is only
        // for reacquisition (e.g. saved segments with unloaded owners), never frame/mesh work.
        if (Create.RAILWAYS.trackNetworks == null) return;
        for (var graph : Create.RAILWAYS.trackNetworks.values()) {
            var edge = curve.omiya$repairEdge(graph);
            if (edge != null) { cir.setReturnValue(Pair.of(graph, edge)); return; }
        }
    }

}
