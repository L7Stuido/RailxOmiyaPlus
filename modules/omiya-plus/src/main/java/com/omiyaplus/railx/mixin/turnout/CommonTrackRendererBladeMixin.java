package com.omiyaplus.railx.mixin.turnout;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.omiyaplus.railx.switches.client.TurnoutClient;
import com.simibubi.create.content.trains.track.BezierConnection;
import net.createmod.catnip.render.SuperByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "com.lhwdev.minecraft.railx.common.rendering.CommonTrackRenderer", remap = false)
public abstract class CommonTrackRendererBladeMixin {
	@WrapOperation(method = "renderTrackSegment", at = @At(value = "INVOKE",
		target = "Lnet/createmod/catnip/render/SuperByteBuffer;renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", ordinal = 0))
	private void omiya$replaceTie(SuperByteBuffer buffer,PoseStack pose,VertexConsumer consumer,Operation<Void> original,
		@Local(argsOnly=true) BezierConnection curve,@Local(argsOnly=true) int index){
		if(TurnoutClient.tieHidden(curve,index))buffer.reset();else original.call(buffer,pose,consumer);
	}
	@WrapOperation(method = "renderTrackSegment", at = @At(value = "INVOKE",
		target = "Lnet/createmod/catnip/render/SuperByteBuffer;renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", ordinal = 1))
	private void omiya$replaceProxyRail(SuperByteBuffer buffer, PoseStack pose, VertexConsumer consumer, Operation<Void> original,
		@Local(argsOnly = true) BezierConnection curve, @Local(argsOnly = true) int index, @Local boolean first) {
		if (!TurnoutClient.hidden(curve, index, first)) original.call(buffer, pose, consumer);
		else buffer.reset();
	}

    @WrapOperation(method="renderTrackSegment", at=@At(value="INVOKE", target=
        "Lnet/createmod/catnip/render/CachedBuffers;partial(Ldev/engine_room/flywheel/lib/model/baked/PartialModel;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;", ordinal=0))
    private SuperByteBuffer omiya$lod0(dev.engine_room.flywheel.lib.model.baked.PartialModel model,
        net.minecraft.world.level.block.state.BlockState state, Operation<SuperByteBuffer> original,
        @Local(argsOnly=true) BezierConnection curve, @Local(argsOnly=true) int index) {
        return com.omiyaplus.railx.lod.TrackLod.buffer(model,state,curve,index,true,original);
    }

    @WrapOperation(method="renderTrackSegment", at=@At(value="INVOKE", target=
        "Lnet/createmod/catnip/render/CachedBuffers;partial(Ldev/engine_room/flywheel/lib/model/baked/PartialModel;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;", ordinal=1))
    private SuperByteBuffer omiya$lod1(dev.engine_room.flywheel.lib.model.baked.PartialModel model,
        net.minecraft.world.level.block.state.BlockState state, Operation<SuperByteBuffer> original,
        @Local(argsOnly=true) BezierConnection curve, @Local(argsOnly=true) int index) {
        return com.omiyaplus.railx.lod.TrackLod.buffer(model,state,curve,index,false,original);
    }
}
