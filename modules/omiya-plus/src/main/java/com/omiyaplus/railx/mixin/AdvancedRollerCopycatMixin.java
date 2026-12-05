package com.omiyaplus.railx.mixin;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlock;
import com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity;
import com.lhwdev.minecraft.railx.advancedRoller.AdvancedRollerMovementBehavior;
import com.omiyaplus.railx.copycat.CopycatMaterialHandler;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Isolated so the roller's track protection also loads without optional Copycats. */
@Mixin(AdvancedRollerMovementBehavior.class)
public abstract class AdvancedRollerCopycatMixin {
	@Inject(method = "tryFill0", at = @At("TAIL"))
	private void railxOmiyaPlus$applyCopycatMaterial(
		MovementContext context,
		BlockPos targetPos,
		BlockState toPlace,
		int height,
		CallbackInfoReturnable<?> cir
	) {
		if (!(cir.getReturnValue() instanceof Enum<?> result) || !"SUCCESS".equals(result.name())
			|| !(toPlace.getBlock() instanceof ICopycatBlock)) {
			return;
		}

		CompoundTag materialTag = context.blockEntityData.getCompound(CopycatMaterialHandler.MATERIAL_NBT_KEY);
		if (materialTag.isEmpty()) {
			return;
		}

		ItemStack materialStack = ItemStack.parseOptional(
			context.world.registryAccess(),
			materialTag
		);
		if (!(materialStack.getItem() instanceof BlockItem materialItem)) {
			return;
		}

		var filter = ((AdvancedRollerMovementBehavior) (Object) this).filterStack(context);
        var nativeMaterial = com.lhwdev.minecraft.railx.advancedRoller.CopycatItemStack.Companion.parse(context.world, filter);
        if (nativeMaterial != null && nativeMaterial.getMaterials().stream().anyMatch(m -> !m.isEmpty())) return;
        BlockEntity blockEntity = context.world.getBlockEntity(targetPos);
		if (blockEntity instanceof ICopycatBlockEntity copycatBlockEntity) {
			// Copycats maps these setters to the default part of a multipart block, as in .32.
			// Copycats validates the saved material against its consumed item when a chunk loads.
			// Store both values or the material is intentionally reset to Copycat Base on reload.
			copycatBlockEntity.setConsumedItem(materialStack);
			copycatBlockEntity.setMaterial(materialItem.getBlock().defaultBlockState());
			copycatBlockEntity.notifyUpdate();
		}
	}
}
