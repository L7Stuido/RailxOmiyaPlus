package com.omiyaplus.railx.client;

import com.omiyaplus.railx.network.OffsetPayload;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;

@OnlyIn(Dist.CLIENT)
public final class OffsetValueSettingsScreen extends ValueSettingsScreen {
	private final BlockPos offsetPos;
	private final byte axis;

	public OffsetValueSettingsScreen(
		BlockPos pos,
		byte axis,
		ValueSettingsBoard board,
		ValueSettingsBehaviour.ValueSettings valueSettings,
		Consumer<ValueSettingsBehaviour.ValueSettings> onHover,
		int netId
	) {
		super(pos, board, valueSettings, onHover, netId);
		this.offsetPos = pos;
		this.axis = axis;
	}

	@Override
	protected void saveAndClose(double x, double y) {
		int sliderValue = getClosestCoordinate((int) x, (int) y).value();
		PacketDistributor.sendToServer(new OffsetPayload(offsetPos, axis, sliderValue));
		onClose();
	}
}
