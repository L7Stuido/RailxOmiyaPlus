package com.omiyaplus.railx.mixin.platform;

import com.google.common.collect.Iterables;
import com.omiyaplus.railx.platform.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Includes distant curve middles in movement/noCollision without fake block occupancy. */
@Mixin(CollisionGetter.class)
public interface PlatformCollisionMixin {
    @Inject(method="getBlockCollisions",at=@At("RETURN"),cancellable=true)
    private void omiya$platforms(Entity entity,AABB box,CallbackInfoReturnable<Iterable<VoxelShape>> cir){
        if(!((Object)this instanceof Level level))return;
        PlatformIndex index=level instanceof ServerLevel server?PlatformData.get(server).index:PlatformClientState.get(level.dimension().location().toString());
        java.util.List<VoxelShape> extra=new java.util.ArrayList<>();
        if(index!=null&&!index.isEmpty())extra.addAll(index.collisions(box));
        if(level instanceof ServerLevel stationLevel)PlatformData.get(stationLevel).stations.collisions(box,extra);
        else if(index!=null)PlatformClientState.stations.collisions(box,extra);
        if(level instanceof ServerLevel deckLevel)PlatformData.get(deckLevel).decks.collisions(box,extra);
        else if(index!=null)PlatformClientState.decks.collisions(box,extra);
        var doors=level instanceof ServerLevel server?com.omiyaplus.railx.platform.door.DoorData.get(server).index
            :com.omiyaplus.railx.platform.door.DoorClientState.index;
        extra.addAll(doors.collisions(box));
        com.omiyaplus.railx.board.FixtureCollisions.collect(level,box,extra);
        if(!extra.isEmpty())cir.setReturnValue(Iterables.concat(cir.getReturnValue(),extra));
    }
}
