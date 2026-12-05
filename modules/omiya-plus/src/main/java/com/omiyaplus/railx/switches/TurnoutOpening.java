package com.omiyaplus.railx.switches;

import net.minecraft.network.chat.Component;

public enum TurnoutOpening {
    CROSSOVER, DOUBLE_SLIP;
    public net.minecraft.network.chat.MutableComponent label(){return Component.translatable("railxomiyaplus.turnout.opening."+name().toLowerCase(java.util.Locale.ROOT));}
}
