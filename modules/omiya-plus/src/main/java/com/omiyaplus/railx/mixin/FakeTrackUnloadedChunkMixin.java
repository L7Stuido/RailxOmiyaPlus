package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.common.fakeTracks.FakeTrackStateImpl;
import com.lhwdev.minecraft.railx.common.fakeTracks.MiddleOnlyFakeTrackState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Prevents RailX fake-track maintenance from synchronously loading chunks on the server thread.
 *
 * <p>RailX rasterizes every block touched by a flexible connection. Removing a long connection
 * can therefore call {@link Level#getBlockState(BlockPos)} for a chunk that is not loaded. The
 * server chunk cache may wait for that chunk synchronously, which eventually trips the watchdog.
 * This compatibility mixin protects installations that use an unpatched RailX jar.</p>
 */
@Mixin({MiddleOnlyFakeTrackState.class, FakeTrackStateImpl.class})
public abstract class FakeTrackUnloadedChunkMixin {
	@Redirect(
		method = "placeFakeTracks",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
		)
	)
	private BlockState railxOmiyaPlus$skipUnloadedChunk(Level level, BlockPos pos) {
		int chunkX = SectionPos.blockToSectionCoord(pos.getX());
		int chunkZ = SectionPos.blockToSectionCoord(pos.getZ());
		if(level.hasChunk(chunkX, chunkZ)) return level.getBlockState(pos);

		// A lava state makes RailX's placement path return before any world access. The removal
		// path also ignores it because it is neither a fake track nor a RailX middle track.
		return Blocks.LAVA.defaultBlockState();
	}

	@ModifyConstant(
		method = "isAllChunksLoaded",
		constant = @Constant(intValue = 8),
		require = 0
	)
	private int railxOmiyaPlus$checkEveryRasterizedPosition(int originalStep) {
		return 1;
	}
}
