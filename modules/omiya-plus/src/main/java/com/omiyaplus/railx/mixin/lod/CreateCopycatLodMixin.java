package com.omiyaplus.railx.mixin.lod;

import com.omiyaplus.railx.lod.CopycatLodMaterials;
import com.simibubi.create.content.decoration.copycat.CopycatBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native Create panels retain their own update/read methods even with Copycats installed. */
@Mixin(value = CopycatBlockEntity.class, remap = false)
public abstract class CreateCopycatLodMixin {
    @Inject(method = {"setMaterial", "read", "transform"}, at = @At("RETURN"))
    private void omiya$nativeMaterialChanged(CallbackInfo ci) {
        CopycatLodMaterials.publish((BlockEntity)(Object)this);
    }
}
