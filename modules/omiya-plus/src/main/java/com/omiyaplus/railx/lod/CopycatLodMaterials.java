package com.omiyaplus.railx.lod;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlock;
import com.copycatsplus.copycats.foundation.copycat.ICopycatBlockEntity;
import com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlock;
import com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.TreeMap;
import java.util.WeakHashMap;

/** Called by optional mixins only when both Copycats and DH are installed. */
public final class CopycatLodMaterials {
    // Bound when the BE is installed. Avoid getChunk(false), which can still wait for a
    // server chunk future during NBT loading. Neither side of this index owns a chunk/BE.
    private static final Map<BlockEntity, WeakReference<ChunkAccess>> OWNERS = new WeakHashMap<>();
    private CopycatLodMaterials() {}
    private static final class Base {
        static final BlockState STATE = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create", "copycat_base")).defaultBlockState();
    }

    private static boolean usable(BlockState state) {
        return state != null && !state.isAir() && !(state.getBlock() instanceof ICopycatBlock);
    }

    /** DH stores one state per voxel; choose the most common painted, existing part.
     * Sorted part names make ties deterministic, including after an NBT reload. */
    private static BlockState representative(Map<String, BlockState> parts) {
        BlockState best = null;
        int bestCount = 0;
        for (var entry : parts.entrySet()) {
            BlockState candidate = entry.getValue();
            if (!usable(candidate) || candidate.is(Base.STATE.getBlock())) continue;
            int count = 0;
            for (var other : parts.entrySet()) if (other.getValue() == candidate) count++;
            if (count > bestCount) { best = candidate; bestCount = count; }
        }
        return best == null ? Base.STATE : best;
    }

    public static BlockState material(BlockEntity entity) {
        if (!(entity instanceof ICopycatBlockEntity copycat)) return null;
        if (copycat instanceof IMultiStateCopycatBlockEntity multi) {
            Map<String, BlockState> parts = new TreeMap<>();
            for (String part : multi.getMaterialItemStorage().getAllProperties())
                if (multi.getBlock().partExists(entity.getBlockState(), part)) {
                    var item = multi.getMaterialItemStorage().getMaterialItem(part);
                    if (item != null) parts.put(part, item.material());
                }
            return representative(parts);
        }
        BlockState material = copycat.getMaterial();
        return usable(material) ? material : Base.STATE;
    }

    /** Decode during chunk NBT ingestion, never from DH's per-voxel worker. */
    public static BlockState material(BlockState owner, CompoundTag tag) {
        if (!(owner.getBlock() instanceof ICopycatBlock)) return null;
        if (owner.getBlock() instanceof IMultiStateCopycatBlock multi) {
            Map<String, BlockState> parts = new TreeMap<>();
            CompoundTag data = tag.getCompound("material_data");
            for (String part : data.getAllKeys()) if (multi.partExists(owner, part))
                parts.put(part, NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),
                    data.getCompound(part).getCompound("material")));
            return representative(parts);
        }
        BlockState material = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Material"));
        return usable(material) ? material : Base.STATE;
    }

    public static void publish(ChunkAccess chunk, BlockEntity entity) {
        if (!(entity instanceof ICopycatBlockEntity) || entity.isRemoved()) return;
        BlockState owner = chunk.getBlockState(entity.getBlockPos());
        if (owner != entity.getBlockState()) return;
        synchronized (OWNERS) { OWNERS.put(entity, new WeakReference<>(chunk)); }
        store(chunk, entity.getBlockPos(), owner, material(entity));
    }

    public static void publish(BlockEntity entity) {
        if (!(entity instanceof ICopycatBlockEntity) || entity.getLevel() == null) return;
        ChunkAccess chunk;
        synchronized (OWNERS) {
            var reference = OWNERS.get(entity);
            chunk = reference == null ? null : reference.get();
        }
        if (chunk instanceof LevelChunk loaded && loaded.getLevel() == entity.getLevel()) publish(chunk, entity);
    }

    public static void publishNbt(ChunkAccess chunk, CompoundTag tag) {
        BlockPos pos = new BlockPos(tag.getInt("x"), tag.getInt("y"), tag.getInt("z"));
        BlockState owner = chunk.getBlockState(pos);
        if (owner.getBlock() instanceof ICopycatBlock) store(chunk, pos, owner, material(owner, tag));
    }

    private static void store(ChunkAccess chunk, BlockPos pos, BlockState owner, BlockState material) {
        if (chunk instanceof ImposterProtoChunk imposter) chunk = imposter.getWrapped();
        if (chunk instanceof CopycatLodChunk snapshots
            && snapshots.omiya$setLodMaterial(pos.asLong(), new CopycatLodChunk.Material(owner, material))
            && chunk instanceof LevelChunk loaded) CopycatLodRefresh.changed(loaded);
    }

    public static void remove(ChunkAccess chunk, BlockPos pos) {
        if (chunk instanceof CopycatLodChunk snapshots && snapshots.omiya$setLodMaterial(pos.asLong(), null)
            && chunk instanceof LevelChunk loaded) CopycatLodRefresh.changed(loaded);
    }

    /** Hot path: a type check and concurrent lookup, no world access, NBT, or reflection. */
    public static BlockState resolve(ChunkAccess chunk, BlockPos relative, BlockState original) {
        if (!(original.getBlock() instanceof ICopycatBlock)) return original;
        if (chunk instanceof ImposterProtoChunk imposter) chunk = imposter.getWrapped();
        long key = BlockPos.asLong(chunk.getPos().getMinBlockX() + (relative.getX() & 15),
            relative.getY(), chunk.getPos().getMinBlockZ() + (relative.getZ() & 15));
        if (chunk instanceof CopycatLodChunk snapshots) {
            var material = snapshots.omiya$lodMaterial(key);
            if (material != null && material.owner() == original) return material.appearance();
        }
        // Until BE data arrives use the real unpainted base, never Copycats' missing-model sprite.
        return Base.STATE;
    }
}
