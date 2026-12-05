package com.omiyaplus.railx.mixin.turnout;

import com.google.common.collect.SetMultimap;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.omiyaplus.railx.switches.SlipRegistry;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="com.crystaelix.simurail.content.track.CurvedTrackSegmentCache",remap=false)
public abstract class SimurailSlipCacheMixin {
    @Shadow private ResourceKey<Level> dimension;
    @Shadow private SetMultimap<BezierConnection,Vec3i> curveToChunk;
    @Shadow public abstract boolean addCurve(BezierConnection curve);
    @Unique private Object omiya$layout;
    @Inject(method="addCurve",at=@At("HEAD"))
    private void omiya$attach(BezierConnection curve,CallbackInfoReturnable<Boolean> ci){SlipRegistry.attach(curve,dimension.location().toString(),!net.neoforged.fml.util.thread.EffectiveSide.get().isServer());}
    @Inject(method="findSegment",at=@At("HEAD"))
    private void omiya$refresh(CallbackInfoReturnable<?> ci){
        boolean client=!net.neoforged.fml.util.thread.EffectiveSide.get().isServer();Object next=SlipRegistry.snapshot(dimension.location().toString(),client);
        if(next==omiya$layout)return;omiya$layout=next;
        for(var curve:new java.util.ArrayList<>(curveToChunk.keySet()))addCurve(curve);
    }
    // Simurail 0.1.6 samples both segment ends into reused vectors. Require
    // both call sites: an upstream change must not silently break the cache.
    @WrapOperation(method="addCurve",at=@At(value="INVOKE",target="Lcom/crystaelix/simurail/api/math/CubicBezier3dc;position(DLorg/joml/Vector3d;)Lorg/joml/Vector3d;"),require=2,allow=2)
    private Vector3d omiya$boundsVector(@Coerce Object controls,double t,Vector3d dest,Operation<Vector3d> original,BezierConnection curve){
        var s=SlipRegistry.curve(curve);if(s==null)return original.call(controls,t,dest);
        // addCurve ignores the return value and reads dest afterwards.
        var p=s.position(t);return dest.set(p.x,p.y,p.z);
    }
}
