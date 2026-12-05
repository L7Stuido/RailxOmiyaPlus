package com.omiyaplus.railx.switches;

import net.minecraft.network.chat.Component;

public enum TurnoutStyle {
    BLADES, NORMAL, MOVABLE;
    public static TurnoutStyle of(int value){return value>=0&&value<values().length?values()[value]:BLADES;}
    public net.minecraft.network.chat.MutableComponent label(){return Component.translatable("railxomiyaplus.turnout.style."+name().toLowerCase(java.util.Locale.ROOT));}
    public boolean detailed(){return this!=BLADES;}
}
