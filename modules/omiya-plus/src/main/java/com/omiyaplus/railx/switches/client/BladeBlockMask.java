package com.omiyaplus.railx.switches.client;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Immutable composed mask, safe for chunk workers. Collection runs only on the client thread. */
public record BladeBlockMask(BlockPos pos, List<RailRule> rules, List<RailRule> steel, List<FlangeCut> cuts,Set<List<Integer>> sleeperFaces,
                             Map<List<Integer>,List<BakedQuad>> baked) {
    public BladeBlockMask { rules = List.copyOf(rules); steel = List.copyOf(steel); cuts = List.copyOf(cuts); }
    public BladeBlockMask(BlockPos pos,List<RailRule> rules,List<RailRule> steel,List<FlangeCut> cuts,Set<List<Integer>> sleepers){this(pos,rules,steel,cuts,sleepers,Map.of());}
    static BladeBlockMask cached(BlockPos pos,Map<List<Integer>,List<BakedQuad>> baked){return new BladeBlockMask(pos,List.of(),List.of(),List.of(),Set.of(),Map.copyOf(baked));}
    static List<Integer> key(BakedQuad quad){return java.util.Arrays.stream(quad.getVertices()).boxed().toList();}
    public BladeBlockMask(BlockPos pos, List<RailRule> rules) { this(pos, rules, rules, List.of()); }
    public BladeBlockMask(BlockPos pos,List<RailRule> rules,List<RailRule> steel,List<FlangeCut> cuts){this(pos,rules,steel,cuts,Set.of());}
    public BladeBlockMask(BlockPos pos, BladePath path) { this(pos, List.of(new RailRule(path, 0, path.length, null, true, List.of()))); }
    public List<BakedQuad> filter(List<BakedQuad> quads, BladeMesh removed) {
        List<BakedQuad> kept = new ArrayList<>();
        if(!baked.isEmpty()&&removed==null){for(var quad:quads)kept.addAll(baked.getOrDefault(key(quad),List.of(quad)));return kept;}
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        if (removed != null) {
            var polygons = quads.stream().filter(q -> !q.isTinted()&&!sleeperFaces.contains(SleeperGeometry.key(q))).map(q -> BladeMesh.read(q, null, origin))
                .filter(p -> steel.stream().anyMatch(r -> r.matches(p))).toList();
            var remaining = RailRule.partitionSolid(polygons, rules, cuts, removed);
            if (!cuts.isEmpty()) remaining.forEach(removed::addStatic);
        }
        for (BakedQuad quad : quads) {
            if(sleeperFaces.contains(SleeperGeometry.key(quad)))continue;
            if (quad.isTinted()) { kept.add(quad); continue; }
            var vertices = BladeMesh.read(quad, null, origin);
            if (!steel.stream().anyMatch(r -> r.matches(vertices))) { kept.add(quad); continue; }
            if (!cuts.isEmpty()) continue;
            var parts = RailRule.partition(vertices, rules, false, null);
            if (parts.size() == 1 && parts.getFirst() == vertices) kept.add(quad);
            else for (var part : parts) BladeMesh.bake(kept, part, quad, origin);
        }
        return kept;
    }
}
