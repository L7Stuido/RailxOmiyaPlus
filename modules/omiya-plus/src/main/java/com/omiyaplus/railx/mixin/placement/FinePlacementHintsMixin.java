package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.omiyaplus.railx.placement.FinePlacement;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FlexiTrackPlacementClient.class)
public abstract class FinePlacementHintsMixin {
    @ModifyExpressionValue(method = "clientTick", at = @At(value = "INVOKE", target =
        "Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiDirection$Known;getOrdinal()I"))
    private int railxOmiyaPlus$hintHeading(int original) {
        var player = Minecraft.getInstance().player;
        return player != null && FlexiTrackPlacementClient.INSTANCE.isFlexibleClient()
            ? 256 + FinePlacement.heading(player) : original;
    }
}
