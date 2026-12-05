package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.height.FlexiTrackHeightAccess;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlexiTrackBlockEntity.class)
public abstract class FlexiTrackBlockEntityMixin implements FlexiTrackHeightAccess {
	@Unique
	private double railxOmiyaPlus$height;
	@Unique
	private double railxOmiyaPlus$offsetX;
	@Unique
	private double railxOmiyaPlus$offsetZ;
	@Unique
	private boolean railxOmiyaPlus$needsLegacyGraphCleanup = true;

	@Override
	public double railxOmiyaPlus$getHeight() {
		return railxOmiyaPlus$height;
	}

	@Override
	public void railxOmiyaPlus$setHeight(double height) {
		railxOmiyaPlus$height = FlexiTrackHeight.clamp(height);
	}

	@Override
	public double railxOmiyaPlus$getOffsetX() {
		return railxOmiyaPlus$offsetX;
	}

	@Override
	public void railxOmiyaPlus$setOffsetX(double offsetX) {
		railxOmiyaPlus$offsetX = FlexiTrackOffset.clamp(offsetX);
	}

	@Override
	public double railxOmiyaPlus$getOffsetZ() {
		return railxOmiyaPlus$offsetZ;
	}

	@Override
	public void railxOmiyaPlus$setOffsetZ(double offsetZ) {
		railxOmiyaPlus$offsetZ = FlexiTrackOffset.clamp(offsetZ);
	}

	@Override
	public boolean railxOmiyaPlus$needsLegacyGraphCleanup() {
		return railxOmiyaPlus$needsLegacyGraphCleanup;
	}

	@Override
	public void railxOmiyaPlus$setNeedsLegacyGraphCleanup(boolean value) {
		railxOmiyaPlus$needsLegacyGraphCleanup = value;
	}

	@Inject(method = "write", at = @At("TAIL"))
	private void railxOmiyaPlus$writeHeight(
		CompoundTag tag,
		HolderLookup.Provider registries,
		boolean clientPacket,
		CallbackInfo ci
	) {
		tag.putDouble(FlexiTrackHeight.NBT_KEY, railxOmiyaPlus$height);
		tag.putDouble(FlexiTrackOffset.NBT_KEY_X, railxOmiyaPlus$offsetX);
		tag.putDouble(FlexiTrackOffset.NBT_KEY_Z, railxOmiyaPlus$offsetZ);
		if (railxOmiyaPlus$needsLegacyGraphCleanup) {
			tag.remove(FlexiTrackHeight.GRAPH_VERSION_NBT_KEY);
		} else {
			tag.putInt(FlexiTrackHeight.GRAPH_VERSION_NBT_KEY, FlexiTrackHeight.GRAPH_VERSION);
		}
	}

	@Inject(method = "read", at = @At("TAIL"))
	private void railxOmiyaPlus$readHeight(
		CompoundTag tag,
		HolderLookup.Provider registries,
		boolean clientPacket,
		CallbackInfo ci
	) {
		railxOmiyaPlus$height = tag.contains(FlexiTrackHeight.NBT_KEY)
			? FlexiTrackHeight.clamp(tag.getDouble(FlexiTrackHeight.NBT_KEY))
			: 0.0;
		railxOmiyaPlus$offsetX = tag.contains(FlexiTrackOffset.NBT_KEY_X)
			? FlexiTrackOffset.clamp(tag.getDouble(FlexiTrackOffset.NBT_KEY_X))
			: 0.0;
		railxOmiyaPlus$offsetZ = tag.contains(FlexiTrackOffset.NBT_KEY_Z)
			? FlexiTrackOffset.clamp(tag.getDouble(FlexiTrackOffset.NBT_KEY_Z))
			: 0.0;
		railxOmiyaPlus$needsLegacyGraphCleanup =
			tag.getInt(FlexiTrackHeight.GRAPH_VERSION_NBT_KEY) < FlexiTrackHeight.GRAPH_VERSION;
	}
}
