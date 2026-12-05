package com.omiyaplus.railx.platform;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.*;

/** DH palette material only; never placed in the world or added to the creative menu. */
public final class PlatformLodBlock extends Block {
    public PlatformLodBlock(Properties properties){super(properties);registerDefaultState(defaultBlockState().setValue(PlatformBlock.STYLE,0));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(PlatformBlock.STYLE);}
}
