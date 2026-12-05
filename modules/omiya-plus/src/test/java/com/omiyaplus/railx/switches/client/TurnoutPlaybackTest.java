package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.util.HashSet;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class TurnoutPlaybackTest {
    @Test void aSingleReceivedTargetPlaysAcrossClientFramesWithoutAnyFurtherServerTicks() {
        for (int fps : new int[] {60, 144}) {
            var playback = new TurnoutPlayback();
            var animation = playback.attach("fork", new BladeAnimation(0));
            animation.target(1, playback.frame(1_000_000_000L, false), 8);
            Set<Double> intermediate = new HashSet<>();
            double previous = 0;
            for (int frame=1; frame<=fps; frame++) {
                // No more network packets or game-time updates during this second.
                double now = playback.frame(1_000_000_000L + Math.round(frame * 1_000_000_000d / fps), false);
                double pose = animation.value(now);
                assertTrue(pose >= previous && pose <= 1);
                if (frame / (double) fps < .4) { assertTrue(pose < 1); intermediate.add(pose); }
                else assertEquals(1, pose, 1e-12);
                previous = pose;
            }
            assertTrue(intermediate.size() >= (int) (fps * .4) - 1, "throw collapsed into a few frames");
        }
    }

    @Test void latePacketsAndRenderStallsCannotSkipTheWholeThrowAndReversalIsContinuous() {
        var playback = new TurnoutPlayback();
        var animation = playback.attach("fork", new BladeAnimation(0));
        playback.frame(0, false);
        double now = playback.frame(5_000_000_000L, false); // First frame after a stall receives the target.
        animation.target(1, now, 8);
        assertEquals(0, animation.value(now));
        double start = now;
        now = playback.frame(10_000_000_000L, false); // Another long stall advances only one nominal tick.
        assertEquals(start + 1, now);
        assertTrue(animation.value(now) > 0 && animation.value(now) < .1);
        for (int i=1; i<=3; i++) {
            now = playback.frame(10_000_000_000L + i * 50_000_000L, false);
            animation.target(1, now, 8); // Repeated authoritative targets must not restart playback.
        }
        assertEquals(.5, animation.value(now), 1e-12);
        assertEquals(start, animation.changedAt());
        animation.target(0, now, 8);
        assertEquals(.5, animation.value(now), 1e-12);
        for (int i=1; i<=8; i++) now = playback.frame(10_150_000_000L + i * 50_000_000L, false);
        assertEquals(0, animation.value(now));
    }

    @Test void rebuildingPublishedGeometryRetainsPlaybackButRemovedAndNewWorldTurnoutsDoNot() {
        var playback = new TurnoutPlayback();
        var original = playback.attach("fork", new BladeAnimation(0));
        original.target(1, playback.frame(0, false), 8);
        double now=0;
        for (int i=1;i<=4;i++) now=playback.frame(i*50_000_000L,false);
        assertEquals(.5, original.value(now), 1e-12);
        var replacement = playback.attach("fork", new BladeAnimation(1));
        assertSame(original, replacement, "model rebuild reset the animation to the received end pose");
        assertEquals(.5, replacement.value(now), 1e-12);
        var other=playback.attach("other",new BladeAnimation(0));
        assertNotSame(original,other);
        playback.retain(Set.of("fork"));
        assertSame(original,playback.attach("fork",new BladeAnimation(1)));
        assertNotSame(other,playback.attach("other",new BladeAnimation(1)));
        playback.clear();
        assertNotSame(original,playback.attach("fork",new BladeAnimation(1)));
        assertEquals(0,playback.frame(30_000_000_000L,false));
    }

    @Test void pausingFreezesPlaybackAndBackwardClockSamplesDoNotRewindIt() {
        var playback=new TurnoutPlayback();
        assertEquals(0,playback.frame(0,false));
        assertEquals(1,playback.frame(50_000_000L,false));
        assertEquals(1,playback.frame(5_000_000_000L,true));
        assertEquals(1,playback.frame(10_000_000_000L,true));
        assertEquals(1.5,playback.frame(10_025_000_000L,false));
        assertEquals(1.5,playback.frame(10_020_000_000L,false));
    }

    @Test void actualRendererUsesTheClientClockAndRetargetsOnFramesInsteadOfGameTicks() throws Exception {
        var node=new ClassNode();
        try(var stream=getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/switches/client/TurnoutClient.class")) {
            new ClassReader(stream).accept(node,0);
        }
        var render=node.methods.stream().filter(m->m.name.equals("render")).findFirst().orElseThrow();
        var calls=new HashSet<String>();
        for(var insn:render.instructions)if(insn instanceof MethodInsnNode m) {
            calls.add(m.owner+"."+m.name);
            assertNotEquals("getGameTime",m.name);
            assertNotEquals("getPartialTick",m.name);
        }
        assertTrue(calls.contains("java/lang/System.nanoTime"));
        assertTrue(calls.contains("com/omiyaplus/railx/switches/client/TurnoutPlayback.frame"));
        assertTrue(calls.contains("com/omiyaplus/railx/switches/BladeAnimation.target"));
        var tick=node.methods.stream().filter(m->m.name.equals("tick")).findFirst().orElseThrow();
        for(var insn:tick.instructions)if(insn instanceof MethodInsnNode m)
            assertFalse(m.owner.endsWith("/BladeAnimation")&&m.name.equals("target"));
        var install=node.methods.stream().filter(m->m.name.equals("install")).findFirst().orElseThrow();
        assertTrue(java.util.Arrays.stream(install.instructions.toArray()).anyMatch(i->i instanceof MethodInsnNode m
            &&m.owner.endsWith("/TurnoutPlayback")&&m.name.equals("attach")));
    }
}
