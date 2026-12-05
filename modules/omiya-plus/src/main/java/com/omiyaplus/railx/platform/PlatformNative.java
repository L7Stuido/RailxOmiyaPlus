package com.omiyaplus.railx.platform;

import com.simibubi.create.content.trains.track.BezierConnection;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Adapts RailX's authoritative connections to the durable render/collision cache. */
public final class PlatformNative {
    public static UUID id(BlockPos a,BlockPos b) {
        long first=a.asLong(),second=b.asLong();
        return UUID.nameUUIDFromBytes(("platform:"+Math.min(first,second)+":"+Math.max(first,second)).getBytes(StandardCharsets.UTF_8));
    }
    public static PlatformCurve snapshot(BezierConnection connection,int style) {
        var bc=connection.isPrimary()?connection:connection.secondary();
        Vec3 a=bc.starts.getFirst(),b=bc.starts.getSecond();double h=bc.getHandleLength();
        return new PlatformCurve(id(bc.bePositions.getFirst(),bc.bePositions.getSecond()),bc.bePositions.getFirst(),bc.bePositions.getSecond(),
            Direction.SOUTH,Direction.SOUTH,style,0,a,a.add(bc.axes.getFirst().scale(h)),b.add(bc.axes.getSecond().scale(h)),b,bc.normals.getFirst(),bc.normals.getSecond());
    }
    public static void refresh(ServerLevel level,PlatformBlockEntity be) {
        var data=PlatformData.get(level);long before=data.revision();
        for(var c:be.getConnections().values()) {
            if(c.getMaterial()!=PlatformContent.MATERIAL)continue;
            var bc=c.isPrimary()?c:c.secondary();
            var previous=data.index.geometry(id(bc.bePositions.getFirst(),bc.bePositions.getSecond()));
            int style=previous==null?0:previous.curve.style();
            BlockPos start=bc.bePositions.getFirst();
            if(level.hasChunkAt(start)&&level.getBlockEntity(start) instanceof PlatformBlockEntity owner) {
                style=owner.getBlockState().getValue(PlatformBlock.STYLE)^(owner.axis().dot(bc.axes.getFirst())<0?1:0);
            }
            BlockPos end=bc.bePositions.getSecond();
            if(level.hasChunkAt(end)&&level.getBlockEntity(end) instanceof PlatformBlockEntity other&&other.getConnections().size()<=1) {
                int endStyle=style^(other.axis().dot(bc.axes.getSecond().scale(-1))<0?1:0);
                if(other.getBlockState().getValue(PlatformBlock.STYLE)!=endStyle) {
                    level.setBlock(end,other.getBlockState().setValue(PlatformBlock.STYLE,endStyle),3);
                    level.scheduleTick(end,PlatformContent.EDGE.get(),1);
                }
            }
            try {
                data.put(snapshot(bc,style));
            } catch(IllegalArgumentException invalidEdit) {
                // A wrench can create a folded/degenerate curve after placement validation.
                // Never let an invalid edit crash the BE tick; keep the last valid deck.
                if(level.getGameTime()%20==0)for(var player:level.players())if(player.blockPosition().distSqr(be.getBlockPos())<256)
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal("站台连接曲率无效，请调回有效朝向；暂时保留上一次站台外观"),true);
            }
        }
        if(before!=data.revision())PlatformServer.dirty(level);
    }
}
