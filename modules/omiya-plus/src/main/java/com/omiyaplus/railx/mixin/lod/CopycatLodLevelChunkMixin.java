package com.omiyaplus.railx.mixin.lod;

import com.omiyaplus.railx.lod.CopycatLodMaterials;
import com.copycatsplus.copycats.foundation.copycat.ICopycatBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public abstract class CopycatLodLevelChunkMixin {
    @Inject(method = "setBlockEntity", at = @At("TAIL"))
    private void omiya$loaded(BlockEntity entity, CallbackInfo ci) {
        CopycatLodMaterials.publish((LevelChunk)(Object)this, entity);
    }
    @Inject(method = "removeBlockEntity", at = @At("TAIL"))
    private void omiya$removed(BlockPos pos, CallbackInfo ci) {
        CopycatLodMaterials.remove((LevelChunk)(Object)this, pos);
    }
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void omiya$shapeChanged(BlockPos pos, BlockState state, boolean moving, CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() == null || !(state.getBlock() instanceof ICopycatBlock)) return;
        var chunk = (LevelChunk)(Object)this;
        // Existing BE only: rotating a panel or adding a board face preserves its material.
        var entity = chunk.getBlockEntities().get(pos);
        if (entity != null) CopycatLodMaterials.publish(chunk, entity);
    }
}
