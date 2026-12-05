package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.client.TurnoutClient;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackVisual;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Arrays;

@Mixin(targets = "com.simibubi.create.content.trains.track.TrackVisual$BezierTrackVisual", remap = false)
public abstract class TrackVisualBladeMixin {
	@Shadow @Final private TransformedInstance[] left;
	@Shadow @Final private TransformedInstance[] right;
	@Shadow @Final private TransformedInstance[] ties;
	@Inject(method = "<init>", at = @At("RETURN"))
	private void omiya$registerRails(TrackVisual owner, BezierConnection curve, CallbackInfo ci) {
		TurnoutClient.registerVisual(this, curve, Arrays.asList(left), Arrays.asList(right),Arrays.asList(ties));
        com.omiyaplus.railx.lod.TrackLod.register(this, ((com.omiyaplus.railx.mixin.lod.TrackContextAccessor)(Object)owner).omiya$trackContext().instancerProvider(), curve, Arrays.asList(left), Arrays.asList(right),Arrays.asList(ties));
	}
	@Inject(method = "delete", at = @At("HEAD"))
	private void omiya$forgetRails(CallbackInfo ci) { com.omiyaplus.railx.lod.TrackLod.remove(this); TurnoutClient.forgetVisual(this); }
}
