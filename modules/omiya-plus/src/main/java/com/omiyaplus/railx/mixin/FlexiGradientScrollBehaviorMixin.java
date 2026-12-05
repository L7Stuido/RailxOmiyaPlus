package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiGradientScrollBehavior;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the build14 allowance while respecting larger build18 server settings. */
@Mixin(FlexiGradientScrollBehavior.class)
public abstract class FlexiGradientScrollBehaviorMixin {
	@ModifyExpressionValue(method = {"getNormalRange", "getCoarseRange"}, at = @At(
		value = "INVOKE", target = "Ljava/lang/Number;doubleValue()D"), require = 2, allow = 2)
	private double railxOmiyaPlus$extendGradientSlider(double configured) {
		return Math.max(70.0, configured);
	}
}
