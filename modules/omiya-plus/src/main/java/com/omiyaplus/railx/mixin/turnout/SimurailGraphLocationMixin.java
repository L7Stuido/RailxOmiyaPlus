package com.omiyaplus.railx.mixin.turnout;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.omiyaplus.railx.height.*;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.simibubi.create.content.trains.graph.*;
import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The second half of block reacquisition: map the shifted block into its graph edge. */
@Mixin(value=TrackGraphHelper.class, remap=false)
public abstract class SimurailGraphLocationMixin {
    @WrapOperation(method="getGraphLocationAt", at=@At(value="INVOKE", target="Lnet/minecraft/world/phys/Vec3;atBottomCenterOf(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/world/phys/Vec3;"), require=2, allow=2)
    private static Vec3 omiya$actualCenter(Vec3i position, Operation<Vec3> original,
                                          @Local(argsOnly=true) Level level) {
        var center=original.call(position);
        return level.getBlockEntity(new BlockPos(position)) instanceof FlexiTrackBlockEntity flexi
            ? center.add(FlexiTrackOffset.xz(flexi)) : center;
    }

    @WrapOperation(method="getGraphLocationAt", at=@At(value="NEW", target="(Lnet/minecraft/world/phys/Vec3;)Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;"))
    private static TrackNodeLocation omiya$centerKey(Vec3 center, Operation<TrackNodeLocation> original,
                                                     @Local(argsOnly=true) Level level,
                                                     @Local(argsOnly=true) BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof FlexiTrackBlockEntity flexi)) return original.call(center);
        return FlexiTrackNodes.curveEnd(level.dimension(),center,FlexiTrackNodes.heightPixels(FlexiTrackHeight.get(flexi)),0);
    }
}
