package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="com.lhwdev.minecraft.railx.common.BezierConnectionUtils",remap=false)
public abstract class RailxSlipSamplingMixin {
    @Inject(method="derivative",at=@At("HEAD"),cancellable=true) private static void omiya$tangent(BezierConnection c,double t,CallbackInfoReturnable<Vec3> ci){var curve=SlipRegistry.curve(c);if(curve!=null)ci.setReturnValue(curve.tangent(t).scale(curve.length));}
    @Inject(method="derivative2",at=@At("HEAD"),cancellable=true) private static void omiya$curvature(BezierConnection c,double t,CallbackInfoReturnable<Vec3> ci){var curve=SlipRegistry.curve(c);if(curve!=null){double a=Math.max(0,t-.0001),b=Math.min(1,t+.0001);ci.setReturnValue(curve.tangent(b).subtract(curve.tangent(a)).scale(curve.length/(b-a)));}}
    @Inject(method="minRadius",at=@At("HEAD"),cancellable=true) private static void omiya$radius(BezierConnection c,CallbackInfoReturnable<Double> ci){var curve=SlipRegistry.curve(c);if(curve!=null)ci.setReturnValue(curve.radius);}
}
