package com.omiyaplus.railx.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.omiyaplus.railx.client.TrainRoll;
import com.simibubi.create.content.contraptions.OrientedContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds roll after Create has aligned an oriented contraption to its travel direction. */
@Mixin(OrientedContraptionEntity.class)
public abstract class OrientedContraptionEntityTrainRollMixin {
	@Inject(method = "applyLocalTransforms", at = @At("TAIL"))
	private void railxOmiyaPlus$applyTrainRoll(PoseStack poseStack, float partialTick, CallbackInfo ci) {
		if (!((Object) this instanceof CarriageContraptionEntity carriageEntity)) {
			return;
		}

		// RailX already applies its interpolated roll with the opposite local-axis sign.
        // Apply only the difference needed for the saved Omiya client setting.
        float nativeRoll = ((com.lhwdev.minecraft.railx.common.carriageTilt.OrientedContraptionEntityWithRoll) (Object) this)
            .getRailx$viewZRot(partialTick);
        float roll = TrainRoll.getCarriageRollDegrees(carriageEntity, partialTick) + nativeRoll;
		if (roll != 0.0f) {
			Direction forwardDirection = carriageEntity.getInitialOrientation().getCounterClockWise();
			Direction.Axis axis = forwardDirection.getAxis();
			// The roll was measured around the signed assembly direction. Convert it to the
			// positive local X/Z axis used by TransformStack so north/west assemblies do not invert.
			float localRoll = roll * forwardDirection.getAxisDirection().getStep();
			TransformStack transforms = TransformStack.of(poseStack).center();
			if (axis == Direction.Axis.X) {
				transforms.rotateXDegrees(localRoll);
			} else if (axis == Direction.Axis.Z) {
				transforms.rotateZDegrees(localRoll);
			}
			transforms.uncenter();
		}
	}
}
