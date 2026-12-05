package com.omiyaplus.railx.mixin.turnout;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Pseudo
@Mixin(targets="com.crystaelix.simurail.content.track.TrackSegmentHelper", remap=false)
public abstract class SimurailTrackSearchMixin {
    @WrapOperation(method="findBlockTrackSegment", at=@At(value="INVOKE", target="Ldev/ryanhcode/sable/companion/math/JOMLConversion;atBottomCenterOf(Lnet/minecraft/core/Vec3i;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"))
    private static Vector3d omiya$actualCenter(Vec3i pos, Vector3d dest, Operation<Vector3d> original,
                                               @Local(argsOnly=true) Level level) {
        var center = original.call(pos, dest);
        if (level.getBlockEntity(new BlockPos(pos)) instanceof FlexiTrackBlockEntity flexi)
            center.add(FlexiTrackOffset.getX(flexi), 0, FlexiTrackOffset.getZ(flexi));
        // The original call immediately adds getElevationAtCenter, which includes Height.
        return center;
    }

    @ModifyExpressionValue(method="findBlockTrackSegment", at={
        @At(value="INVOKE", target="Lnet/minecraft/util/Mth;floor(D)I", ordinal=0),
        @At(value="INVOKE", target="Lnet/minecraft/util/Mth;floor(D)I", ordinal=2)}, require=2, allow=2)
    private static int omiya$minOwner(int original) { return original - 1; }

    @ModifyExpressionValue(method="findBlockTrackSegment", at={
        @At(value="INVOKE", target="Lnet/minecraft/util/Mth;ceil(D)I", ordinal=0),
        @At(value="INVOKE", target="Lnet/minecraft/util/Mth;ceil(D)I", ordinal=2)}, require=2, allow=2)
    private static int omiya$maxOwner(int original) { return original + 1; }

    @ModifyArg(method="findBlockTrackSegment", at=@At(value="INVOKE", target="Lcom/crystaelix/simurail/api/util/SubLevelUtil;getIntersectingSubLevels(Lnet/minecraft/world/level/Level;Lorg/joml/Vector3dc;D)Ljava/lang/Iterable;"), index=2)
    private static double omiya$sublevelRange(double original) { return original + 1; }

}
