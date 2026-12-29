package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiState;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiCantScrollBehavior;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiDirectionScrollBehavior;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiGradientScrollBehavior;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiTrackRotateScrollBehavior;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Cancellable;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.placement.RotationLengthCheck;
import kotlin.jvm.functions.Function1;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaterniondc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {FlexiDirectionScrollBehavior.class, FlexiGradientScrollBehavior.class, FlexiCantScrollBehavior.class},
        remap = false)
public abstract class RotationLengthMixin {
    @WrapOperation(method = "applyRotation(Lnet/minecraft/world/entity/player/Player;D)Z", at = {
            @At(value = "INVOKE", target = "Lcom/lhwdev/minecraft/railx/flexiTrack/rotate/FlexiDirectionScrollBehavior;applyRotation(Lkotlin/jvm/functions/Function1;Lorg/joml/Quaterniondc;)V"),
            @At(value = "INVOKE", target = "Lcom/lhwdev/minecraft/railx/flexiTrack/rotate/FlexiGradientScrollBehavior;applyRotation(Lkotlin/jvm/functions/Function1;Lorg/joml/Quaterniondc;)V"),
            @At(value = "INVOKE", target = "Lcom/lhwdev/minecraft/railx/flexiTrack/rotate/FlexiCantScrollBehavior;applyRotation(Lkotlin/jvm/functions/Function1;Lorg/joml/Quaterniondc;)V")
    }, require = 1, allow = 1)
    private void omiya$preflightRotation(@Coerce FlexiTrackRotateScrollBehavior behavior,
            Function1<FlexiState, FlexiState> transform, Quaterniondc rotation, Operation<Void> original,
            @Local(argsOnly = true) Player player, @Cancellable CallbackInfoReturnable<Boolean> result) {
        var be = (FlexiTrackBlockEntity) behavior.blockEntity;
        var next = transform.invoke(be.getState());
        if (!RotationLengthCheck.allowsRotation(be, player, next, rotation)) {
            result.setReturnValue(false);
            return;
        }
        original.call(behavior, transform, rotation);
    }
}
