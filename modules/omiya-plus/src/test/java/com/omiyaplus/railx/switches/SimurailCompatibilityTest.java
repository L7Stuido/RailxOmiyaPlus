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
    @Test void cacheBoundsHookCoversBoth1023PositionCalls()throws Exception{
        String modern=System.getProperty("omiya.simurailJar");
        org.junit.jupiter.api.Assumptions.assumeTrue(modern!=null,"Pass omiyaSimurailJar for the 1023 fixture");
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
            assertEquals(2,calls,"1023 vector endpoint samples");
        }
    }
    @Test void both1023CacheCallsAreRequired()throws Exception{
        var mixin=read(getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/mixin/turnout/SimurailSlipCacheMixin.class"));int handlers=0;
        for(var method:mixin.methods)if(method.name.startsWith("omiya$bounds")){
            var annotations=new ArrayList<AnnotationNode>();if(method.visibleAnnotations!=null)annotations.addAll(method.visibleAnnotations);if(method.invisibleAnnotations!=null)annotations.addAll(method.invisibleAnnotations);
            var wrap=annotations.stream().filter(a->a.desc.endsWith("/WrapOperation;")).findFirst().orElseThrow();
            assertEquals(2,value(wrap,"require"));assertEquals(2,value(wrap,"allow"));handlers++;
        }
        assertEquals(1,handlers);
    }

    @Test void contactHooksTargetDeclaredMembersAndActual1023Calls()throws Exception{
        String modern=System.getProperty("omiya.simurailJar");
        org.junit.jupiter.api.Assumptions.assumeTrue(modern!=null,"Pass omiyaSimurailJar for the 1023 fixture");
        var targets=Map.of("SimurailCurveNodesMixin","CurvedTrackSegment",
            "SimurailTrackSegmentMixin","TrackSegment","SimurailTrackSearchMixin","TrackSegmentHelper");
        try(var jar=new JarFile(modern)){
            for(var entry:targets.entrySet()){
                var upstream=read(jar.getInputStream(jar.getJarEntry(PREFIX+"content/track/"+entry.getValue()+".class")));
                var mixin=read(getClass().getClassLoader().getResourceAsStream("com/omiyaplus/railx/mixin/turnout/"+entry.getKey()+".class"));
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
                            if(!"INVOKE".equals(value(at,"value"))||callTarget==null)continue;
                            int calls=0;
                            for(var targetMethod:selected)for(var insn:targetMethod.instructions)if(insn instanceof MethodInsnNode call)
                                if(callTarget.equals("L"+call.owner+";"+call.name+call.desc))calls++;
                            int ordinal=value(at,"ordinal") instanceof Integer n?n:0;
                            assertTrue(calls>ordinal,"Missing invocation ordinal "+ordinal+": "+entry.getKey()+" -> "+callTarget);
                        }
                    }
                }
            }
        }
    }
}
