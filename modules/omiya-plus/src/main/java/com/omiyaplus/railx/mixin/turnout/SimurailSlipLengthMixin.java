package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=BezierConnection.class,priority=900)
public abstract class SimurailSlipLengthMixin {
    @Inject(method="simurail$quadratureLength",at=@At("HEAD"),cancellable=true,remap=false)
    private void omiya$length(CallbackInfoReturnable<Double> ci){var s=SlipRegistry.curve((BezierConnection)(Object)this);if(s!=null)ci.setReturnValue(s.length);}
}
