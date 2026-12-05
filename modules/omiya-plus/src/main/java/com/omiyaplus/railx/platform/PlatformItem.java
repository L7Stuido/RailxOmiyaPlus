package com.omiyaplus.railx.platform;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.placement.FinePlacement;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.List;

/** Native selection component, Ctrl packets, costs and placement preview. */
public final class PlatformItem extends TrackBlockItem {
    public PlatformItem(Block block,Properties properties){super(block,properties);}
    @Override protected boolean placeBlock(BlockPlaceContext context,BlockState state) {
        boolean placed=super.placeBlock(context,state);
        if(placed&&context.getPlayer()!=null&&context.getLevel().getBlockEntity(context.getClickedPos()) instanceof PlatformBlockEntity be) {
            var direction=FlexiTrackPlacement.INSTANCE.isFlexible(context.getLevel(),context.getItemInHand())
                ?FinePlacement.direction(context.getPlayer())
                // KnownCreate is a placement-only adapter whose write() deliberately throws.
                // Permanent platform nodes must store the underlying serializable direction.
                :FlexiDirection.KnownCreate.Companion.roundFrom(context.getPlayer().getLookAngle()).getKnown();
            be.updateState(new FlexiState(new FlexiShape.Single(direction),null));
        }
        return placed;
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
        lines.add(Component.translatable("railxomiyaplus.platform.help"));
    }
}
