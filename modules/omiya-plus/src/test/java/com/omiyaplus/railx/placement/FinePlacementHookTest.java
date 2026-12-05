package com.omiyaplus.railx.placement;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.util.jar.JarFile;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

/** Client hooks cannot execute in the dedicated-server harness. Check their exact build14 bytecode. */
class FinePlacementHookTest {
    @Test void directionSliderAndOverlayTargetsMatchOfficialRailx()throws Exception{
        try(var jar=new JarFile(Path.of(System.getProperty("railx.officialJar")).toFile())){
            String type=FLEX+"rotate/FlexiDirectionScrollBehavior";
            assertEquals("()D",method(jar,type,"getNormalStep").desc);
            assertEquals("(DZ)Ljava/lang/String;",method(jar,type,"formatRotation").desc);
            assertEquals("()L"+FLEX+"FlexiDirection;",method(jar,type,"getAxis").desc);
            var display=method(jar,COMMON+"PreciseTrackPlacementOverlay","displayPoint");
            assertEquals("(L"+FLEX+"FlexiDirection;)Ljava/lang/String;",display.desc);
            assertEquals(0,display.access&org.objectweb.asm.Opcodes.ACC_STATIC);
        }
    }
    private static final String FLEX = "com/lhwdev/minecraft/railx/flexiTrack/";
    private static final String COMMON = "com/lhwdev/minecraft/railx/common/";

    @Test void previewConstructorAndCapturedLocalsMatchOfficialRailx() throws Exception {
        try (var jar = new JarFile(Path.of(System.getProperty("railx.officialJar")).toFile())) {
            var method = method(jar, COMMON + "PreciseTrackPlacementOverlay", "preciseInfo$trackBlockInfo");
            int count = 0;
            for (var instruction : method.instructions) if (instruction instanceof MethodInsnNode call
                && call.owner.equals(COMMON + "PreciseTrackPlacementOverlay$PreciseTrackInfo") && call.name.equals("<init>")) {
                assertEquals("(Lnet/minecraft/world/phys/Vec3;L" + FLEX + "FlexiDirection;L" + COMMON
                    + "TrackBezierPointSelection;ZZILkotlin/jvm/internal/DefaultConstructorMarker;)V", call.desc);
                count++;
            }
            assertEquals(1, count);
            local(method, "virtual", "Z");
            local(method, "track", "Lcom/simibubi/create/content/trains/track/ITrackBlock;");
            local(method, "player", "Lnet/minecraft/client/player/LocalPlayer;");
        }
    }

    @Test void hintAndCacheHooksMatchOfficialRailxWithoutExtendingKnownArrays() throws Exception {
        try (var jar = new JarFile(Path.of(System.getProperty("railx.officialJar")).toFile())) {
            var tick = method(jar, FLEX + "FlexiTrackPlacementClient", "clientTick");
            int calls = 0;
            for (var instruction : tick.instructions) if (instruction instanceof MethodInsnNode call
                && call.owner.equals(FLEX + "FlexiDirection$Known") && call.name.equals("getOrdinal") && call.desc.equals("()I")) calls++;
            assertEquals(1, calls);
            var cache = read(jar, FLEX + "PlacementCache");
            assertTrue(cache.fields.stream().anyMatch(f -> f.name.equals("caches") && f.desc.equals("Ljava/util/LinkedList;")));
            var known = read(jar, FLEX + "FlexiDirection$Known");
            assertEquals(64, known.fields.stream().filter(f -> f.name.equals("DivisionCount")).findFirst().orElseThrow().value);
        }
    }

    private static void local(MethodNode method, String name, String descriptor) {
        assertTrue(method.localVariables.stream().anyMatch(v -> v.name.equals(name) && v.desc.equals(descriptor)), name);
    }
    private static MethodNode method(JarFile jar, String type, String name) throws Exception {
        return read(jar, type).methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }
    private static ClassNode read(JarFile jar, String type) throws Exception {
        try (var stream = jar.getInputStream(jar.getJarEntry(type + ".class"))) {
            var node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }
}
