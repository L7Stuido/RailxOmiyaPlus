package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.advancedRoller.AdvancedRollerBlockEntity;
import com.omiyaplus.railx.copycat.CopycatMaterialAccess;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AdvancedRollerBlockEntity.class)
public abstract class AdvancedRollerBlockEntityMixin implements CopycatMaterialAccess {
	@Unique
	private ItemStack railxOmiyaPlus$copycatMaterial = ItemStack.EMPTY;

	@Override
	public ItemStack railxOmiyaPlus$getCopycatMaterial() {
		return railxOmiyaPlus$copycatMaterial;
	}

	@Override
	public void railxOmiyaPlus$setCopycatMaterial(ItemStack material) {
		railxOmiyaPlus$copycatMaterial = material.isEmpty() ? ItemStack.EMPTY : material.copyWithCount(1);
	}

}
