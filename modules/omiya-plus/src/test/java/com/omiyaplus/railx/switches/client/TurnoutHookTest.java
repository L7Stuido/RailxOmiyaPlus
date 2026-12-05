package com.omiyaplus.railx.switches.client;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.jar.JarFile;
import static org.junit.jupiter.api.Assertions.*;

/** Checks hooks against the actual dependency bytecode, including the official runtime RailX. */
class TurnoutHookTest {
	@Test void appearanceWrenchHooksMatchOfficialRailxAndStayClientOnly()throws Exception {
		try(var jar=new JarFile(Path.of(System.getProperty("railx.officialJar")).toFile())){
			var node=read(jar.getInputStream(jar.getJarEntry("com/lhwdev/minecraft/railx/flexiTrack/rotate/FlexiTrackRotateScrollBehaviors.class")));
			for(String name:new String[]{"isActive","onShortInteract","getValue","getValueSettings","formatValue","createBoardScreen","addExtraTips"})
				assertTrue(node.methods.stream().anyMatch(m->m.name.equals(name)),name);
			assertTrue(node.methods.stream().anyMatch(m->m.name.equals("createBoard")&&m.desc.equals("(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lcom/simibubi/create/foundation/blockEntity/behaviour/ValueSettingsBoard;")));
		}
		try(var stream=getClass().getClassLoader().getResourceAsStream("railxomiyaplus.mixins.json")){
			var json=com.google.gson.JsonParser.parseString(new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
			assertTrue(json.getAsJsonArray("client").asList().stream().anyMatch(e->e.getAsString().equals("FlexiTrackRotateScrollBehaviorsMixin")));
			assertFalse(json.getAsJsonArray("mixins").asList().stream().anyMatch(e->e.getAsString().equals("FlexiTrackRotateScrollBehaviorsMixin")));
		}
	}
	@Test void genericTurnoutHooksDoNotRequireSnr() {
		var plugin = new com.omiyaplus.railx.mixin.OmiyaPlusMixinPlugin();
		for (String name : new String[] {"TrackRendererBladeMixin", "CommonTrackRendererBladeMixin", "FlexiTurnoutRendererMixin", "TravellingPointTurnoutMixin"})
			assertTrue(plugin.shouldApplyMixin("unused", "com.omiyaplus.railx.mixin.turnout." + name));
	}
	@Test void installedOptionalAdaptersMatchActualRuntime() throws Exception {
		String directory = System.getProperty("omiya.runtimeMods");
		org.junit.jupiter.api.Assumptions.assumeTrue(directory != null, "Pass -PomiyaRuntimeMods to validate installed optional mods");
		try (var files = java.nio.file.Files.list(Path.of(directory))) {
			var paths = files.toList();
			try (var jar = new JarFile(paths.stream().filter(p -> p.getFileName().toString().startsWith("railways-0.3.0-beta.2")).findFirst().orElseThrow().toFile())) {
				var point = read(jar.getInputStream(jar.getJarEntry("com/railwayteam/railways/content/switches/TrackSwitch.class")));
				assertTrue(point.fields.stream().anyMatch(f -> f.name.equals("switchPoint") && f.desc.equals("Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;")));
				assertTrue(point.fields.stream().anyMatch(f -> f.name.equals("exits") && f.desc.equals("Ljava/util/List;")));
				assertTrue(point.methods.stream().anyMatch(m -> m.name.equals("getTargetState")));
			}
			// The user's optional signals mod can be disabled; only inspect active jars.
			var signals = paths.stream().filter(p -> p.getFileName().toString().startsWith("omiyasignals-")
				&& p.getFileName().toString().endsWith(".jar")).findFirst();
			if (signals.isPresent()) try (var jar = new JarFile(signals.get().toFile())) {
				var dispatch = read(jar.getInputStream(jar.getJarEntry("jp/omiyalab/omiyasignals/DispatchManager.class")));
				assertTrue(dispatch.methods.stream().anyMatch(m -> m.name.equals("switches") && m.desc.equals("()Ljava/util/Map;")));
			}
			var simurail = System.getProperty("omiya.simurailJar");
			try (var jar = new JarFile((simurail != null ? Path.of(simurail) : paths.stream().filter(p -> p.getFileName().toString().startsWith("simurail-") && p.getFileName().toString().endsWith(".jar")).findFirst().orElseThrow()).toFile())) {
				var axle = read(jar.getInputStream(jar.getJarEntry("com/crystaelix/simurail/content/bogey/PhysicsBogeyAxle.class")));
				assertTrue(axle.methods.stream().anyMatch(m -> m.name.equals("updateGraph") && m.desc.equals("(Z)V")));
				assertTrue(axle.fields.stream().anyMatch(f -> f.name.equals("trackPoint") && f.desc.equals("Lcom/simibubi/create/content/trains/entity/TravellingPoint;")));
			}
		}
	}
	@Test void committedCreateTravelAndOfficialFlexiHooksMatch() throws Exception {
		var point = read("com/simibubi/create/content/trains/entity/TravellingPoint");
		assertTrue(point.methods.stream().anyMatch(m -> m.name.equals("edgeTraversedFrom") && m.desc.endsWith("DD)Ljava/lang/Double;")));
		try (var jar = new JarFile(Path.of(System.getProperty("railx.officialJar")).toFile())) {
			var visual = read(jar.getInputStream(jar.getJarEntry("com/lhwdev/minecraft/railx/flexiTrack/FlexiTrackVisual$BlockVisual.class")));
			assertTrue(visual.fields.stream().anyMatch(f -> f.name.equals("blocks") && f.desc.equals("Ljava/util/List;")));
			assertTrue(visual.methods.stream().anyMatch(m -> m.name.equals("<init>") && m.desc.equals("(Lcom/lhwdev/minecraft/railx/flexiTrack/FlexiTrackVisual;)V")));
			var renderer = read(jar.getInputStream(jar.getJarEntry("com/lhwdev/minecraft/railx/flexiTrack/FlexiTrackRenderer.class")));
			assertTrue(renderer.methods.stream().filter(m -> m.name.equals("renderFlexiBlock")).flatMap(m -> java.util.Arrays.stream(m.instructions.toArray()))
				.anyMatch(i -> i instanceof MethodInsnNode call && call.owner.equals("net/createmod/catnip/render/SuperByteBuffer") && call.name.equals("renderInto")));
		}
	}
	@Test void createRendererHasSeparateRailCallAndExpectedLocals() throws Exception {
		checkRenderer(read("com/simibubi/create/content/trains/track/TrackRenderer"), "renderBezierTurn", "i");
	}
	@Test void officialRailxRendererAndVisualMatchHooks() throws Exception {
		try (var jar = new JarFile(Path.of(System.getProperty("railx.officialJar")).toFile())) {
			checkRenderer(read(jar.getInputStream(jar.getJarEntry("com/lhwdev/minecraft/railx/common/rendering/CommonTrackRenderer.class"))), "renderTrackSegment", "index");
			var visual = read(jar.getInputStream(jar.getJarEntry("com/lhwdev/minecraft/railx/common/rendering/CommonTrackVisual$Bezier.class")));
			checkVisual(visual, "Lcom/lhwdev/minecraft/railx/common/rendering/CommonTrackVisual;", "Ljava/util/List;");
		}
	}
	@Test void createVisualAndSnrStateFieldsMatchHooks() throws Exception {
		checkVisual(read("com/simibubi/create/content/trains/track/TrackVisual$BezierTrackVisual"),
			"Lcom/simibubi/create/content/trains/track/TrackVisual;", "[Ldev/engine_room/flywheel/lib/instance/TransformedInstance;");
		var state = read("com/railwayteam/railways/content/switches/TrackSwitch");
		assertTrue(state.fields.stream().anyMatch(f -> f.name.equals("switchPoint") && f.desc.equals("Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;")));
		assertTrue(state.fields.stream().anyMatch(f -> f.name.equals("exits") && f.desc.equals("Ljava/util/List;")));
		var controller = read("com/railwayteam/railways/content/switches/TrackSwitchBlockEntity");
		assertTrue(controller.methods.stream().anyMatch(m -> m.name.equals("tick") && m.desc.equals("()V")));
	}
	private static void checkVisual(ClassNode node, String outer, String collection) {
		assertTrue(node.methods.stream().anyMatch(m -> m.name.equals("<init>") && m.desc.equals("(" + outer + "Lcom/simibubi/create/content/trains/track/BezierConnection;)V")));
		assertTrue(node.methods.stream().anyMatch(m -> m.name.equals("delete") && m.desc.equals("()V")));
		for (String name : new String[] {"left", "right", "ties"}) assertTrue(node.fields.stream().anyMatch(f -> f.name.equals(name) && f.desc.equals(collection)));
	}
	private static void checkRenderer(ClassNode node, String name, String indexName) {
		MethodNode method = node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
		int calls = 0;
		for (var instruction : method.instructions) {
			if (instruction instanceof MethodInsnNode call && call.owner.equals("net/createmod/catnip/render/SuperByteBuffer") && call.name.equals("renderInto")) {
				assertEquals("(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V", call.desc);
				calls++;
			}
		}
		assertEquals(2, calls, "Sleeper call then rail call; ordinal 1 must remain the rail");
		assertTrue(method.localVariables.stream().anyMatch(l -> l.name.equals(indexName) && l.desc.equals("I")));
		assertTrue(method.localVariables.stream().anyMatch(l -> l.name.equals("first") && l.desc.equals("Z")));
	}
	private static ClassNode read(String name) throws Exception { return read(TurnoutHookTest.class.getClassLoader().getResourceAsStream(name + ".class")); }
	private static ClassNode read(InputStream stream) throws Exception {
		assertNotNull(stream);
		try (stream) {
			var node = new ClassNode();
			new ClassReader(stream).accept(node, 0);
			return node;
		}
	}
}
