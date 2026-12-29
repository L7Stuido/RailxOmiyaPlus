package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiPlaceResult;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiPlacementInfo;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackPlacement;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Cancellable;
import com.omiyaplus.railx.placement.CurveLengthProbe;
import com.omiyaplus.railx.platform.PlatformContent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FlexiTrackPlacement.class, remap = false)
public abstract class FlexiCurveLimitMixin {
    @WrapOperation(method = "resolveConnection", at = @At(value = "INVOKE",
            target = "Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiPlacementInfo;createCurve()V"))
    private void omiya$checkBeforeSimulation(FlexiPlacementInfo info, Operation<Void> original,
                                             @Cancellable CallbackInfoReturnable<FlexiPlaceResult> result) {
        original.call(info);
        if (info.getMaterial() != PlatformContent.MATERIAL && CurveLengthProbe.tooLong(info)) {
            result.setReturnValue(new FlexiPlaceResult.PlaceError(Component.translatable(CurveLengthProbe.MESSAGE), true));
        }
    }

    // connect is public and can also receive a prepared connection directly.
    @Inject(method = "connect", at = @At("HEAD"), cancellable = true)
    private void omiya$checkBeforePayment(FlexiPlacementInfo info, Level level, Player player,
                                          CallbackInfoReturnable<FlexiPlaceResult> result) {
        if (info.getMaterial() == PlatformContent.MATERIAL || !CurveLengthProbe.tooLong(info)) return;
        var message = Component.translatable(CurveLengthProbe.MESSAGE);
        if (!level.isClientSide) player.displayClientMessage(message, true);
        result.setReturnValue(new FlexiPlaceResult.PlaceError(message, true));
    }
}
