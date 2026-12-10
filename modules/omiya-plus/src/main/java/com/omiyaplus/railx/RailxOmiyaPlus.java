package com.omiyaplus.railx;

import com.omiyaplus.railx.config.TrainRollConfig;
import com.omiyaplus.railx.config.TurnoutConfig;
import com.omiyaplus.railx.network.HeightPayload;
import com.omiyaplus.railx.network.OffsetPayload;
import com.omiyaplus.railx.network.TurnoutStatePayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(RailxOmiyaPlus.MOD_ID)
public final class RailxOmiyaPlus {
	public static final String MOD_ID = "railxomiyaplus";

	public RailxOmiyaPlus(ModContainer container, IEventBus modBus) {
		com.omiyaplus.railx.platform.PlatformContent.register(modBus);
		container.registerConfig(ModConfig.Type.CLIENT, TrainRollConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, com.omiyaplus.railx.config.TrackLodConfig.SPEC, "railxomiyaplus-lod-client.toml");
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) ClientSettings.register(container);
		container.registerConfig(ModConfig.Type.CLIENT, TurnoutConfig.SPEC, "railxomiyaplus-turnouts-client.toml");
		container.registerConfig(ModConfig.Type.CLIENT, com.omiyaplus.railx.config.PlatformRenderConfig.SPEC, "railxomiyaplus-platforms-client.toml");
		modBus.addListener(this::registerPayloads);
	}

	private void registerPayloads(RegisterPayloadHandlersEvent event) {
        com.omiyaplus.railx.board.BoardNetwork.register(event);
		com.omiyaplus.railx.platform.door.DoorPackets.register(event);
        com.omiyaplus.railx.station.StationEdit.register(event);
        com.omiyaplus.railx.network.GuardPlanPackets.register(event);
		event.registrar(MOD_ID).versioned("platform-3").playToClient(com.omiyaplus.railx.network.PlatformsPayload.TYPE,
			com.omiyaplus.railx.network.PlatformsPayload.STREAM_CODEC, com.omiyaplus.railx.network.PlatformsPayload::handle);
		var registrar = event.registrar(MOD_ID).versioned("1");
		registrar.playToServer(HeightPayload.TYPE, HeightPayload.STREAM_CODEC, HeightPayload::handle);
		registrar.playToServer(OffsetPayload.TYPE, OffsetPayload.STREAM_CODEC, OffsetPayload::handle);
		var styles=event.registrar(MOD_ID).versioned("3").optional();
		var layouts=event.registrar(MOD_ID).versioned("4").optional();
		layouts.playToServer(com.omiyaplus.railx.network.TurnoutLayoutPayload.TYPE,com.omiyaplus.railx.network.TurnoutLayoutPayload.STREAM_CODEC,com.omiyaplus.railx.network.TurnoutLayoutPayload::handle);
		layouts.playToClient(com.omiyaplus.railx.network.TurnoutLayoutsPayload.TYPE,com.omiyaplus.railx.network.TurnoutLayoutsPayload.STREAM_CODEC,com.omiyaplus.railx.network.TurnoutLayoutsPayload::handle);
		styles.playToServer(com.omiyaplus.railx.network.TurnoutStylePayload.TYPE,com.omiyaplus.railx.network.TurnoutStylePayload.STREAM_CODEC,com.omiyaplus.railx.network.TurnoutStylePayload::handle);
		styles.playToClient(com.omiyaplus.railx.network.TurnoutStylesPayload.TYPE,com.omiyaplus.railx.network.TurnoutStylesPayload.STREAM_CODEC,com.omiyaplus.railx.network.TurnoutStylesPayload::handle);
		event.registrar(MOD_ID).versioned("2").optional().playToClient(TurnoutStatePayload.TYPE, TurnoutStatePayload.STREAM_CODEC, TurnoutStatePayload::handle);
	}
}
