package com.omiyaplus.railx.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.trains.graph.TrackGraphLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Prevents Steam 'n' Rails' client highlighter from dereferencing an empty graph during sync. */
@Mixin(targets = "com.railwayteam.railways.content.qol.TrackEdgePointHighlighter")
public abstract class SteamNRailsTrackEdgePointHighlighterMixin {
	@WrapOperation(
		method = "clientTick",
		at = @At(
			value = "INVOKE",
			target = "Lcom/simibubi/create/content/trains/graph/TrackGraphHelper;getGraphLocationAt(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction$AxisDirection;Lnet/minecraft/world/phys/Vec3;)Lcom/simibubi/create/content/trains/graph/TrackGraphLocation;",
			remap = false
		),
		require = 0
	)
	private static TrackGraphLocation railxOmiyaPlus$ignoreEmptyStraightGraph(
		Level level,
		BlockPos pos,
		Direction.AxisDirection direction,
		Vec3 axis,
		Operation<TrackGraphLocation> original
	) {
		return railxOmiyaPlus$usable(original.call(level, pos, direction, axis));
	}

	@WrapOperation(
		method = "clientTick",
		at = @At(
			value = "INVOKE",
			target = "Lcom/simibubi/create/content/trains/graph/TrackGraphHelper;getBezierGraphLocationAt(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction$AxisDirection;Lcom/simibubi/create/content/trains/track/BezierTrackPointLocation;)Lcom/simibubi/create/content/trains/graph/TrackGraphLocation;",
			remap = false
		),
		require = 0
	)
	private static TrackGraphLocation railxOmiyaPlus$ignoreEmptyBezierGraph(
		Level level,
		BlockPos pos,
		Direction.AxisDirection direction,
		com.simibubi.create.content.trains.track.BezierTrackPointLocation target,
		Operation<TrackGraphLocation> original
	) {
		return railxOmiyaPlus$usable(original.call(level, pos, direction, target));
	}

	private static TrackGraphLocation railxOmiyaPlus$usable(TrackGraphLocation location) {
		return location != null && location.graph != null ? location : null;
	}
}
