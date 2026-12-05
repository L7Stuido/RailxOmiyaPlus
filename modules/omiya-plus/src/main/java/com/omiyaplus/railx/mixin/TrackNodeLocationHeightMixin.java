package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.graph.ITrackNodeLocation;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes Create's native Y offset compose with RailX's exact graph coordinates. */
// Apply after RailX (priority 1000). A later HEAD injector is emitted first, so this
// handler can compose the offset before RailX's cancellable exact-location handler.
@Mixin(value = TrackNodeLocation.class, priority = 900)
public abstract class TrackNodeLocationHeightMixin {
	@Shadow
	public int yOffsetPixels;

	@Inject(method = "getLocation", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$applyYOffsetToExactLocation(CallbackInfoReturnable<Vec3> cir) {
		Vec3 exactLocation = ((ITrackNodeLocation) this).getVecLocation();
		if (exactLocation != null) {
			cir.setReturnValue(exactLocation.add(0.0, yOffsetPixels / 16.0, 0.0));
		}
	}
}
