package com.omiyaplus.railx.offset;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.height.FlexiTrackHeightAccess;
import kotlin.Unit;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Horizontal node shift stored on the Flexi Track block entity. Packed graph coords follow the node. */
public final class FlexiTrackOffset {
	public static final String NBT_KEY_X = "RailxOmiyaPlusOffsetX";
	public static final String NBT_KEY_Z = "RailxOmiyaPlusOffsetZ";
	public static final int SLIDER_STEPS = 100;
	public static final double MIN_METRES = -1.0;
	public static final double MAX_METRES = 1.0;

	private FlexiTrackOffset() {}

	public static double getX(FlexiTrackBlockEntity blockEntity) {
		return ((FlexiTrackHeightAccess) blockEntity).railxOmiyaPlus$getOffsetX();
	}

	public static double getZ(FlexiTrackBlockEntity blockEntity) {
		return ((FlexiTrackHeightAccess) blockEntity).railxOmiyaPlus$getOffsetZ();
	}

	public static Vec3 xz(FlexiTrackBlockEntity blockEntity) {
		return new Vec3(getX(blockEntity), 0.0, getZ(blockEntity));
	}

	public static Vec3 visual(FlexiTrackBlockEntity blockEntity) {
		return new Vec3(getX(blockEntity), FlexiTrackHeight.get(blockEntity), getZ(blockEntity));
	}

	public static int toSliderValue(double offset) {
		double range = MAX_METRES - MIN_METRES;
		return Mth.clamp((int) Math.round((clamp(offset) - MIN_METRES) / range * SLIDER_STEPS), 0, SLIDER_STEPS);
	}

	public static double fromSliderValue(int value) {
		double range = MAX_METRES - MIN_METRES;
		return clamp(MIN_METRES + Mth.clamp(value, 0, SLIDER_STEPS) / (double) SLIDER_STEPS * range);
	}

	public static String format(double offset) {
		return String.format(java.util.Locale.ROOT, "%.2f m", clamp(offset));
	}

	public static double clamp(double offset) {
		return Mth.clamp(offset, MIN_METRES, MAX_METRES);
	}

	public static void setXAndRebuild(FlexiTrackBlockEntity blockEntity, double requestedX) {
		setAndRebuild(blockEntity, requestedX, getZ(blockEntity));
	}

	public static void setZAndRebuild(FlexiTrackBlockEntity blockEntity, double requestedZ) {
		setAndRebuild(blockEntity, getX(blockEntity), requestedZ);
	}

	public static void setAndRebuild(FlexiTrackBlockEntity blockEntity, double requestedX, double requestedZ) {
		double offsetX = clamp(requestedX);
		double offsetZ = clamp(requestedZ);
		FlexiTrackHeightAccess access = (FlexiTrackHeightAccess) blockEntity;
		boolean changed = Math.abs(access.railxOmiyaPlus$getOffsetX() - offsetX) >= 0.000001
			|| Math.abs(access.railxOmiyaPlus$getOffsetZ() - offsetZ) >= 0.000001;
		if (!changed) {
			return;
		}

		blockEntity.updateEachConnections(context -> {
			access.railxOmiyaPlus$setOffsetX(offsetX);
			access.railxOmiyaPlus$setOffsetZ(offsetZ);
			context.forEachConnections(connection -> {
				FlexiTrackHeight.updateCurveStarts(blockEntity, context.getLevel(), connection);
				return Unit.INSTANCE;
			});
			return Unit.INSTANCE;
		});
	}
}
