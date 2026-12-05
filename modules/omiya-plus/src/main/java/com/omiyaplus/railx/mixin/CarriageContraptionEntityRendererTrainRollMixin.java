package com.omiyaplus.railx.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.omiyaplus.railx.client.TrainRoll;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntityRenderer;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps bogey renders aligned with the visual roll applied to the carriage body. */
@Mixin(CarriageContraptionEntityRenderer.class)
public abstract class CarriageContraptionEntityRendererTrainRollMixin {
	@Inject(method = "translateBogey", at = @At("TAIL"))
	private static void railxOmiyaPlus$applyBogeyRoll(
		PoseStack poseStack,
		CarriageBogey bogey,
		int bogeySpacing,
		float viewYRot,
		float viewXRot,
		float partialTick,
		CallbackInfo ci
	) {
		float nativeTilt = ((com.lhwdev.minecraft.railx.common.carriageTilt.CarriageBogeyWithTilt) (Object) bogey)
            .getRailx$tilt().getValue(partialTick);
        // RailX rotates by -nativeTilt, in the same centered bogey space.
        float roll = TrainRoll.getBogeyRollDegrees(bogey) + nativeTilt;
		if (roll != 0.0f) {
			TransformStack.of(poseStack).rotateZDegrees(roll);
		}
	}
}
