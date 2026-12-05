package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FlexiTrackVisual.class)
public interface FlexiTrackVisualAccessor {
	@Invoker("getBe")
	FlexiTrackBlockEntity railxOmiyaPlus$getBlockEntity();
}
