package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlock;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.height.FlexiTrackNodes;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import com.simibubi.create.content.trains.graph.TrackNodeLocation.DiscoveredLocation;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Mixin(FlexiTrackBlock.class)
public abstract class FlexiTrackBlockMixin {
	/**
	 * Keep the part represented by {@link TrackNodeLocation#yOffsetPixels} out of the packed
	 * coordinate. This lets {@code allAdjacent()} recover the physical Flexi Track block while
	 * RailX's exact-coordinate extension retains the remaining sub-pixel height.
	 */
	@Inject(method = "getConnected", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$getHeightAwareConnections(
		BlockGetter worldIn,
		BlockPos pos,
		BlockState state,
		boolean linear,
		TrackNodeLocation connectedTo,
		CallbackInfoReturnable<Collection<DiscoveredLocation>> cir
	) {
		BlockGetter world = connectedTo != null && worldIn instanceof ServerLevel serverLevel
			? serverLevel.getServer().getLevel(connectedTo.dimension)
			: worldIn;
		if (world == null || !(world.getBlockEntity(pos) instanceof FlexiTrackBlockEntity blockEntity)) {
			cir.setReturnValue(List.of());
			return;
		}

		FlexiTrackBlock track = (FlexiTrackBlock) (Object) this;
		double height = FlexiTrackHeight.get(blockEntity);
		int heightPixels = railxOmiyaPlus$heightPixels(height);
		double encodedHeight = heightPixels / 16.0;
		Vec3 center = track.getTrackBase(world, pos, state).subtract(0.0, encodedHeight, 0.0);
		Vec3 normal = track.getUpNormal(world, pos, state);
		ResourceKey<Level> dimension = world instanceof Level level ? level.dimension() : Level.OVERWORLD;
		List<DiscoveredLocation> result = new ArrayList<>();

		for (Vec3 axis : track.getTrackAxes(world, pos, state)) {
			for (Direction.AxisDirection direction : Direction.AxisDirection.values()) {
				Vec3 farEnd = center.add(axis.scale(direction.getStep()));
				DiscoveredLocation first = railxOmiyaPlus$location(
					dimension, center, normal, axis, heightPixels, null,
					ITrackBlock.getMaterialSimple(world, center),
					ITrackBlock.getMaterialSimple(world, center)
				);
				DiscoveredLocation second = railxOmiyaPlus$location(
					dimension, center.add(axis.scale(direction.getStep() * 0.5)), normal, axis,
					heightPixels, null,
					ITrackBlock.getMaterialSimple(world, center),
					ITrackBlock.getMaterialSimple(world, farEnd)
				);
				railxOmiyaPlus$addIfConnected(result, connectedTo, first, second);
			}
		}

		if (!linear) {
			for (BezierConnection connection : blockEntity.getConnections().values()) {
				DiscoveredLocation first = railxOmiyaPlus$curveEnd(world, dimension, connection, true);
				DiscoveredLocation second = railxOmiyaPlus$curveEnd(world, dimension, connection, false);
				railxOmiyaPlus$addIfConnected(result, connectedTo, first, second);
			}
		}

		cir.setReturnValue(result);
	}

	@Unique
	private static DiscoveredLocation railxOmiyaPlus$curveEnd(
		BlockGetter world,
		ResourceKey<Level> dimension,
		BezierConnection connection,
		boolean first
	) {
		BlockPos ownerPos = connection.bePositions.get(first);
		Vec3 actualStart = connection.starts.get(first);
		double height = world.getBlockEntity(ownerPos) instanceof FlexiTrackBlockEntity flexiTrack
			? FlexiTrackHeight.get(flexiTrack)
			: 0.0;
		int heightPixels = railxOmiyaPlus$heightPixels(height);
		Vec3 graphBase = actualStart.subtract(0.0, heightPixels / 16.0, 0.0);
		int yOffsetPixels = heightPixels + connection.yOffsetAt(actualStart);
		TrackMaterial fallback = connection.getMaterial();
		return railxOmiyaPlus$location(
			dimension,
			graphBase,
			connection.normals.get(first),
			null,
			yOffsetPixels,
			connection,
			ITrackBlock.getMaterialSimple(world, actualStart, fallback),
			ITrackBlock.getMaterialSimple(world, Vec3.atLowerCornerOf(ownerPos), fallback)
		);
	}

	@Unique
	private static DiscoveredLocation railxOmiyaPlus$location(
		ResourceKey<Level> dimension,
		Vec3 position,
		Vec3 normal,
		Vec3 direction,
		int yOffsetPixels,
		BezierConnection turn,
		TrackMaterial materialA,
		TrackMaterial materialB
	) {
		DiscoveredLocation location = new DiscoveredLocation(dimension, position);
		// RailX may already have represented the remaining base-coordinate fraction as a
		// native Y offset. Preserve it when adding height and Create's smoothing offset.
		int baseYOffsetPixels = location.yOffsetPixels;
		return location
			.viaTurn(turn)
			.materials(materialA, materialB)
			.withNormal(normal)
			.withDirection(direction)
			.withYOffset(baseYOffsetPixels + yOffsetPixels);
	}

	@Unique
	private static void railxOmiyaPlus$addIfConnected(
		Collection<DiscoveredLocation> result,
		TrackNodeLocation connectedTo,
		DiscoveredLocation first,
		DiscoveredLocation second
	) {
		if (!first.dimension.equals(second.dimension)) {
			first.forceNode();
			second.forceNode();
		}
		if (connectedTo == null) {
			result.add(first);
			result.add(second);
			return;
		}

		boolean equalsFirst = first.equals(connectedTo);
		boolean equalsSecond = second.equals(connectedTo);
		if (!equalsFirst && !equalsSecond) return;
		if (!equalsFirst) result.add(first);
		if (!equalsSecond) result.add(second);
	}

	@Unique
	private static int railxOmiyaPlus$heightPixels(double height) {
		return FlexiTrackNodes.heightPixels(height);
	}

	@Inject(method = "getTrackBase", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$addHorizontalOffset(
		BlockGetter world,
		BlockPos pos,
		BlockState state,
		CallbackInfoReturnable<Vec3> cir
	) {
		if (world.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexiTrack) {
			Vec3 offset = FlexiTrackOffset.xz(flexiTrack);
			if (offset.x != 0.0 || offset.z != 0.0) {
				cir.setReturnValue(cir.getReturnValue().add(offset));
			}
		}
	}

	@Inject(method = "getElevationAtCenter", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$addNodeHeight(
		BlockGetter world,
		BlockPos pos,
		BlockState state,
		CallbackInfoReturnable<Double> cir
	) {
		if (world.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexiTrack) {
			cir.setReturnValue(cir.getReturnValue() + FlexiTrackHeight.get(flexiTrack));
		}
	}

	@Inject(method = "getShape", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$moveOutlineShape(
		BlockState state,
		BlockGetter world,
		BlockPos pos,
		net.minecraft.world.phys.shapes.CollisionContext context,
		CallbackInfoReturnable<VoxelShape> cir
	) {
		if (world.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexiTrack) {
			Vec3 shift = FlexiTrackOffset.visual(flexiTrack);
			if (shift.lengthSqr() != 0.0) {
				cir.setReturnValue(cir.getReturnValue().move(shift.x, shift.y, shift.z));
			}
		}
	}

	@Inject(method = "getInteractionShape", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$moveInteractionShape(
		BlockState state,
		BlockGetter world,
		BlockPos pos,
		CallbackInfoReturnable<VoxelShape> cir
	) {
		if (world.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexiTrack) {
			Vec3 shift = FlexiTrackOffset.visual(flexiTrack);
			if (shift.lengthSqr() != 0.0) {
				cir.setReturnValue(cir.getReturnValue().move(shift.x, shift.y, shift.z));
			}
		}
	}
}
