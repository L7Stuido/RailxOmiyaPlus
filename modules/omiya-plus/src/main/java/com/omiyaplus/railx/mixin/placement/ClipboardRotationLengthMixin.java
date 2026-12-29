package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiTrackRotateScrollBehaviors;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.placement.RotationLengthCheck;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(value = FlexiTrackRotateScrollBehaviors.class, remap = false)
public abstract class ClipboardRotationLengthMixin {
    // Use the orientation already selected by RailX's clipboard solver.
    @Inject(method = "readFromClipboard", at = @At(value = "INVOKE",
            target = "Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiTrackBlockEntity;updateEachConnections(Lkotlin/jvm/functions/Function1;)V"),
            cancellable = true)
    private void omiya$checkPaste(CallbackInfoReturnable<Boolean> result, @Local(argsOnly = true) Player player,
            @Local Vec3 axis, @Local Map<BlockPos, Boolean> signs, @Local(ordinal = 1) boolean opposite) {
        var be = (FlexiTrackBlockEntity) ((ScrollValueBehaviour) (Object) this).blockEntity;
        if (!RotationLengthCheck.allows(be, player, curve -> axis.scale((signs.get(curve.getKey()) ^ opposite) ? 1 : -1)))
            result.setReturnValue(false);
    }
}
