package com.omiyaplus.railx.platform.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.omiyaplus.railx.platform.*;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import com.mojang.math.Axis;

public final class PlatformNodeRenderer implements BlockEntityRenderer<PlatformBlockEntity> {
    public PlatformNodeRenderer(BlockEntityRendererProvider.Context context) {}
    @Override public void render(PlatformBlockEntity be,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        Vec3 t=be.axis(),offset=FlexiTrackOffset.visual(be);
        pose.pushPose();
        pose.translate(.5+offset.x,offset.y,.5+offset.z);
        var frame=PlatformFrame.of(t,be.getState().isEmpty()?new Vec3(0,1,0):be.getShape().getNormal());
        var rotation=new org.joml.Matrix3f().setColumn(0,frame.right().toVector3f()).setColumn(1,frame.up().toVector3f()).setColumn(2,frame.forward().toVector3f());
        pose.mulPose(new org.joml.Quaternionf().setFromNormalized(rotation));
        pose.translate(-.5,0,-.5);
        CachedBuffers.block(be.getBlockState().setValue(PlatformBlock.FACING,Direction.SOUTH))
            .light(light).renderInto(pose,buffers.getBuffer(RenderType.solid()));
        pose.popPose();
    }
    @Override public boolean shouldRenderOffScreen(PlatformBlockEntity be) { return true; }
    @EventBusSubscriber(modid=RailxOmiyaPlus.MOD_ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(PlatformContent.BLOCK_ENTITY.get(),PlatformNodeRenderer::new);
        }
    }
}
