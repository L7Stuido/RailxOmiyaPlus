package com.omiyaplus.railx.mixin.lod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.omiyaplus.railx.lod.CopycatLodMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge", remap = false)
public abstract class DistantHorizonsChunkMixin {
    // Both overloads, including DH's last-state guess optimization, must see the material.
    @WrapOperation(method = {
        "getBlockState(III)Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;",
        "getBlockState(IIILcom/seibel/distanthorizons/core/wrapperInterfaces/misc/IMutableBlockPosWrapper;Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;)Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;"
    }, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"), require = 2)
    private BlockState omiya$appearance(ChunkAccess chunk, BlockPos pos, Operation<BlockState> original) {
        return CopycatLodMaterials.resolve(chunk, pos, original.call(chunk, pos));
    }
}
