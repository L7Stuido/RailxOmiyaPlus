package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.advancedRoller.AdvancedRollerBlockEntity;
import com.omiyaplus.railx.copycat.CopycatMaterialAccess;
import com.omiyaplus.railx.copycat.CopycatMaterialHandler;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds material persistence only to RailX's Advanced Mechanical Roller. */
@Mixin(SmartBlockEntity.class)
public abstract class SmartBlockEntityCopycatMaterialPersistenceMixin {
	@Inject(method = "write", at = @At("TAIL"))
	private void railxOmiyaPlus$writeCopycatMaterial(
		CompoundTag tag,
		HolderLookup.Provider registries,
		boolean clientPacket,
		CallbackInfo ci
	) {
		if (!((Object) this instanceof AdvancedRollerBlockEntity)
			|| !((Object) this instanceof CopycatMaterialAccess access)) {
			return;
		}

		ItemStack material = access.railxOmiyaPlus$getCopycatMaterial();
		if (!material.isEmpty()) {
			tag.put(CopycatMaterialHandler.MATERIAL_NBT_KEY, material.save(registries));
		}
	}

	@Inject(method = "read", at = @At("TAIL"))
	private void railxOmiyaPlus$readCopycatMaterial(
		CompoundTag tag,
		HolderLookup.Provider registries,
		boolean clientPacket,
		CallbackInfo ci
	) {
		if (!((Object) this instanceof AdvancedRollerBlockEntity)
			|| !((Object) this instanceof CopycatMaterialAccess access)) {
			return;
		}

		access.railxOmiyaPlus$setCopycatMaterial(tag.contains(CopycatMaterialHandler.MATERIAL_NBT_KEY)
			? ItemStack.parseOptional(registries, tag.getCompound(CopycatMaterialHandler.MATERIAL_NBT_KEY))
			: ItemStack.EMPTY);
	}
}
