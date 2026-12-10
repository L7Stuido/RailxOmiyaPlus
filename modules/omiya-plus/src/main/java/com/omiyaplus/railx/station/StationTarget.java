package com.omiyaplus.railx.station;

import com.omiyaplus.railx.platform.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.*;

/** Virtual decks and horizontal landings are selectable even where the world block is air. */
public final class StationTarget {
    public static BlockHitResult surface(Level level,Player p,BlockHitResult normal){
        if(normal!=null && level.getBlockEntity(normal.getBlockPos()) instanceof com.omiyaplus.railx.board.BoardEntity board && board.fixture().equals("service-gate"))return normal;
        if(normal!=null&&normal.getType()==HitResult.Type.BLOCK&&(StationTool.index(level).hasNode(normal.getBlockPos())||level.getBlockState(normal.getBlockPos()).getBlock() instanceof StationControl))return normal;
        Vec3 eye=p.getEyePosition(),look=p.getLookAngle();
        if(look.y>=-.001)return normal;
        double distance=p.blockInteractionRange();
        if(normal!=null&&normal.getType()!=HitResult.Type.MISS)distance=Math.min(distance,eye.distanceTo(normal.getLocation()));
        Vec3 end=eye.add(look.scale(distance));
        var query=new AABB(eye,end).inflate(.01);
        var index=level instanceof ServerLevel l?PlatformData.get(l).index:PlatformClientState.get(level.dimension().location().toString());
        var decks=level instanceof ServerLevel l?PlatformData.get(l).decks:PlatformClientState.decks;
        var spans=level instanceof ServerLevel l?PlatformData.get(l).stations:PlatformClientState.stations;
        Vec3 nearest=null;
        List<VoxelShape> shapes=new ArrayList<>();
        if(index!=null)shapes.addAll(index.collisions(query));decks.collisions(query,shapes);
        for(var shape:shapes){var box=shape.bounds();double t=(box.maxY-eye.y)/look.y;
            if(t<=0||t>=distance-.0001)continue;
            var at=eye.add(look.scale(t));if(at.x<box.minX||at.x>box.maxX||at.z<box.minZ||at.z>box.maxZ)continue;
            distance=t;nearest=at;
        }
        for(var s:spans.all()){
            if(s.kind().curved())continue;
            for(boolean upper:new boolean[]{false,true}){
                Vec3 center=upper?s.b():s.a();double t=(center.y-eye.y)/look.y;
                if(t<=0||t>=distance-.0001)continue;
                var at=eye.add(look.scale(t));var d=at.subtract(center);var u=s.along();
                double along=d.dot(u)*(upper?1:-1);
                if(along<0||along>s.landing()||Math.abs(d.x*u.z-d.z*u.x)>s.halfWidth())continue;
                distance=t;nearest=at;
            }
        }
        if(nearest==null)return normal;
        return new BlockHitResult(nearest,Direction.UP,BlockPos.containing(nearest.add(0,.0001,0)).below(),false);
    }
}
