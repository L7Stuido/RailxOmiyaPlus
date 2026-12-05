package com.omiyaplus.railx.mixin.turnout;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.omiyaplus.railx.switches.client.TurnoutClient;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.TrackRenderer;
import net.createmod.catnip.render.SuperByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = TrackRenderer.class, remap = false)
public abstract class TrackRendererBladeMixin {
	@WrapOperation(method = "renderBezierTurn", at = @At(value = "INVOKE",
		target = "Lnet/createmod/catnip/render/SuperByteBuffer;renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", ordinal = 0))
	private static void omiya$replaceTie(SuperByteBuffer buffer,PoseStack pose,VertexConsumer consumer,Operation<Void> original,
		@Local(argsOnly=true) BezierConnection curve,@Local(ordinal=0) int segment){
		if(TurnoutClient.tieHidden(curve,segment))buffer.reset();else original.call(buffer,pose,consumer);
	}
	@WrapOperation(method = "renderBezierTurn", at = @At(value = "INVOKE",
		target = "Lnet/createmod/catnip/render/SuperByteBuffer;renderInto(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", ordinal = 1))
	private static void omiya$replaceInnerRail(SuperByteBuffer buffer, PoseStack pose, VertexConsumer consumer, Operation<Void> original,
		@Local(argsOnly = true) BezierConnection curve, @Local(ordinal = 0) int segment, @Local boolean first) {
		if (!TurnoutClient.hidden(curve, segment, first)) original.call(buffer, pose, consumer);
		else buffer.reset(); // renderInto normally clears this reusable buffer's transforms.
	}

    @WrapOperation(method="renderBezierTurn", at=@At(value="INVOKE", target=
        "Lnet/createmod/catnip/render/CachedBuffers;partial(Ldev/engine_room/flywheel/lib/model/baked/PartialModel;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;", ordinal=0))
    private static SuperByteBuffer omiya$lod0(dev.engine_room.flywheel.lib.model.baked.PartialModel model,
        net.minecraft.world.level.block.state.BlockState state, Operation<SuperByteBuffer> original,
        @Local(argsOnly=true) BezierConnection curve, @Local(ordinal=0) int index) {
        return com.omiyaplus.railx.lod.TrackLod.buffer(model,state,curve,index,true,original);
    }

    @WrapOperation(method="renderBezierTurn", at=@At(value="INVOKE", target=
        "Lnet/createmod/catnip/render/CachedBuffers;partial(Ldev/engine_room/flywheel/lib/model/baked/PartialModel;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/createmod/catnip/render/SuperByteBuffer;", ordinal=1))
    private static SuperByteBuffer omiya$lod1(dev.engine_room.flywheel.lib.model.baked.PartialModel model,
        net.minecraft.world.level.block.state.BlockState state, Operation<SuperByteBuffer> original,
        @Local(argsOnly=true) BezierConnection curve, @Local(ordinal=0) int index) {
        return com.omiyaplus.railx.lod.TrackLod.buffer(model,state,curve,index,false,original);
    }
}
