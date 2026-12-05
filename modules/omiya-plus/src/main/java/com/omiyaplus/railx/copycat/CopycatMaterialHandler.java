package com.omiyaplus.railx.copycat;

import com.lhwdev.minecraft.railx.advancedRoller.AdvancedRollerBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Handles selecting the material used by Copycat Layers paved by a roller. */
@EventBusSubscriber(modid = "railxomiyaplus")
public final class CopycatMaterialHandler {
	public static final String MATERIAL_NBT_KEY = "RailxOmiyaPlusCopycatMaterial";

	private CopycatMaterialHandler() {}

	@SubscribeEvent
	public static void onRightClickRoller(PlayerInteractEvent.RightClickBlock event) {
		if (event.getHand() != InteractionHand.MAIN_HAND) {
			return;
		}

		var blockEntity = event.getLevel().getBlockEntity(event.getPos());
		if (!(blockEntity instanceof AdvancedRollerBlockEntity)
			|| !(blockEntity instanceof CopycatMaterialAccess access)) {
			return;
		}

		// Let build18 edit the actual filter for single- and multi-material Copycats.
        var roller = (AdvancedRollerBlockEntity) blockEntity;
        var filtering = roller.getBehaviour(com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour.TYPE);
        ItemStack filter = filtering == null ? ItemStack.EMPTY : filtering.getFilter();
        if (filtering != null && filtering.testHit(event.getHitVec().getLocation())) return;
        if (net.neoforged.fml.ModList.get().isLoaded("copycats") && NativeCopycatMaterial.isCopycat(filter)) return;

        ItemStack held = event.getItemStack();
		if (!isUsableMaterial(held)) {
			return;
		}

		// This interaction belongs to the addon, so prevent Create's roller interaction
		// from trying to place the held block beside the roller.
		event.setUseBlock(TriState.FALSE);
		event.setUseItem(TriState.FALSE);

		if (event.getSide() != LogicalSide.SERVER) {
			return;
		}

		ItemStack material = held.copyWithCount(1);
		access.railxOmiyaPlus$setCopycatMaterial(material);
		blockEntity.setChanged();

		event.getEntity().displayClientMessage(
			Component.literal("已应用：")
				.append(material.getHoverName())
				.append(Component.literal("的贴图给伪装板")),
			true
		);
	}

	private static boolean isUsableMaterial(ItemStack stack) {
		if (!(stack.getItem() instanceof BlockItem blockItem)) {
			return false;
		}

		Block block = blockItem.getBlock();
		return block.defaultBlockState().isAir() == false && !(block instanceof EntityBlock);
	}
}
