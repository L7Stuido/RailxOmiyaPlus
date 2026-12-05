package com.omiyaplus.railx.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Extra wrench modes after RailX's Direction / Gradient / Cant. */
@OnlyIn(Dist.CLIENT)
public enum FlexiWrenchExtraMode {
	NONE,
	HEIGHT,
	OFFSET_X,
	OFFSET_Z,
	TURNOUT,
	OPENING;

	private static FlexiWrenchExtraMode current = NONE;

	public static FlexiWrenchExtraMode get() {
		return current;
	}

	public static boolean isHeight() {
		return current == HEIGHT;
	}

	public static boolean isOffsetX() {
		return current == OFFSET_X;
	}

	public static boolean isOffsetZ() {
		return current == OFFSET_Z;
	}

	public static boolean isExtra() {
		return current != NONE;
	}

	public static void set(FlexiWrenchExtraMode mode) {
		current = mode;
	}

	public static void enterHeight() {
		current = HEIGHT;
	}

	public static void exit() {
		current = NONE;
	}

	public FlexiWrenchExtraMode next() {
		return switch (this) {
			case NONE -> HEIGHT;
			case HEIGHT -> OFFSET_X;
			case OFFSET_X -> OFFSET_Z;
			case OFFSET_Z -> TURNOUT;
			case TURNOUT -> OPENING;
			case OPENING -> NONE;
		};
	}
}
