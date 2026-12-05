package com.omiyaplus.railx.mixin.lod;

import com.omiyaplus.railx.lod.PlatformLod;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TrackBlockEntity.class)
public abstract class TrackDistantSourceMixin {
    @Inject(method={"initialize","read","addConnection","removeConnection","remove"},at=@At("RETURN"))
    private void omiya$queueTrackSnapshot(CallbackInfo ci) {
        var be=(TrackBlockEntity)(Object)this;
        if(be.getLevel()!=null)PlatformLod.trackChanged(be.getLevel(),be.getBlockPos());
    }
}
