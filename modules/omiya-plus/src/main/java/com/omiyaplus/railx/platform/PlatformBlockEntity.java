package com.omiyaplus.railx.platform;

import com.lhwdev.minecraft.railx.flexiTrack.*;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PlatformBlockEntity extends FlexiTrackBlockEntity {
    private FlexiState collisionState;
    private Vec3 collisionOffset;
    private VoxelShape collision;
    public PlatformBlockEntity(BlockPos pos,BlockState state) { super(PlatformContent.BLOCK_ENTITY.get(),pos,state); }
    public Vec3 axis() {
        return getState().isEmpty()?Vec3.atLowerCornerOf(getBlockState().getValue(PlatformBlock.FACING).getNormal()):getShape().getAxis1().getTangent();
    }
    @Override public void onLoad() {
        if(getState().isEmpty())updateState(new FlexiState(new FlexiShape.Single(new FlexiDirection.FlatImpl(axis())),null));
        super.onLoad();
        refreshPlatform();
    }
    @Override public void notifyUpdate() {
        super.notifyUpdate();refreshPlatform();
    }
    private void refreshPlatform() {
        if(level instanceof ServerLevel server&&!isRemoved())PlatformNative.refresh(server,this);
        com.omiyaplus.railx.lod.PlatformLod.node(this);
    }
    @Override protected void read(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider registries,boolean clientPacket){
        super.read(tag,registries,clientPacket);
        if(clientPacket)com.omiyaplus.railx.lod.PlatformLod.node(this);
    }
    @Override public void removeConnection(BlockPos target) {
        // FlexiTrackBlockEntity's super sends RemoveBlockEntityPacket even for permanent nodes.
        // Keep this BE and its angle controls when the last connection disappears.
        getConnections().remove(target);notifyUpdate();
        if(level instanceof ServerLevel server) {
            PlatformData.get(server).remove(PlatformNative.id(getBlockPos(),target));
            PlatformServer.dirty(server);
        }
    }
    @Override public void manageFakeTracksAlong(BezierConnection connection,boolean remove) {
        // The full deck collision is indexed independently of chunk residency.
    }
    public VoxelShape deckShape() {
        Vec3 offset=FlexiTrackOffset.visual(this);
        if(collision==null||collisionState!=getState()||!offset.equals(collisionOffset)) {
            collision=PlatformNodeShape.create(axis(),getState().isEmpty()?new Vec3(0,1,0):getShape().getNormal(),offset);
            collisionState=getState();collisionOffset=offset;
        }
        return collision;
    }
}
