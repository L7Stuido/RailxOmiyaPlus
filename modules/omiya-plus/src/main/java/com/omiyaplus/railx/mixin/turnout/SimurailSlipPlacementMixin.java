package com.omiyaplus.railx.mixin.turnout;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Pseudo
@Mixin(targets="com.crystaelix.simurail.content.bogey.PhysicsBogeyCurvePlacementPacket",remap=false)
public abstract class SimurailSlipPlacementMixin {
    @WrapOperation(method="handle",at=@At(value="INVOKE",target="Lcom/crystaelix/simurail/api/math/CubicBezier3dc;position(DLorg/joml/Vector3d;)Lorg/joml/Vector3d;"))
    private Vector3d omiya$position(@Coerce Object controls,double t,Vector3d dest,Operation<Vector3d> original,@Local BezierConnection connection){var s=SlipRegistry.curve(connection);if(s==null)return original.call(controls,t,dest);var p=s.position(t);return dest.set(p.x,p.y,p.z);}
    @WrapOperation(method="handle",at=@At(value="INVOKE",target="Lcom/crystaelix/simurail/api/math/CubicBezier3dc;velocity(DLorg/joml/Vector3d;)Lorg/joml/Vector3d;"))
    private Vector3d omiya$velocity(@Coerce Object controls,double t,Vector3d dest,Operation<Vector3d> original,@Local BezierConnection connection){var s=SlipRegistry.curve(connection);if(s==null)return original.call(controls,t,dest);var p=s.tangent(t).scale(s.length);return dest.set(p.x,p.y,p.z);}
}
