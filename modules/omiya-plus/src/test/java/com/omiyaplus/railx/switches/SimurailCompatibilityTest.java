package com.omiyaplus.railx.switches;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import static org.junit.jupiter.api.Assertions.*;

class SimurailCompatibilityTest {
    private static final String PREFIX="com/crystaelix/simurail/";
    private static Object value(AnnotationNode a,String key){
        if(a.values!=null)for(int i=0;i<a.values.size();i+=2)if(a.values.get(i).equals(key))return a.values.get(i+1);
        return null;
    }
    private static ClassNode read(InputStream input)throws Exception{
        assertNotNull(input);try(input){var node=new ClassNode();new ClassReader(input).accept(node,0);return node;}
    }
    @Test void cacheBoundsHookCoversBoth016PositionCalls()throws Exception{
        String modern=System.getProperty("omiya.simurailJar");
        org.junit.jupiter.api.Assumptions.assumeTrue(modern!=null,"Pass omiyaSimurailJar for the 0.1.6 release");
        var mixin=read(getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/mixin/turnout/SimurailSlipCacheMixin.class"));
        Set<String> targets=new HashSet<>();
        for(var method:mixin.methods)if(method.visibleAnnotations!=null)for(var annotation:method.visibleAnnotations)
            if(annotation.desc.endsWith("/WrapOperation;")&&value(annotation,"at") instanceof List<?> ats)
                for(var at:ats)targets.add((String)value((AnnotationNode)at,"target"));
        var path=Path.of(modern);try(var jar=new JarFile(path.toFile())){
            var cache=read(jar.getInputStream(jar.getJarEntry(PREFIX+"content/track/CurvedTrackSegmentCache.class")));
            var method=cache.methods.stream().filter(m->m.name.equals("addCurve")).findFirst().orElseThrow();int calls=0;
            for(var insn:method.instructions)if(insn instanceof MethodInsnNode call&&call.owner.equals(PREFIX+"api/math/CubicBezier3dc")&&call.name.equals("position")){
                calls++;assertTrue(targets.contains("L"+call.owner+";"+call.name+call.desc),"Unwrapped cache position call in "+path.getFileName()+": "+call.desc);
            }
            assertEquals(2,calls,"0.1.6 vector endpoint samples");
        }
    }
    @Test void both016CacheCallsAreRequired()throws Exception{
        var mixin=read(getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/mixin/turnout/SimurailSlipCacheMixin.class"));int handlers=0;
        for(var method:mixin.methods)if(method.name.startsWith("omiya$bounds")){
            var annotations=new ArrayList<AnnotationNode>();if(method.visibleAnnotations!=null)annotations.addAll(method.visibleAnnotations);if(method.invisibleAnnotations!=null)annotations.addAll(method.invisibleAnnotations);
            var wrap=annotations.stream().filter(a->a.desc.endsWith("/WrapOperation;")).findFirst().orElseThrow();
            assertEquals(2,value(wrap,"require"));assertEquals(2,value(wrap,"allow"));handlers++;
        }
        assertEquals(1,handlers);
    }

    @Test void contactHooksTargetDeclaredMembersAndActual016Calls()throws Exception{
        String modern=System.getProperty("omiya.simurailJar");
        org.junit.jupiter.api.Assumptions.assumeTrue(modern!=null,"Pass omiyaSimurailJar for the 0.1.6 release");
        var targets=Map.of(
            "SimurailCurveNodesMixin",PREFIX+"content/track/CurvedTrackSegment",
            "SimurailTrackSegmentMixin",PREFIX+"api/track/TrackSegment",
            "SimurailTrackSearchMixin",PREFIX+"content/track/TrackSegmentHelper",
            "SimurailSlipCacheMixin",PREFIX+"content/track/CurvedTrackSegmentCache",
            "SimurailSlipPlacementMixin",PREFIX+"content/bogey/PhysicsBogeyCurvePlacementPacket",
            "SimurailSlipMathMixin",PREFIX+"api/math/SimurailMath",
            "SimurailTurnoutMixin",PREFIX+"content/bogey/PhysicsBogeyAxle",
            "SimurailGraphLocationMixin","com/simibubi/create/content/trains/graph/TrackGraphHelper",
            "SimurailSlipLengthMixin","com/simibubi/create/content/trains/track/BezierConnection");
        try (var config=getClass().getResourceAsStream("/railxomiyaplus.mixins.json")) {
            assertNotNull(config);
            var json=com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(config,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            Set<String> registered=new HashSet<>();
            for(String section : List.of("mixins","client","server")) {
                if(!json.has(section)) continue;
                for(var element : json.getAsJsonArray(section)) {
                    String name=element.getAsString();
                    if(name.startsWith("turnout.Simurail")) registered.add(name.substring("turnout.".length()));
                }
            }
            assertEquals(targets.keySet(),registered,"Cover every registered optional turnout mixin");
        }
        try(var jar=new JarFile(modern)){
            for(var entry:targets.entrySet()){
                String target=entry.getValue();
                var mixin=read(getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/mixin/turnout/"+entry.getKey()+".class"));
                var declared=mixin.invisibleAnnotations.stream().filter(a->a.desc.endsWith("/Mixin;")).findFirst().orElseThrow();
                if (value(declared,"targets") instanceof List<?> names) assertEquals(List.of(target.replace('/','.')),names);
                else assertEquals(List.of(org.objectweb.asm.Type.getObjectType(target)),value(declared,"value"));
                // Simurail adds this method to Create before our lower-priority mixin runs.
                if(entry.getKey().equals("SimurailSlipLengthMixin"))target=PREFIX+"mixin/BezierConnectionMixin";
                var upstream=target.startsWith(PREFIX)?read(jar.getInputStream(jar.getJarEntry(target+".class")))
                    :read(getClass().getClassLoader().getResourceAsStream(target+".class"));
                for(var field:mixin.fields)if(field.visibleAnnotations!=null&&field.visibleAnnotations.stream().anyMatch(a->a.desc.endsWith("/Shadow;")))
                    assertTrue(upstream.fields.stream().anyMatch(f->f.name.equals(field.name)&&f.desc.equals(field.desc)),"Declared shadow field "+field.name);
                for(var method:mixin.methods)if(method.visibleAnnotations!=null)for(var annotation:method.visibleAnnotations){
                    if(annotation.desc.endsWith("/Shadow;"))assertTrue(upstream.methods.stream().anyMatch(m->m.name.equals(method.name)&&m.desc.equals(method.desc)),"Declared shadow method "+method.name);
                    if(!(value(annotation,"method") instanceof List<?> selectors))continue;
                    for(var selector:selectors){
                        String name=selector.toString();int signature=name.indexOf('(');
                        String methodName=signature<0?name:name.substring(0,signature);
                        String descriptor=signature<0?null:name.substring(signature);
                        var selected=upstream.methods.stream().filter(m->m.name.equals(methodName)&&(descriptor==null||m.desc.equals(descriptor))).toList();
                        assertFalse(selected.isEmpty(),"Missing target "+entry.getKey()+" -> "+name);
                        var ats=value(annotation,"at");
                        List<?> points=ats instanceof List<?> list?list:ats instanceof AnnotationNode a?List.of(a):List.of();
                        for(var point:points){
                            var at=(AnnotationNode)point;String callTarget=(String)value(at,"target");
                            if("NEW".equals(value(at,"value"))) {
                                var factory=org.objectweb.asm.Type.getMethodType(callTarget);
                                var owner=factory.getReturnType().getInternalName();
                                var constructor=org.objectweb.asm.Type.getMethodDescriptor(org.objectweb.asm.Type.VOID_TYPE,factory.getArgumentTypes());
                                long matches=selected.stream().flatMap(m->Arrays.stream(m.instructions.toArray()))
                                    .filter(i->i instanceof MethodInsnNode c && c.owner.equals(owner) && c.name.equals("<init>") && c.desc.equals(constructor)).count();
                                assertEquals(1,matches,"Graph-location constructor count");
                                continue;
                            }
                            if(!"INVOKE".equals(value(at,"value"))||callTarget==null)continue;
                            int calls=0;
                            for(var targetMethod:selected)for(var insn:targetMethod.instructions)if(insn instanceof MethodInsnNode call)
                                if(callTarget.equals("L"+call.owner+";"+call.name+call.desc))calls++;
                            int ordinal=value(at,"ordinal") instanceof Integer n?n:0;
                            if(value(at,"ordinal") instanceof Integer) {
                                assertEquals(3,calls,"XYZ search bounds");
                                for(var insn:selected.getFirst().instructions)if(insn instanceof MethodInsnNode call
                                    &&callTarget.equals("L"+call.owner+";"+call.name+call.desc) && ordinal--==0) {
                                    assertInstanceOf(FieldInsnNode.class,call.getPrevious());
                                    assertEquals(value(at,"ordinal").equals(0)?"x":"z",((FieldInsnNode)call.getPrevious()).name);
                                }
                            } else assertEquals(value(annotation,"require") instanceof Integer n?n.intValue():1,calls,entry.getKey()+" -> "+callTarget);
                        }
                    }
                }
            }
        }
    }

    @Test void nativeBlockSearchAndGraphTransitionUseEightArgumentConstructor() throws Exception {
        String path=System.getProperty("omiya.simurailJar");
        org.junit.jupiter.api.Assumptions.assumeTrue(path!=null);
        String node="Lcom/simibubi/create/content/trains/graph/TrackNodeLocation;";
        String descriptor="("+node+node+"DDZZLorg/joml/Vector3dc;Lcom/simibubi/create/content/trains/track/TrackMaterial;)V";
        String owner=PREFIX+"content/track/StraightTrackSegment";
        try(var jar=new JarFile(path)) {
            var straight=read(jar.getInputStream(jar.getJarEntry(owner+".class")));
            assertTrue(straight.methods.stream().anyMatch(m->m.name.equals("<init>") && m.desc.equals(descriptor)));
            var helper=read(jar.getInputStream(jar.getJarEntry(PREFIX+"content/track/TrackSegmentHelper.class")));
            for(String name:List.of("findBlockTrackSegment","fromTrackEdge")) {
                var m=helper.methods.stream().filter(it->it.name.equals(name)).findFirst().orElseThrow();
                assertEquals(1,Arrays.stream(m.instructions.toArray()).filter(i->i instanceof MethodInsnNode c
                    &&c.owner.equals(owner)&&c.name.equals("<init>")&&c.desc.equals(descriptor)).count(),name);
            }
        }
    }
}
