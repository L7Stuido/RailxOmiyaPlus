package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SnrSwitchAdapter;
import com.railwayteam.railways.content.switches.TrackSwitchBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackSwitchBlockEntity.class, remap = false)
public abstract class SnrTrackSwitchBlockEntityMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void omiya$observeSwitch(CallbackInfo ci) {
		SnrSwitchAdapter.tick((TrackSwitchBlockEntity) (Object) this);
	}
}
