package com.omiyaplus.railx.mixin.placement;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.omiyaplus.railx.placement.CurveLengthProbe;
import net.createmod.catnip.data.Couple;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.simibubi.create.content.trains.track.BezierConnection$Runtime", remap = false)
public abstract class CurveLengthProbeMixin {
    // Create has already stored the exact length using the installed determineHandles
    // and computeLength methods. Only the segment count reads this first GETFIELD.
    @ModifyExpressionValue(method = "<init>", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD, ordinal = 0,
            target = "Lcom/simibubi/create/content/trains/track/BezierConnection$Runtime;length:D"))
    private double omiya$oneProbeSegment(double length, Couple<Vec3> starts, Couple<Vec3> axes) {
        return starts instanceof CurveLengthProbe ? 0.5 : length;
    }
}
