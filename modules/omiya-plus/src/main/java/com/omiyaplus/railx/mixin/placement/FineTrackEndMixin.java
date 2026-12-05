package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.placement.FinePlacement;
import com.simibubi.create.content.trains.track.TrackShape;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FlexiPlacementInfo.TrackEnd.class)
public abstract class FineTrackEndMixin {
    @Shadow public abstract Vec3 getNormalizedTangent();
    @Shadow public abstract Vec3 getNormalizedNormal();

    @Inject(method = "toKnownDirection", at = @At("HEAD"), cancellable = true)
    private void railxOmiyaPlus$preserveAxis(CallbackInfoReturnable<FlexiDirection> cir) {
        cir.setReturnValue(FinePlacement.exact(getNormalizedTangent(), getNormalizedNormal()));
    }

    @Inject(method = "toCreateShape", at = @At("HEAD"), cancellable = true)
    private void railxOmiyaPlus$exactCreateAxis(CallbackInfoReturnable<TrackShape> cir) {
        if(((FlexiPlacementInfo.TrackEnd)(Object)this).getState().getBlock() instanceof com.omiyaplus.railx.platform.PlatformBlock) {
            cir.setReturnValue(null);return;
        }
        var known = FinePlacement.exactKnown(getNormalizedTangent());
        cir.setReturnValue(known != null && getNormalizedNormal().distanceToSqr(new Vec3(0, 1, 0)) < 1e-20
            ? known.getCreateShape() : null);
    }
}
