package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackVisual;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import net.minecraft.world.phys.Vec3;
import dev.engine_room.flywheel.lib.transform.PoseTransformStack;
import dev.engine_room.flywheel.lib.transform.Translate;
import net.minecraft.core.Vec3i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Extends RailX's Flywheel block-instance transform with the selected height. */
@Mixin(targets = "com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackVisual$BlockVisual")
public abstract class FlexiTrackVisualBlockVisualMixin {
	@Shadow(aliases = "this$0")
	@Final
	private FlexiTrackVisual railxOmiyaPlus$outer;

	@Redirect(
		method = "<init>",
		at = @At(
			value = "INVOKE",
			target = "Ldev/engine_room/flywheel/lib/transform/PoseTransformStack;translate(Lnet/minecraft/core/Vec3i;)Ldev/engine_room/flywheel/lib/transform/Translate;"
		)
	)
	private Translate<?> railxOmiyaPlus$translateVisual(
		PoseTransformStack transform,
		Vec3i visualPosition
	) {
		transform.translate(visualPosition);
		Vec3 shift = FlexiTrackOffset.visual(
			((FlexiTrackVisualAccessor) (Object) railxOmiyaPlus$outer).railxOmiyaPlus$getBlockEntity());
		return transform.translate((float) shift.x, (float) shift.y, (float) shift.z);
	}
}
