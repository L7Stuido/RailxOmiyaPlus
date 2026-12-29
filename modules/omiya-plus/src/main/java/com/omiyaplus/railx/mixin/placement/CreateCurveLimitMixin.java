package com.omiyaplus.railx.mixin.placement;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Cancellable;
import com.omiyaplus.railx.placement.CurveLengthProbe;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackPlacement;
import com.simibubi.create.content.trains.track.TrackPlacement.PlacementInfo;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TrackPlacement.class, remap = false)
public abstract class CreateCurveLimitMixin {
    // The first assignment is a preliminary client preview. The second is the final
    // curve after straight extensions, immediately before valid=true and simulation.
    @WrapOperation(method = "tryConnect", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 1,
            target = "Lcom/simibubi/create/content/trains/track/TrackPlacement$PlacementInfo;curve:" +
                    "Lcom/simibubi/create/content/trains/track/BezierConnection;"))
    private static void omiya$checkCurve(PlacementInfo info, BezierConnection curve, Operation<Void> original,
                                         @Cancellable CallbackInfoReturnable<PlacementInfo> result) {
        if (curve != null && CurveLengthProbe.tooLong(curve)) {
            result.setReturnValue(info.tooJumbly().withMessage("railxomiyaplus.curve_too_long"));
            return;
        }
        original.call(info, curve);
    }
}
