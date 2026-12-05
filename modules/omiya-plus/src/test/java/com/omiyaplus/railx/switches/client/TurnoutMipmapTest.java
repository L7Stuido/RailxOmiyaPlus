package com.omiyaplus.railx.switches.client;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;

import javax.imageio.ImageIO;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class TurnoutMipmapTest {
    @Test void replacementLayerKeepsMipmapsAndUsesTheLowerCutoutThreshold() throws Exception {
        // Inspect the compiled render wiring without booting Minecraft/GL in the geometry test worker.
        var node=new ClassNode();
        try(var stream=getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/switches/client/TurnoutRenderType.class")) {
            new ClassReader(stream).accept(node,0);
        }
        var fields=new HashSet<String>();
        for(var m:node.methods) if(m.name.equals("<clinit>")) for(var insn:m.instructions)
            if(insn instanceof FieldInsnNode f) fields.add(f.name);
        assertTrue(fields.containsAll(Set.of("BLOCK","RENDERTYPE_CUTOUT_SHADER","BLOCK_SHEET_MIPPED","LIGHTMAP")));
        assertFalse(fields.contains("RENDERTYPE_CUTOUT_MIPPED_SHADER"));
        assertEquals(.1, shaderCutoff("rendertype_cutout"), 1e-6);
        assertEquals(.5, shaderCutoff("rendertype_cutout_mipped"), 1e-6);
    }

    @Test void installedIrisMipChainNoLongerDiscardsOpaquePhRailFaces() throws Exception {
        String directory = System.getProperty("omiya.runtimeMods");
        org.junit.jupiter.api.Assumptions.assumeTrue(directory != null, "Pass -PomiyaRuntimeMods for installed Iris regression");
        List<Path> jars;
        try (var files = Files.list(Path.of(directory))) { jars = files.toList(); }
        Path iris = jars.stream().filter(p -> p.getFileName().toString().contains("iris-neoforge-") && p.toString().endsWith(".jar")).findFirst().orElseThrow();
        Path create = jars.stream().filter(p -> p.getFileName().toString().equals("create-1.21.1-6.0.10.jar")).findFirst().orElseThrow();
        double before = shaderCutoff("rendertype_cutout_mipped"), after = shaderCutoff("rendertype_cutout");
        Map<String, Object> report = new LinkedHashMap<>();
        // Invoke the installed Iris implementation, not a test-only approximation of its mip algorithm.
        try (var loader = new URLClassLoader(new java.net.URL[] {iris.toUri().toURL()}, getClass().getClassLoader());
             var jar = new JarFile(create.toFile())) {
            var blend = Class.forName("net.irisshaders.iris.mixin.bettermipmaps.MixinMipmapGenerator", true, loader)
                .getDeclaredMethod("alphaBlend", int.class, int.class, int.class, int.class, boolean.class);
            blend.setAccessible(true);
            var image = ImageIO.read(jar.getInputStream(jar.getJarEntry("assets/create/textures/block/standard_track.png")));
            List<int[][]> mips = new ArrayList<>();
            int[][] pixels = new int[image.getHeight()][image.getWidth()];
            for (int y=0; y<pixels.length; y++) for (int x=0; x<pixels[0].length; x++) pixels[y][x] = image.getRGB(x,y);
            mips.add(pixels);
            for (int level=1; level<=4; level++) {
                int[][] next = new int[pixels.length/2][pixels[0].length/2];
                for (int y=0; y<next.length; y++) for (int x=0; x<next[0].length; x++)
                    next[y][x] = (int) blend.invoke(null,pixels[y*2][x*2],pixels[y*2][x*2+1],pixels[y*2+1][x*2],pixels[y*2+1][x*2+1],true);
                pixels = next; mips.add(pixels);
            }
            for (String model : List.of("assets/create/models/block/track/segment_left.obj", "assets/create/models/block/track/segment_right.obj",
                "assets/railways/models/block/narrow_gauge_base/segment_left.obj", "assets/railways/models/block/narrow_gauge_base/segment_right.obj")) {
                var faces = TurnoutGeometryV3Test.phModel(model); int lostBefore=0, checked=0;
                List<List<Integer>> recovered = new ArrayList<>();
                for (var face : faces) {
                    double u=face.stream().mapToDouble(v->Float.intBitsToFloat(v.data()[4])).average().orElseThrow();
                    double v=face.stream().mapToDouble(p->Float.intBitsToFloat(p.data()[5])).average().orElseThrow();
                    if (alpha(mips.getFirst(),u,v)<255) continue;
                    List<Integer> alphas=mips.stream().map(m->alpha(m,u,v)).toList();
                    for (int level=0; level<mips.size(); level++) {
                        int a=alphas.get(level); checked++;
                        if(a/255d<before) lostBefore++;
                        assertTrue(a/255d>=after, model+" face="+face+" mip="+level+" alpha="+a);
                    }
                    if(alphas.stream().anyMatch(a->a/255d<before)) recovered.add(alphas);
                }
                assertTrue(checked>0); assertTrue(lostBefore>0,"fixture no longer reproduces the disappearing rail faces");
                report.put(model,Map.of("samples",checked,"discardedBefore",lostBefore,"discardedAfter",0,"recoveredFaceAlphaByMip",recovered));
            }
            assertEquals(0, (int)blend.invoke(null,0,0,0,0,true)>>>24,"fully transparent texture holes must remain transparent");
        }
        report.put("beforeAlphaCutoff",before); report.put("afterAlphaCutoff",after);
        report.put("irisJar",iris.getFileName().toString());
        Files.createDirectories(Path.of("build/geometry-v9"));
        Files.writeString(Path.of("build/geometry-v9/mipmap-regression.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(report));
    }

    private static int alpha(int[][] image,double u,double v) {
        int y=Math.clamp((int)(v*image.length),0,image.length-1),x=Math.clamp((int)(u*image[0].length),0,image[0].length-1);
        return image[y][x]>>>24;
    }
    private static double shaderCutoff(String shader)throws Exception {
        Path resources;
        try(var files=Files.list(Path.of("../minecraft/build/moddev/artifacts"))) {
            resources=files.filter(p->p.getFileName().toString().endsWith("client-extra-aka-minecraft-resources.jar")).findFirst().orElseThrow();
        }
        try(var jar=new JarFile(resources.toFile());var stream=jar.getInputStream(jar.getJarEntry("assets/minecraft/shaders/core/"+shader+".fsh"))) {
            var matcher=Pattern.compile("color\\.a\\s*<\\s*([0-9.]+)").matcher(new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            assertTrue(matcher.find()); return Double.parseDouble(matcher.group(1));
        }
    }
}
