package com.omiyaplus.railx.mixin.turnout;

import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** RailX's fake-track rasterizer samples cubic controls directly. Keep it on the effective path. */
@Mixin(targets="com.lhwdev.minecraft.railx.common.fakeTracks.FakeTrackStateKt",remap=false)
public abstract class SlipRasterMixin {
    @Redirect(method={"rasterizeOrdered","rasterizeMiddlesOrdered"},at=@At(value="INVOKE",target="Lnet/createmod/catnip/math/VecHelper;bezier(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
    private static Vec3 omiya$point(Vec3 a,Vec3 b,Vec3 c,Vec3 d,float t,BezierConnection curve,Vec3i offset){
        var slip=SlipRegistry.curve(curve);return slip==null?VecHelper.bezier(a,b,c,d,t):slip.position(t).subtract(curve.starts.getFirst()).add(a);
    }
    @Redirect(method={"rasterizeOrdered","rasterizeMiddlesOrdered"},at=@At(value="INVOKE",target="Lnet/createmod/catnip/math/VecHelper;bezierDerivative(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
    private static Vec3 omiya$tangent(Vec3 a,Vec3 b,Vec3 c,Vec3 d,float t,BezierConnection curve,Vec3i offset){
        var slip=SlipRegistry.curve(curve);return slip==null?VecHelper.bezierDerivative(a,b,c,d,t):slip.tangent(t);
    }
}
