package com.omiyaplus.railx.switches;
import org.junit.jupiter.api.*;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class TurnoutStyleTest {
    @AfterEach void reset(){TurnoutStyleInbox.clear();}
    @Test void missingOrInvalidValuesUseTheFastDefault(){
        assertEquals(TurnoutStyle.BLADES,TurnoutStyleInbox.style("missing"));
        assertEquals(TurnoutStyle.BLADES,TurnoutStyle.of(-1));assertEquals(TurnoutStyle.BLADES,TurnoutStyle.of(3));
    }
    @Test void worldSaveRoundTripAndResetPreserveAllCompoundEnds(){
        var styles=new TurnoutStyles();styles.set(List.of("a","b","c","d"),TurnoutStyle.MOVABLE);styles.set(List.of("other"),TurnoutStyle.NORMAL);
        var restored=TurnoutStyles.load(styles.save(new CompoundTag(),null),null);
        assertEquals(styles.values(),restored.values());restored.set(List.of("a","b","c","d"),TurnoutStyle.BLADES);
        assertEquals(Map.of("other",TurnoutStyle.NORMAL),restored.values());
    }
    @Test void pagedStyleSyncIsAtomicAndRemovesResetPreferences(){
        TurnoutStyleInbox.receive("overworld",2,1,2,Map.of("b",TurnoutStyle.MOVABLE));assertTrue(TurnoutStyleInbox.get().styles().isEmpty());
        TurnoutStyleInbox.receive("overworld",2,0,2,Map.of("a",TurnoutStyle.NORMAL));assertEquals(2,TurnoutStyleInbox.get().styles().size());
        TurnoutStyleInbox.receive("overworld",1,0,1,Map.of("old",TurnoutStyle.NORMAL));assertEquals(2,TurnoutStyleInbox.get().styles().size());
        TurnoutStyleInbox.receive("nether",3,0,1,Map.of());assertEquals("nether",TurnoutStyleInbox.get().dimension());assertTrue(TurnoutStyleInbox.get().styles().isEmpty());
        assertThrows(IllegalArgumentException.class,()->TurnoutStyleInbox.receive("nether",4,256,257,Map.of()));
    }
}
