package com.omiyaplus.railx.mixin;

import com.omiyaplus.railx.api.RailPickIndex;
import com.simibubi.create.content.trains.graph.TrackGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TrackGraph.class, remap = false)
public abstract class ConsistGraphMixin implements RailPickIndex.Owner {
    @Unique private RailPickIndex omiya$pickIndex;

    @Override
    public RailPickIndex omiya$railPickIndex() {
        if (omiya$pickIndex == null) omiya$pickIndex = new RailPickIndex();
        return omiya$pickIndex;
    }

    @Inject(method = {"invalidateBounds", "disconnectNodes", "transferAll", "addNode"}, at = @At("HEAD"))
    private void omiya$invalidatePickIndex(CallbackInfo ci) {
        omiya$pickIndex = null;
    }

    // Create also returns false after replacing an existing edge in place.
    @Inject(method = "putConnection", at = @At("HEAD"))
    private void omiya$edgeChanged(CallbackInfoReturnable<Boolean> cir) {
        omiya$pickIndex = null;
    }
}
