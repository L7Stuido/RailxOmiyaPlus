package com.omiyaplus.railx.lod;

import com.mojang.logging.LogUtils;
import com.omiyaplus.railx.RailxOmiyaPlus;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/** Batches BE-only changes which DH's normal block-state updates can miss. */
@EventBusSubscriber(modid = RailxOmiyaPlus.MOD_ID)
public final class CopycatLodRefresh {
    private record Pending(WeakReference<LevelChunk> chunk, long readyAt) {}
    private static final Map<Level, LinkedHashMap<Long, Pending>> PENDING = new WeakHashMap<>();
    private static Boolean enabled;
    private CopycatLodRefresh() {}

    private static boolean enabled() {
        if (enabled == null) enabled = ModList.get().isLoaded("distanthorizons");
        return enabled;
    }

    public static void changed(LevelChunk chunk) {
        synchronized (PENDING) {
            var queue = PENDING.computeIfAbsent(chunk.getLevel(), ignored -> new LinkedHashMap<>());
            long key = chunk.getPos().toLong();
            // Keep the first deadline so a roller painting continuously cannot starve updates.
            queue.compute(key, (ignored, old) -> new Pending(new WeakReference<>(chunk),
                old == null ? chunk.getLevel().getGameTime() + 40 : old.readyAt()));
        }
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event) {
        if (!enabled() || !ModList.get().isLoaded("copycats") || !(event.getChunk() instanceof LevelChunk chunk)) return;
        // Sparse BE iteration only on chunk load. Initial packet NBT may arrive after setBlockEntity.
        for (var entity : chunk.getBlockEntities().values()) CopycatLodMaterials.publish(chunk, entity);
    }

    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event) {
        synchronized (PENDING) {
            var queue = PENDING.get(event.getLevel());
            if (queue != null) queue.remove(event.getChunk().getPos().toLong());
        }
    }

    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        synchronized (PENDING) { PENDING.remove(event.getLevel()); }
    }

    @SubscribeEvent public static void tick(LevelTickEvent.Post event) {
        Level level = event.getLevel();
        if (!enabled() || level.getGameTime() % 20 != 0) return;
        synchronized (PENDING) {
            var queue = PENDING.get(level);
            if (queue == null) return;
            int budget = 2;
            var retry = new ArrayList<Pending>();
            var iterator = queue.entrySet().iterator();
            while (iterator.hasNext() && budget > 0) {
                var pending = iterator.next().getValue();
                var chunk = pending.chunk().get();
                if (chunk == null) { iterator.remove(); continue; }
                if (pending.readyAt() > level.getGameTime()) continue;
                budget--;
                iterator.remove();
                if (!Bridge.refresh(level, chunk)) retry.add(pending);
            }
            // A busy DH chunk must not block refresh of all chunks behind it.
            for (var pending : retry) {
                var chunk = pending.chunk().get();
                if (chunk != null) queue.putIfAbsent(chunk.getPos().toLong(), pending);
            }
            if (queue.isEmpty()) PENDING.remove(level);
        }
    }

    /** Resolve optional DH symbols once; never reflect per block or retain a world wrapper. */
    private static final class Bridge {
        private static Method wrapLevel, busy, apply;
        private static Constructor<?> wrapChunk;
        private static Object api;
        private static boolean initialized, failed;

        static boolean refresh(Level level, LevelChunk chunk) {
            if (failed) return true;
            try {
                if (!initialized) {
                    Class<?> levelType = Class.forName("com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper");
                    Class<?> chunkType = Class.forName("com.seibel.distanthorizons.core.wrapperInterfaces.chunk.IChunkWrapper");
                    Class<?> shared = Class.forName("com.seibel.distanthorizons.core.api.internal.SharedApi");
                    wrapLevel = Class.forName("com.seibel.distanthorizons.common.util.ProxyUtil_neoforge")
                        .getMethod("getLevelWrapper", LevelAccessor.class);
                    wrapChunk = Class.forName("com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper_neoforge")
                        .getConstructor(ChunkAccess.class, levelType);
                    busy = shared.getMethod("isChunkAtChunkPosAlreadyUpdating", levelType, int.class, int.class);
                    apply = shared.getMethod("applyChunkUpdate", chunkType, levelType, boolean.class);
                    api = shared.getField("INSTANCE").get(null);
                    initialized = true;
                }
                Object wrapped = wrapLevel.invoke(null, level);
                if (wrapped == null || (boolean)busy.invoke(null, wrapped, chunk.getPos().x, chunk.getPos().z)) return false;
                apply.invoke(api, wrapChunk.newInstance(chunk, wrapped), wrapped, true);
                return true;
            } catch (ReflectiveOperationException | LinkageError failure) {
                failed = true;
                LogUtils.getLogger().warn("OmiyaPlus: DH material refresh unavailable; normal chunk sampling remains enabled", failure);
                return true;
            }
        }
    }
}
