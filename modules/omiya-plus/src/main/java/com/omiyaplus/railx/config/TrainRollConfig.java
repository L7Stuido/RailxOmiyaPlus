package com.omiyaplus.railx.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client-only settings for rendering carriages on canted tracks. */
public final class TrainRollConfig {
	public static final ModConfigSpec SPEC;
	public static final ModConfigSpec.BooleanValue ENABLED;
	public static final ModConfigSpec.DoubleValue MAX_ROLL_DEGREES;

	static {
		ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
		builder.push("train_roll");
		ENABLED = builder
			.comment("Render train carriages and bogeys with the cant of their current track.")
			.define("enabled", true);
		MAX_ROLL_DEGREES = builder
			.comment("Maximum visual roll applied to a train carriage or bogey.")
			.defineInRange("maximum_degrees", 90.0, 0.0, 90.0);
		builder.pop();
		SPEC = builder.build();
	}

	private TrainRollConfig() {}
}
