package com.omiyaplus.railx.mixin.turnout;

import com.lhwdev.minecraft.railx.common.rendering.CommonTrackVisual;
import com.omiyaplus.railx.switches.client.TurnoutClient;
import com.simibubi.create.content.trains.track.BezierConnection;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

@Mixin(targets = "com.lhwdev.minecraft.railx.common.rendering.CommonTrackVisual$Bezier", remap = false)
public abstract class CommonTrackVisualBladeMixin {
	@Shadow @Final private List<TransformedInstance> left;
	@Shadow @Final private List<TransformedInstance> right;
	@Shadow @Final private List<TransformedInstance> ties;
	@Inject(method = "<init>", at = @At("RETURN"))
	private void omiya$registerProxyRails(CommonTrackVisual owner, BezierConnection curve, CallbackInfo ci) {
		TurnoutClient.registerVisual(this, curve, left, right,ties);
        com.omiyaplus.railx.lod.TrackLod.register(this, ((com.omiyaplus.railx.mixin.lod.CommonTrackProviderAccessor)(Object)owner).omiya$trackProvider(), curve, left, right,ties);
	}
	@Inject(method = "delete", at = @At("HEAD"))
	private void omiya$forgetProxyRails(CallbackInfo ci) { com.omiyaplus.railx.lod.TrackLod.remove(this); TurnoutClient.forgetVisual(this); }
}
