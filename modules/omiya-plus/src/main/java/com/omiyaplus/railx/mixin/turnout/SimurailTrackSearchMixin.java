package com.omiyaplus.railx.mixin.turnout;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.simibubi.create.content.trains.graph.*;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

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

    @WrapOperation(method="findBlockTrackSegment", at=@At(value="INVOKE", target="Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState omiya$loadedCandidates(Level level, BlockPos pos, Operation<BlockState> original) {
        return level.hasChunkAt(pos) ? original.call(level, pos) : Blocks.AIR.defaultBlockState();
    }

    @ModifyArgs(method="findBlockTrackSegment", at=@At(value="INVOKE", target="Lcom/crystaelix/simurail/content/track/StraightTrackSegment;<init>(Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;DDLorg/joml/Vector3dc;Lcom/simibubi/create/content/trains/track/TrackMaterial;)V"))
    private static void omiya$graphHeightBaseline(Args args, @Local TrackEdge edge, @Local TrackGraph graph) {
        TrackNodeLocation start = args.get(0), end = args.get(1);
        args.set(2, edge.getPosition(graph, 0).y - start.getLocation().y);
        args.set(3, edge.getPosition(graph, 1).y - end.getLocation().y);
    }
}
