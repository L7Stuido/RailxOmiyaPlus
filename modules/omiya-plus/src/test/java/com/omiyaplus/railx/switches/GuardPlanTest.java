package com.omiyaplus.railx.switches;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GuardPlanTest {
    @Test void oldSaveAndSeparateGuardOverridesRoundTrip() {
        var store = TurnoutStyles.load(new CompoundTag(),null);
        assertEquals(GuardPlan.DEFAULT,store.plan("node"));
        var first = new GuardPlan.Edit(4,-3,false,false,true);
        var second = new GuardPlan.Edit(-2,8,true,true,false);
        store.plan("node",new GuardPlan(true,java.util.Map.of(1L,first,2L,second)));
        var saved=TurnoutStyles.load(store.save(new CompoundTag(),null),null).plan("node");
        assertTrue(saved.modelWidth());
        assertEquals(first,saved.guard(1));
        assertEquals(second,saved.guard(2));
        assertEquals(GuardPlan.Edit.DEFAULT,saved.with(1,GuardPlan.Edit.DEFAULT).guard(1));
        assertEquals(second,saved.with(1,GuardPlan.Edit.DEFAULT).guard(2));
    }
    @Test void rejectsInvalidEndLengthsAndFlags() {
        assertThrows(IllegalArgumentException.class,()->GuardPlan.Edit.unpack(65,0,7));
        assertThrows(IllegalArgumentException.class,()->GuardPlan.Edit.unpack(0,0,8));
    }
    @Test void legacyMachinesAndPerEndJoinModesSurviveReload() {
        var old = new CompoundTag();
        var guards = new CompoundTag();
        guards.putIntArray("41", new int[]{-3,4,3});
        old.put("Guards", guards);
        var legacy = GuardPlan.load(old);
        assertEquals(GuardPlan.ORIGINAL_MACHINES, legacy.machines());
        assertEquals(GuardPlan.Join.AUTO, legacy.guard(41).a());
        assertEquals(GuardPlan.Join.OFF, legacy.guard(41).b());
        var plan = legacy.with(41, new GuardPlan.Edit(-3,4,true,GuardPlan.Join.FORCE,GuardPlan.Join.OFF));
        var two = plan.withMachines(java.util.List.of(new GuardPlan.Machine(0,false), new GuardPlan.Machine(-5,true)));
        assertEquals(two, GuardPlan.load(two.save()));
        var empty = plan.withMachines(java.util.List.of());
        assertEquals(empty, GuardPlan.load(empty.save()));
    }
}
