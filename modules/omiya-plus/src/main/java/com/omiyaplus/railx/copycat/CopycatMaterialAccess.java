package com.omiyaplus.railx.copycat;

import net.minecraft.world.item.ItemStack;

/** Stores the material selected for an Advanced Mechanical Roller. */
public interface CopycatMaterialAccess {
	ItemStack railxOmiyaPlus$getCopycatMaterial();

	void railxOmiyaPlus$setCopycatMaterial(ItemStack material);
}
