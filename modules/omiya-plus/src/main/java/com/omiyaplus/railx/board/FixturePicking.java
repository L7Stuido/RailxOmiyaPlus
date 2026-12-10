package com.omiyaplus.railx.board;

import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import org.joml.Matrix4f;

public final class FixturePicking {
    public static HitResult pick(HitResult original,Entity camera,double blockRange,double entityRange,float partial){
        if(!(original instanceof BlockHitResult block))return original;
        var level=camera.level();var eye=camera.getEyePosition(partial);
        var end=eye.add(camera.getViewVector(partial).scale(Math.max(blockRange,entityRange)));
        var owners=FixtureCollisions.nearby(level,new AABB(eye,end).inflate(.001));
        if(owners.isEmpty())return original;
        if(block.getType()==HitResult.Type.BLOCK && level.getBlockState(block.getBlockPos()).getBlock() instanceof BoardBlock){
            block=level.clip(new ClipContext(eye,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,camera){
                @Override public VoxelShape getBlockShape(BlockState state,BlockGetter world,BlockPos pos){
                    return state.getBlock() instanceof BoardBlock?Shapes.empty():super.getBlockShape(state,world,pos);
                }
            });
        }
        double nearest=Math.min(blockRange*blockRange,eye.distanceToSqr(block.getLocation()));
        BlockHitResult result=block;
        for(var owner:owners){
            if(!(level.getBlockEntity(owner) instanceof BoardEntity b))continue;
            var base=Fixture.transform(b.fixture(),b.design(),b.placement());var origin=Vec3.atLowerCornerOf(owner);
            for(var box:Fixture.selection(b.fixture(),b.design(),b.placement(),b.isOpen())){
                if(!Fixture.visible(box.group(),b.fixture(),b.design().mount()))continue;
                var transform=Fixture.part(base,box.group(),b.isOpen());var inverse=new Matrix4f(transform).invert();
                var start=new Vec3(inverse.transformPosition(eye.subtract(origin).toVector3f()));
                var stop=new Vec3(inverse.transformPosition(end.subtract(origin).toVector3f()));
                var local=Fixture.local(box);
                var hit=local.contains(start)?java.util.Optional.of(start):local.clip(start,stop);
                if(hit.isEmpty())continue;
                var point=new Vec3(transform.transformPosition(hit.get().toVector3f())).add(origin);
                double dist=point.distanceToSqr(eye);
                if(dist<nearest){nearest=dist;result=new BlockHitResult(point,Direction.getNearest(eye.x-point.x,eye.y-point.y,eye.z-point.z),owner,local.contains(start));}
            }
        }
        return result;
    }

    public static BlockHitResult targeted(net.minecraft.server.level.ServerPlayer player){
        double range=player.blockInteractionRange();
        var hit=pick(player.pick(range,1,false),player,range,range,1);
        return hit.getType()==HitResult.Type.BLOCK && hit instanceof BlockHitResult b?b:null;
    }
}
