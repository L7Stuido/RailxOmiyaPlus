package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Moves RailX's non-Flywheel track block rendering to the selected height. */
@Mixin(FlexiTrackRenderer.class)
public abstract class FlexiTrackRendererMixin {
	@Inject(method = "renderFlexiBlock", at = @At("HEAD"))
	private void railxOmiyaPlus$pushHeightTransform(
		FlexiTrackBlockEntity blockEntity,
		PoseStack poseStack,
		VertexConsumer vertexConsumer,
		int light,
		CallbackInfo ci
	) {
		poseStack.pushPose();
		Vec3 shift = FlexiTrackOffset.visual(blockEntity);
		poseStack.translate(shift.x, shift.y, shift.z);
	}

	@Inject(method = "renderFlexiBlock", at = @At("TAIL"))
	private void railxOmiyaPlus$popHeightTransform(
		FlexiTrackBlockEntity blockEntity,
		PoseStack poseStack,
		VertexConsumer vertexConsumer,
		int light,
		CallbackInfo ci
	) {
		poseStack.popPose();
	}
}
