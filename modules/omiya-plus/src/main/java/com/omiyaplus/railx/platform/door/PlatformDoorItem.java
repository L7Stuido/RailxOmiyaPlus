package com.omiyaplus.railx.platform.door;

import com.omiyaplus.railx.platform.PlatformBlock;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.network.chat.Component;
import java.util.List;

/** Configuration tool: door geometry is indexed along curves, with no hidden carrier blocks. */
public final class PlatformDoorItem extends Item {
    public PlatformDoorItem(Properties properties) { super(properties); }
    @Override public InteractionResult useOn(UseOnContext context) {
        return context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof PlatformBlock
            ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
        lines.add(Component.translatable("railxomiyaplus.doors.help"));
    }
}

