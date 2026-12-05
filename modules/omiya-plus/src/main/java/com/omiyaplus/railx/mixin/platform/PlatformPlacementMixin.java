package com.omiyaplus.railx.mixin.platform;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.platform.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Narrow hooks: solve, draw and commit stay in RailX's existing placement flow. */
@Mixin(FlexiTrackPlacement.class)
public abstract class PlatformPlacementMixin {
    @ModifyExpressionValue(method="validateConnect",at=@At(value="INVOKE",
        target="Lnet/neoforged/neoforge/common/ModConfigSpec$IntValue;getAsInt()I",ordinal=0))
    private int platform$length(int configured,FlexiPlacementInfo info,Level level){
        return info.getMaterial() == PlatformContent.MATERIAL ? PlatformCurve.MAX_DISTANCE : normalTrackLimit(configured);
    }

    @ModifyExpressionValue(method="validateConnect",at=@At(value="INVOKE",
        target="Lnet/neoforged/neoforge/common/ModConfigSpec$IntValue;getAsInt()I",ordinal=1))
    private int platform$arcLimit(int configured, FlexiPlacementInfo info, Level level) {
        // RailX multiplies this value by three for its curve-length guard.
        return info.getMaterial() == PlatformContent.MATERIAL ? PlatformCurve.MAX_ARC_LENGTH / 3 : normalTrackLimit(configured);
    }

    @org.spongepowered.asm.mixin.Unique
    private static int normalTrackLimit(int configured) {
        var plan = com.lhwdev.minecraft.railx.RailXConfig.Server.Value.getBuildTrak();
        return plan.getEnabled().get() ? Math.max(configured, plan.getMaxPlacementLength().getAsInt()) : configured;
    }
    @Inject(method="resolveTrackEnd",at=@At("HEAD"),cancellable=true)
    private void platform$types(Level level,FlexiPlacementInfo.TrackPoint from,FlexiPlacementInfo.TrackPoint to,
                               BlockState state,ItemStack item,FlexiTrackPlacement.Parameter parameter,CallbackInfoReturnable<FlexiPlaceResult> cir) {
        boolean platform=item.getItem() instanceof PlatformItem;
        boolean start=level.getBlockState(from.getPos()).getBlock() instanceof PlatformBlock;
        boolean end=state.getBlock() instanceof PlatformBlock;
        if((platform||start||end)&&!(platform&&start&&end))
            cir.setReturnValue(FlexiTrackPlacement.INSTANCE.PlaceError("站台只能连接站台节点"));
    }
    @Inject(method="prepareConnect",at=@At("HEAD"),cancellable=true)
    private void platform$validate(FlexiPlacementInfo info,Level level,Player player,CallbackInfoReturnable<FlexiPlaceResult> cir) {
        if(info.getMaterial()!=PlatformContent.MATERIAL)return;
        String error=PlatformPlacement.validate(info,level,player,false);
        if(error!=null)cir.setReturnValue(info.placeError(error));
    }
    @Inject(method="connect",at=@At("HEAD"),cancellable=true)
    private void platform$commit(FlexiPlacementInfo info,Level level,Player player,CallbackInfoReturnable<FlexiPlaceResult> cir) {
        if(info.getMaterial()!=PlatformContent.MATERIAL)return;
        String error=PlatformPlacement.validate(info,level,player,true);
        if(error!=null)cir.setReturnValue(info.placeError(error));
    }
}
