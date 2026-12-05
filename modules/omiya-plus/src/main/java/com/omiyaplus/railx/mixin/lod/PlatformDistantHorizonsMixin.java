package com.omiyaplus.railx.mixin.lod;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.omiyaplus.railx.lod.*;
import com.omiyaplus.railx.platform.PlatformBlock;
import com.simibubi.create.content.trains.track.FakeTrackBlock;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Pseudo
@Mixin(targets="com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge",remap=false)
public abstract class PlatformDistantHorizonsMixin {
    @Shadow @Final private ChunkAccess chunk;
    @Unique private PlatformLodIndex.Snapshot omiya$platform=PlatformLodIndex.Snapshot.EMPTY;
    @Unique private PlatformLodIndex.Snapshot omiya$track=PlatformLodIndex.Snapshot.EMPTY;
    @Inject(method="<init>",at=@At("RETURN"))
    private void omiya$snapshot(CallbackInfo ci){omiya$platform=PlatformLod.snapshot(chunk);omiya$track=PlatformLod.trackSnapshot(chunk);}
    @WrapOperation(method={
        "getBlockState(III)Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;",
        "getBlockState(IIILcom/seibel/distanthorizons/core/wrapperInterfaces/misc/IMutableBlockPosWrapper;Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;)Lcom/seibel/distanthorizons/core/wrapperInterfaces/block/IBlockStateWrapper;"
    },at=@At(value="INVOKE",target="Lnet/minecraft/world/level/chunk/ChunkAccess;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"),require=2)
    private BlockState omiya$deck(ChunkAccess source,BlockPos pos,Operation<BlockState> original){
        var state=original.call(source,pos);
        var deck=omiya$platform.at(source.getPos().getMinBlockX()+(pos.getX()&15),pos.getY(),source.getPos().getMinBlockZ()+(pos.getZ()&15));
        if(deck!=null)return deck;
        if(state.getBlock() instanceof PlatformBlock){
            long absolute=BlockPos.asLong(source.getPos().getMinBlockX()+(pos.getX()&15),pos.getY(),source.getPos().getMinBlockZ()+(pos.getZ()&15));
            return omiya$platform.nodes().contains(absolute)?net.minecraft.world.level.block.Blocks.AIR.defaultBlockState():PlatformLod.material(state.getValue(PlatformBlock.STYLE));
        }
        if(state.isAir() || state.getBlock() instanceof ITrackBlock || state.getBlock() instanceof FakeTrackBlock) {
            var rail=omiya$track.at(source.getPos().getMinBlockX()+(pos.getX()&15),pos.getY(),source.getPos().getMinBlockZ()+(pos.getZ()&15));
            if(rail!=null)return rail;
        }
        return state;
    }
    @Inject(method="getMinNonEmptyHeight",at=@At("RETURN"),cancellable=true)
    private void omiya$minimum(CallbackInfoReturnable<Integer> cir){cir.setReturnValue(Math.min(cir.getReturnValue(),Math.min(omiya$track.minY(),omiya$platform.minY())));}
    @Inject(method="getMaxNonEmptyHeight",at=@At("RETURN"),cancellable=true)
    private void omiya$maximum(CallbackInfoReturnable<Integer> cir){cir.setReturnValue(Math.max(cir.getReturnValue(),Math.max(omiya$track.maxY(),omiya$platform.maxY())));}
    @Inject(method={"getSolidHeightMapValue","getLightBlockingHeightMapValue"},at=@At("RETURN"),cancellable=true,require=2)
    private void omiya$column(int x,int z,CallbackInfoReturnable<Integer> cir){cir.setReturnValue(Math.max(cir.getReturnValue(),Math.max(omiya$track.top(x,z),omiya$platform.top(x,z))));}
}
