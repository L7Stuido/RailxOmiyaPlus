package com.omiyaplus.railx.lod;

import net.minecraft.world.level.block.state.BlockState;

/** Per-chunk snapshots. No block entities or levels are retained by the reader. */
public interface CopycatLodChunk {
    record Material(BlockState owner, BlockState appearance) {}
    Material omiya$lodMaterial(long position);
    boolean omiya$setLodMaterial(long position, Material material);
}
