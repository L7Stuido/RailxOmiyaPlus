package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.compat.SimurailContact;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import net.createmod.catnip.data.Pair;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="com.crystaelix.simurail.content.track.TrackSegment", remap=false)
public abstract class SimurailTrackSegmentMixin {
    @Shadow public abstract Vector3dc start();
    @Shadow public abstract Vector3dc end();
    @Shadow public abstract TrackNodeLocation edgeStart();
    @Shadow public abstract TrackNodeLocation edgeEnd();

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

    @Inject(method="write", at=@At("RETURN"))
    private void omiya$saveStraightOffsets(CallbackInfoReturnable<CompoundTag> cir) {
        var tag = cir.getReturnValue();
        if (!tag.getString("type").equals("straight")) return;
        // 1023 already reads these keys but omitted them when writing.
        tag.putDouble("start_offset", start().y() - edgeStart().getLocation().y);
        tag.putDouble("end_offset", end().y() - edgeEnd().getLocation().y);
    }
}
