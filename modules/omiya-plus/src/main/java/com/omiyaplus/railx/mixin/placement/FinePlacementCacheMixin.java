package com.omiyaplus.railx.mixin.placement;

import com.omiyaplus.railx.placement.*;
import java.util.LinkedList;
import org.spongepowered.asm.mixin.*;

@Mixin(targets = "com.lhwdev.minecraft.railx.flexiTrack.PlacementCache")
public abstract class FinePlacementCacheMixin implements FinePlacementCache {
    @Shadow @Final private LinkedList<?> caches;
    @Unique private final PlacementCacheContext railxOmiyaPlus$context = new PlacementCacheContext();

    @Override public void railxOmiyaPlus$prepare(int key, Object level) {
        if (railxOmiyaPlus$context.change(key, level)) caches.clear();
    }
}
