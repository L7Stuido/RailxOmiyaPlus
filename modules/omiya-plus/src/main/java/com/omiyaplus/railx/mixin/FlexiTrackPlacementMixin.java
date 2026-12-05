package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackPlacement;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Keep the historic Omiya 70-per-mille allowance when loading build14 configuration values.
 */
@Mixin(FlexiTrackPlacement.class)
public abstract class FlexiTrackPlacementMixin {
	private static final double MINIMUM_GRADIENT_PER_MILLE = 70.0;

	@ModifyExpressionValue(
		method = "validateConnect",
		at = @At(
			value = "INVOKE",
			target = "Ljava/lang/Number;doubleValue()D"
		)
	)
	private double railxOmiyaPlus$allowSeventyPerMillePlacement(double configuredMaximum) {
		return Math.max(configuredMaximum, MINIMUM_GRADIENT_PER_MILLE);
	}
}
