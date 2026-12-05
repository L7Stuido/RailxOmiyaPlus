package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.compat.SimurailContact;
import com.simibubi.create.content.trains.graph.*;
import com.simibubi.create.content.trains.track.BezierConnection;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Pseudo
@Mixin(targets="com.crystaelix.simurail.content.track.CurvedTrackSegment", remap=false)
public abstract class SimurailCurveNodesMixin implements SimurailContact.CurveNodes {
    @Shadow @Final private BezierConnection curve;
    @Shadow @Final private boolean reversed;
    @Shadow @Final @Mutable private TrackNodeLocation curveStart;
    @Shadow @Final @Mutable private TrackNodeLocation curveEnd;
    @Unique private boolean omiya$startResolved;
    @Unique private boolean omiya$endResolved;
    @Unique private TrackNodeLocation[] omiya$candidateKeys;
    @Unique private net.minecraft.world.phys.Vec3 omiya$keyPosition;
    @Unique private int omiya$keySmoothing;

    @Inject(method="<init>(Lnet/minecraft/resources/ResourceKey;Lcom/crystaelix/simurail/content/track/CurvedTrackSegment$Form;)V", at=@At("RETURN"))
    private void omiya$initNodes(CallbackInfo ci) { omiya$loadedNodes(); }

    @Inject(method={"edgeStart", "edgeEnd", "graphEdge"}, at=@At("HEAD"))
    private void omiya$retryLoadedNodes(CallbackInfoReturnable<?> ci) { omiya$loadedNodes(); }

    @Unique private void omiya$loadedNodes() {
        if (!omiya$startResolved) {
            var node = SimurailContact.loadedEnd(curveStart.dimension, curve, !reversed);
            if (node != null) { curveStart = node; omiya$startResolved = true; }
        }
        if (!omiya$endResolved) {
            var node = SimurailContact.loadedEnd(curveEnd.dimension, curve, reversed);
            if (node != null) { curveEnd = node; omiya$endResolved = true; }
        }
    }

    @Inject(method="graphEdge", at=@At("RETURN"), cancellable=true)
    private void omiya$resolveStoredNodes(TrackGraph graph, CallbackInfoReturnable<TrackEdge> cir) {
        if (cir.getReturnValue() == null) {
            var edge = omiya$repairEdge(graph);
            if (edge != null) cir.setReturnValue(edge);
        }
    }

    @Override public TrackEdge omiya$repairEdge(TrackGraph graph) {
        var position = curve.starts.get(!reversed);
        int smoothing = curve.yOffsetAt(position);
        if (omiya$candidateKeys == null || !position.equals(omiya$keyPosition) || smoothing != omiya$keySmoothing) {
            omiya$candidateKeys = SimurailContact.candidateKeys(curveStart.dimension, curve, reversed);
            omiya$keyPosition = position;
            omiya$keySmoothing = smoothing;
        }
        var edge = SimurailContact.findCurveEdge(graph, curve, reversed, omiya$candidateKeys);
        if (edge != null) {
            curveStart = edge.node1.getLocation();
            curveEnd = edge.node2.getLocation();
            omiya$startResolved = omiya$endResolved = true;
        }
        return edge;
    }
}
