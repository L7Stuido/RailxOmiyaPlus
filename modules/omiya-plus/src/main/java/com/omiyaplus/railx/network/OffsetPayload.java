package com.omiyaplus.railx.network;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.omiyaplus.railx.RailxOmiyaPlus;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client-to-server request after the Offset X / Offset Z slider is confirmed. */
public record OffsetPayload(BlockPos pos, byte axis, int sliderValue) implements CustomPacketPayload {
	public static final byte AXIS_X = 0;
	public static final byte AXIS_Z = 1;

	public static final Type<OffsetPayload> TYPE = new Type<>(
		ResourceLocation.fromNamespaceAndPath(RailxOmiyaPlus.MOD_ID, "set_flexi_track_offset")
	);

	public static final StreamCodec<RegistryFriendlyByteBuf, OffsetPayload> STREAM_CODEC = StreamCodec.composite(
		BlockPos.STREAM_CODEC,
		OffsetPayload::pos,
		ByteBufCodecs.BYTE,
		OffsetPayload::axis,
		ByteBufCodecs.VAR_INT,
		OffsetPayload::sliderValue,
		OffsetPayload::new
	);

	@Override
	public Type<OffsetPayload> type() {
		return TYPE;
	}

	public static void handle(OffsetPayload payload, IPayloadContext context) {
		context.enqueueWork(() -> {
			if (!(context.player() instanceof ServerPlayer player) || player.isSpectator()) {
				return;
			}
			if (!player.canInteractWithBlock(payload.pos, 20.0)) {
				return;
			}

			var blockEntity = player.level().getBlockEntity(payload.pos);
			if (blockEntity instanceof FlexiTrackBlockEntity flexiTrack) {
				double value = FlexiTrackOffset.fromSliderValue(payload.sliderValue);
				if (payload.axis == AXIS_X) {
					FlexiTrackOffset.setXAndRebuild(flexiTrack, value);
				} else if (payload.axis == AXIS_Z) {
					FlexiTrackOffset.setZAndRebuild(flexiTrack, value);
				}
			}
		});
	}
}
