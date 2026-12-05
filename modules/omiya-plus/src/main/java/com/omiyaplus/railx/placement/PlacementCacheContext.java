package com.omiyaplus.railx.placement;

import java.lang.ref.WeakReference;

public final class PlacementCacheContext {
    private WeakReference<Object> level = new WeakReference<>(null);
    private int key = -1;

    public boolean change(int newKey, Object newLevel) {
        if (key == newKey && level.get() == newLevel) return false;
        key = newKey;
        level = new WeakReference<>(newLevel);
        return true;
    }
}
