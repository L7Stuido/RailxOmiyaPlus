package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** SimuRail bypasses Create sampling and caches cubic control points. */
@Pseudo
@Mixin(targets="com.crystaelix.simurail.api.math.SimurailMath",remap=false)
public abstract class SimurailSlipMathMixin {
    @Inject(method="position",at=@At("HEAD"),cancellable=true)
    private static void omiya$position(BezierConnection c,double t,Vector3d dest,CallbackInfoReturnable<Vector3d> ci){var s=SlipRegistry.curve(c);if(s!=null){var p=s.position(t);ci.setReturnValue(dest.set(p.x,p.y,p.z));}}
    @Inject(method="velocity",at=@At("HEAD"),cancellable=true)
    private static void omiya$velocity(BezierConnection c,double t,Vector3d dest,CallbackInfoReturnable<Vector3d> ci){var s=SlipRegistry.curve(c);if(s!=null){var p=s.tangent(t).scale(s.length);ci.setReturnValue(dest.set(p.x,p.y,p.z));}}
    @Inject(method="curvature",at=@At("HEAD"),cancellable=true)
    private static void omiya$curvature(BezierConnection c,double t,Vector3d dest,CallbackInfoReturnable<Vector3d> ci){var s=SlipRegistry.curve(c);if(s!=null){double a=Math.max(0,t-.0001),b=Math.min(1,t+.0001);var p=s.tangent(b).subtract(s.tangent(a)).scale(1/((b-a)*s.length));ci.setReturnValue(dest.set(p.x,p.y,p.z));}}
    @Inject(method="length",at=@At("HEAD"),cancellable=true)
    private static void omiya$length(BezierConnection c,double from,double to,CallbackInfoReturnable<Double> ci){var s=SlipRegistry.curve(c);if(s!=null)ci.setReturnValue(Math.abs(to-from)*s.length);}
    @Inject(method="segmentToCurveT(Lcom/simibubi/create/content/trains/track/BezierConnection;DDDI)D",at=@At("HEAD"),cancellable=true)
    private static void omiya$parameter(BezierConnection c,double from,double to,double t,int iterations,CallbackInfoReturnable<Double> ci){if(SlipRegistry.curve(c)!=null)ci.setReturnValue(from+(to-from)*Math.clamp(t,0,1));}
}
