package com.omiyaplus.railx.mixin;



import com.simibubi.create.AllTags;
import com.simibubi.create.content.trains.track.FakeTrackBlock;
import com.simibubi.create.content.trains.track.FakeTrackBlockEntity;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.lhwdev.minecraft.railx.advancedRoller.AdvancedRollerMovementBehavior;




import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(AdvancedRollerMovementBehavior.class)
public abstract class AdvancedRollerMovementBehaviorMixin {
	/**
	 * RailX's flexible track deliberately exposes an empty collision shape. The roller's
	 * paving code treats an empty shape as replaceable, so a height sample that lands on a
	 * node can otherwise replace the node with the paving material.
	 */
	@Inject(method = "tryFill0", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$protectTrackNodes(
		MovementContext context,
		BlockPos targetPos,
		BlockState toPlace,
		int height,
		CallbackInfoReturnable<AdvancedRollerMovementBehavior.PaveResult> cir
	) {
		BlockState existing = context.world.getBlockState(targetPos);
		if (railxOmiyaPlus$isTrackNode(context.world, targetPos, existing)
			&& !railxOmiyaPlus$isTrackState(toPlace)) {
			// Track replacement mode uses a track state as its material and remains allowed.
			cir.setReturnValue(AdvancedRollerMovementBehavior.PaveResult.PASS);
		}
	}

	/** Covers custom/fake nodes which are not present in Create's TRACKS tag. */
	@Inject(method = "getPositionsToBreak", at = @At("RETURN"), cancellable = true)
	private void railxOmiyaPlus$filterTrackNodes(
		MovementContext context,
		BlockPos visitedPos,
		CallbackInfoReturnable<List<BlockPos>> cir
	) {
		List<BlockPos> positions = cir.getReturnValue();
		if (positions == null || positions.isEmpty()) return;

		List<BlockPos> filtered = new ArrayList<>(positions.size());
		for (BlockPos position : positions) {
			if (railxOmiyaPlus$isTrackNode(
				context.world,
				position,
				context.world.getBlockState(position)
			)) continue;

			filtered.add(position);
		}

		if (filtered.size() != positions.size()) cir.setReturnValue(filtered);
	}

	private static boolean railxOmiyaPlus$isTrackNode(Level level, BlockPos pos, BlockState state) {
		if (railxOmiyaPlus$isTrackState(state)) return true;

		BlockEntity blockEntity = level.getBlockEntity(pos);
		return blockEntity instanceof TrackBlockEntity || blockEntity instanceof FakeTrackBlockEntity;
	}

	private static boolean railxOmiyaPlus$isTrackState(BlockState state) {
		return state.getBlock() instanceof ITrackBlock
			|| state.getBlock() instanceof FakeTrackBlock
			|| AllTags.AllBlockTags.TRACKS.matches(state);
	}

}
