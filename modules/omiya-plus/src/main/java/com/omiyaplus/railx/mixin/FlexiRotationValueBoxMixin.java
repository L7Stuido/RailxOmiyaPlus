package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.omiyaplus.railx.platform.PlatformBlockEntity;
import com.omiyaplus.railx.platform.PlatformFrame;
import com.omiyaplus.railx.platform.PlatformGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiRotationValueBox")
public abstract class FlexiRotationValueBoxMixin {
	@Inject(method = "getLocalOffset", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$moveWrenchControl(
		LevelAccessor level,
		BlockPos pos,
		BlockState state,
		CallbackInfoReturnable<Vec3> cir
	) {
		if (level.getBlockEntity(pos) instanceof PlatformBlockEntity platform && !platform.getState().isEmpty()) {
			// RailX's thin-rail control sits inside a platform. Follow its actual top face,
			// including gradient, cant and all three node offsets.
			var frame = PlatformFrame.of(platform.axis(), platform.getShape().getNormal());
			cir.setReturnValue(new Vec3(.5, 0, .5).add(FlexiTrackOffset.visual(platform))
				.add(frame.up().scale(PlatformGeometry.TOP)));
			return;
		}
		if (cir.getReturnValue() == null) {
			return;
		}
		if (level.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexiTrack) {
			cir.setReturnValue(cir.getReturnValue().add(FlexiTrackOffset.visual(flexiTrack)));
		}
	}
}
