package com.omiyaplus.railx.mixin.placement;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiDirection;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiDirectionScrollBehavior;
import com.omiyaplus.railx.placement.FineHeading;
import com.omiyaplus.railx.platform.PlatformBlockEntity;
import com.omiyaplus.railx.platform.PlatformRotation;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Both ends decode RailX's existing slider packet with the same half-step. */
@Mixin(FlexiDirectionScrollBehavior.class)
public abstract class FineDirectionScrollMixin {
    @Shadow public abstract FlexiDirection getAxis();
    @Inject(method="applyRotation",at=@At("HEAD"),cancellable=true)
    private void omiya$platformDirection(Player player,double heading,CallbackInfoReturnable<Boolean> ci){
        if(((ScrollValueBehaviour)(Object)this).blockEntity instanceof PlatformBlockEntity platform)
            ci.setReturnValue(PlatformRotation.direction(platform,heading));
    }
    @Inject(method="getNormalStep",at=@At("HEAD"),cancellable=true)
    private void omiya$step(CallbackInfoReturnable<Double> ci){ci.setReturnValue(FineHeading.STEP);}
    @Inject(method="getValue",at=@At("HEAD"),cancellable=true)
    private void omiya$value(Player player,CallbackInfoReturnable<Double> ci){ci.setReturnValue(FineHeading.unsigned(FineHeading.angle(getAxis().getTangent())));}
    @Inject(method="formatRotation",at=@At("HEAD"),cancellable=true)
    private void omiya$label(double angle,boolean precise,CallbackInfoReturnable<String> ci){
        String label=FineHeading.label(angle);if(label!=null)ci.setReturnValue(label);
    }
    @Inject(method="formatValue",at=@At("HEAD"),cancellable=true)
    private void omiya$current(CallbackInfoReturnable<String> ci){
        String label=FineHeading.label(FineHeading.angle(getAxis().getTangent()));if(label!=null)ci.setReturnValue(label);
    }
}
