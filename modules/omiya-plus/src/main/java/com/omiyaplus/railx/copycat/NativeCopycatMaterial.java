package com.omiyaplus.railx.copycat;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

final class NativeCopycatMaterial {
    static boolean isCopycat(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ICopycatBlock;
    }
    private NativeCopycatMaterial() {}
}
