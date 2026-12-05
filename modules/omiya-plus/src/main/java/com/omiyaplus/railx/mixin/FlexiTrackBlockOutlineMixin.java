package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockOutline;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import net.minecraft.world.phys.Vec3;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlexiTrackBlockOutline.class)
public abstract class FlexiTrackBlockOutlineMixin {
	@Inject(method = "walkShapes", at = @At("HEAD"))
	private void railxOmiyaPlus$moveSelectionOutline(
		FlexiTrackBlockEntity blockEntity,
		TransformStack<?> transform,
		Function1<? super VoxelShape, Unit> renderer,
		CallbackInfo ci
	) {
		transform.pushPose();
		Vec3 shift = FlexiTrackOffset.visual(blockEntity);
		transform.translate(shift.x, shift.y, shift.z);
	}

	@Inject(method = "walkShapes", at = @At("TAIL"))
	private void railxOmiyaPlus$restoreSelectionOutline(
		FlexiTrackBlockEntity blockEntity,
		TransformStack<?> transform,
		Function1<? super VoxelShape, Unit> renderer,
		CallbackInfo ci
	) {
		transform.popPose();
	}
}
