package com.omiyaplus.railx.mixin;

import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Create only samples a 0.25m cube around the node. An X/Z shift of up to 1m plus the 0.5m
 * curve-start offset can place the node two blocks away from the owning Flexi Track. Extra
 * XZ neighbors let TrackPropagator find that owner; getConnected still has to list this
 * exact location, so unrelated tracks are not merged.
 */
@Mixin(TrackNodeLocation.class)
public abstract class TrackNodeLocationAllAdjacentMixin {
	@Inject(method = "allAdjacent", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$expandHorizontalSearch(CallbackInfoReturnable<Collection<BlockPos>> cir) {
		Collection<BlockPos> original = cir.getReturnValue();
		if (original == null || original.isEmpty()) {
			return;
		}
		Set<BlockPos> expanded = new HashSet<>(original.size() * 9);
		for (BlockPos pos : original) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					expanded.add(pos.offset(dx, 0, dz));
				}
			}
		}
		cir.setReturnValue(expanded);
	}
}
