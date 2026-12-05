package com.omiyaplus.railx.client;

import com.omiyaplus.railx.network.HeightPayload;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;

/** Uses Create's standard slider screen but commits through the addon packet. */
@OnlyIn(Dist.CLIENT)
public final class HeightValueSettingsScreen extends ValueSettingsScreen {
	private final BlockPos heightPos;

	public HeightValueSettingsScreen(
		BlockPos pos,
		ValueSettingsBoard board,
		ValueSettingsBehaviour.ValueSettings valueSettings,
		Consumer<ValueSettingsBehaviour.ValueSettings> onHover,
		int netId
	) {
		super(pos, board, valueSettings, onHover, netId);
		this.heightPos = pos;
	}

	@Override
	protected void saveAndClose(double x, double y) {
		int sliderValue = getClosestCoordinate((int) x, (int) y).value();
		PacketDistributor.sendToServer(new HeightPayload(heightPos, sliderValue));
		onClose();
	}
}
