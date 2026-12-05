package com.omiyaplus.railx.platform;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiPlacementInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import java.util.*;

public final class PlatformPlacement {
    public static String validate(FlexiPlacementInfo info,Level level,Player player,boolean commit) {
        var a=info.getCurveFrom();var b=info.getCurveTo();
        if(a.getPos().distSqr(b.getPos())<4||a.getPos().distSqr(b.getPos())>PlatformCurve.MAX_DISTANCE*PlatformCurve.MAX_DISTANCE)
            return "站台节点间距需为 2–"+PlatformCurve.MAX_DISTANCE+" 米";
        if(!commit||level.isClientSide)return null;
        if(!(level instanceof ServerLevel server)||!player.mayBuild()||player.isSpectator())return "无法在此铺设站台";
        var data=PlatformData.get(server);
        if(data.curves().stream().anyMatch(c->!c.nativeCurve()&&c.connects(a.getPos(),b.getPos())))
            return "此处已有旧版站台连接；如需改线，请先拆除该连接的端点再重新铺设";
        if(data.curves().size()>=PlatformData.MAX_CURVES&&data.index.geometry(PlatformNative.id(a.getPos(),b.getPos()))==null)return "站台数量已达上限";
        if(!level.hasChunkAt(a.getPos())||!level.hasChunkAt(b.getPos()))return "站台端点区块未加载";
        if(!level.mayInteract(player,a.getPos())||!level.mayInteract(player,b.getPos()))return "无法修改站台端点";
        if(info.getCurve()==null)return "站台连接缺少曲线";
        PlatformGeometry geometry;
        try{geometry=new PlatformGeometry(PlatformNative.snapshot(info.getCurve(),0));}
        catch(IllegalArgumentException ex){return "站台曲率过紧或连接无效";}
        Set<BlockPos> cells=new HashSet<>();
        for(AABB box:geometry.boxes())for(BlockPos p:BlockPos.betweenClosed((int)Math.floor(box.minX),(int)Math.floor(box.minY),(int)Math.floor(box.minZ),
            (int)Math.floor(box.maxX-1e-7),(int)Math.floor(box.maxY-1e-7),(int)Math.floor(box.maxZ-1e-7)))cells.add(p.immutable());
        for(BlockPos p:cells){
            if(!level.hasChunkAt(p))return "站台经过的区块尚未加载";
            if(!level.getWorldBorder().isWithinBounds(p)||!level.mayInteract(player,p))return "站台经过不可放置区域";
            // The spanning deck is an indexed mesh, not a row of replacement blocks.
            // Permit it to intersect terrain while retaining loaded-area and protection checks.
        }
        // Occupants do not block construction; the completed deck still supplies runtime collision.
        return null;
    }
}
