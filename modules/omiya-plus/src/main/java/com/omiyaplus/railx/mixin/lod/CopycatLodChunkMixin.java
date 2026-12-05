package com.omiyaplus.railx.mixin.lod;

import com.omiyaplus.railx.lod.CopycatLodChunk;
import com.omiyaplus.railx.lod.CopycatLodMaterials;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

@Mixin(ChunkAccess.class)
public abstract class CopycatLodChunkMixin implements CopycatLodChunk {
    @Unique private final ConcurrentHashMap<Long, Material> omiya$lodMaterials = new ConcurrentHashMap<>();
    @Override public Material omiya$lodMaterial(long position) { return omiya$lodMaterials.get(position); }
    @Override public boolean omiya$setLodMaterial(long position, Material material) {
        Material old = material == null ? omiya$lodMaterials.remove(position) : omiya$lodMaterials.put(position, material);
        return !Objects.equals(old, material);
    }
    @Inject(method = "setBlockEntityNbt", at = @At("TAIL"))
    private void omiya$readMaterial(CompoundTag tag, CallbackInfo ci) {
        CopycatLodMaterials.publishNbt((ChunkAccess)(Object)this, tag);
    }
}
