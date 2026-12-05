package com.omiyaplus.railx.switches;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutLayoutStateTest {
    @Test void curvedThroughLeadOwnershipSurvivesSaveReverseAndSliceAndLegacyLayoutsLoad(){
        var plan=DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,0,4),new Vec3(24,0,-4),new Vec3(24,0,4),new Vec3(0,1,0),.965,
            List.of(new Vec3(1,0,0),new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(-1,0,0)));
        var old=component();var map=new TreeMap<String,SlipCurve>();
        for(int i=0;i<4;i++)map.put(String.valueOf((char)('a'+i)).repeat(64),plan.routes().get(i));
        var tag=TurnoutLayouts.write(new TurnoutLayouts.Component(old.toes(),map,old.edges()));var restored=TurnoutLayouts.read(tag);
        for(int i=0;i<4;i++){
            var curve=restored.curves().get(String.valueOf((char)('a'+i)).repeat(64));
            assertTrue(curve.radius<1e8);assertEquals(i>=2,curve.sharedLead);
            assertEquals(curve.sharedLead,curve.reverse().slice(.1,curve.length-.1).sharedLead);
        }
        var legacy=TurnoutLayouts.write(old);legacy.getCompound("Curves").getCompound("a".repeat(64)).remove("SharedLead");
        assertTrue(TurnoutLayouts.read(legacy).curves().get("a".repeat(64)).sharedLead);
    }
    static TurnoutLayouts.Component component(){var p=DoubleSlipGeometry.solve(new Vec3(-24,0,-4),new Vec3(-24,0,4),new Vec3(24,0,-4),new Vec3(24,0,4),new Vec3(0,1,0),.965);
        return new TurnoutLayouts.Component(Map.of("A",p.routes().get(0).bladeStart,"B",p.routes().get(1).bladeStart,"C",p.routes().get(2).bladeStart,"D",p.routes().get(3).bladeStart),Map.of("a".repeat(64),p.routes().get(2)),Set.of("A~C","A~D","B~C","B~D"));}
    @Test void worldSaveRestoresGeometryAndCrossoverClearsAllFourEnds(){
        var data=new TurnoutLayouts();var c=component();data.set(c.toes().keySet(),c);var restored=TurnoutLayouts.load(data.save(new CompoundTag(),null),null);
        assertEquals(1,restored.values().size());var curve=restored.values().get("A").curves().get("a".repeat(64));assertEquals(c.curves().get("a".repeat(64)).points,curve.points);
        restored.set(c.toes().keySet(),null);assertTrue(restored.values().isEmpty());assertTrue(TurnoutLayouts.load(restored.save(new CompoundTag(),null),null).values().isEmpty());
    }
    @Test void snapshotsAreAtomicIgnoreStalePagesAndDoNotRepublishDuplicates(){
        TurnoutLayoutInbox.clear();long before=SlipRegistry.clientRevision;var c=component();
        TurnoutLayoutInbox.receive("test:world",10,1,2,TurnoutLayouts.write(c));assertEquals(before,SlipRegistry.clientRevision);
        TurnoutLayoutInbox.receive("test:world",10,0,2,new CompoundTag());assertEquals(before+1,SlipRegistry.clientRevision);assertTrue(SlipRegistry.toe("test:world","A",true)>0);
        TurnoutLayoutInbox.receive("test:world",10,1,2,TurnoutLayouts.write(c));TurnoutLayoutInbox.receive("test:world",9,0,1,new CompoundTag());assertEquals(before+1,SlipRegistry.clientRevision);
        TurnoutLayoutInbox.receive("test:world",11,0,1,new CompoundTag());assertEquals(-1,SlipRegistry.toe("test:world","A",true));TurnoutLayoutInbox.clear();
    }
    @Test void invalidPersistedSamplesAreRejected(){var tag=TurnoutLayouts.write(component());tag.getCompound("Curves").getCompound("a".repeat(64)).putLongArray("Samples",new long[]{0,0,0});assertThrows(IllegalArgumentException.class,()->TurnoutLayouts.read(tag));}
}
