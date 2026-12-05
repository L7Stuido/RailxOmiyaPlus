package com.omiyaplus.railx.mixin.lod;

import com.omiyaplus.railx.lod.CopycatLodMaterials;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.copycatsplus.copycats.utility.BlockEntityUtils", remap = false)
public abstract class CopycatLodRedrawMixin {
    @Inject(method = "redraw", at = @At("HEAD"))
    private static void omiya$materialChanged(BlockEntity entity, CallbackInfo ci) {
        CopycatLodMaterials.publish(entity);
    }
}
