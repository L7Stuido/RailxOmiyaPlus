package com.omiyaplus.railx.network;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client-to-server request emitted after the height slider is confirmed. */
public record HeightPayload(BlockPos pos, int sliderValue) implements CustomPacketPayload {
	public static final Type<HeightPayload> TYPE = new Type<>(
		ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID, "set_flexi_track_height")
	);

	public static final StreamCodec<RegistryFriendlyByteBuf, HeightPayload> STREAM_CODEC = StreamCodec.composite(
		BlockPos.STREAM_CODEC,
		HeightPayload::pos,
		ByteBufCodecs.VAR_INT,
		HeightPayload::sliderValue,
		HeightPayload::new
	);

	@Override
	public Type<HeightPayload> type() {
		return TYPE;
	}

	public static void handle(HeightPayload payload, IPayloadContext context) {
		context.enqueueWork(() -> {
			if (!(context.player() instanceof ServerPlayer player) || player.isSpectator()) {
				return;
			}
			if (!player.canInteractWithBlock(payload.pos, 20.0)) {
				return;
			}

			var blockEntity = player.level().getBlockEntity(payload.pos);
			if (blockEntity instanceof FlexiTrackBlockEntity flexiTrack) {
				FlexiTrackHeight.setAndRebuild(flexiTrack, FlexiTrackHeight.fromSliderValue(payload.sliderValue));
			}
		});
	}
}
