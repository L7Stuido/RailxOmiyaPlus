package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Three passes: running-rail intersections, reserved channels, then free auxiliary intervals. */
final class TurnoutLayout {
    // bladeLength is the heel station, not the length of [0, heel]. Central
    // double slips have a long fixed lead before bladeStart.
    record Track(RailRoute route, double limit, double width, double gap, double bladeLength, int bladeSide, String junction, double gaugeHalf, double bladeStart) {
        Track(RailRoute route, double limit, double width, double gap, double bladeLength, int bladeSide, String junction, double gaugeHalf) {
            this(route, limit, width, gap, bladeLength, bladeSide, junction, gaugeHalf, 0);
        }
        Track(RailRoute route, double limit, double width, double gap, double bladeLength, int bladeSide, String junction) {
            this(route, limit, width, gap, bladeLength, bladeSide, junction, route.gaugeHalf);
        }
        Track(RailRoute route, double limit, double width, double gap, double bladeLength) {
            this(route, limit, width, gap, bladeLength, 0, null, route.gaugeHalf);
        }
        boolean moving(double station, double margin) {
            return bladeLength > bladeStart && station >= bladeStart - margin && station <= bladeLength + margin;
        }
    }
    record Segment(Track track, int side, double from, double to, Vec3 a, Vec3 b) {}
    record Crossing(Segment a, double sa, Segment b, double sb, double extent) {}
    record Piece(Track track, int side, double from, double to, boolean flareStart, boolean flareEnd) {
        Piece(Track track, int side, double from, double to) { this(track, side, from, to, true, true); }
        Vec3 center(double distance) {
            var f = track.route.at(distance);
            double tip = Math.min(flareStart ? distance - from : 10, flareEnd ? to - distance : 10);
            // A blade end is only a small horizontal lead-in. The previous
            // 0.22m flare made the last sampled section visibly overshoot the
            // fixed rail, especially at a frog shared by two turnouts.
            double inset = 2 * track.width + track.gap + 0.035;
            // Both inward guards must fit even where their exposed ends flare.
            double flare = Math.min(.12, Math.max(0, track.gaugeHalf-inset-track.width-.012))
                * BladeAnimation.smooth(1 - tip / 0.8);
            inset += flare;
            return f.center().add(f.right().scale(side * (track.gaugeHalf - inset)));
        }
    }
    record Plan(List<FlangeCut> cuts, List<Piece> pieces, List<Crossing> crossings,TurnoutAssembly assembly) {}
    static Plan plan(List<Track> tracks) {
        return plan(tracks, 3);
    }
    static Plan plan(List<Track> tracks, double joinDistance) {
        Map<Long, List<Segment>> cells = new HashMap<>();
        Set<String> seen = new HashSet<>(); List<Crossing> crossings = new ArrayList<>();
        RailClearance occupancy = new RailClearance();
        for (Track track : tracks) for (int side : new int[] {-1, 1}) for (double from = 0; from < track.limit; from += 0.5) {
            double to = Math.min(from + 0.5, track.limit);
            var s = new Segment(track, side, from, to, track.route.rail(from, side), track.route.rail(to, side));
            occupancy.add(s.a, s.b, track.width);
            var box = new net.minecraft.world.phys.AABB(s.a, s.b).inflate(0.05);
            Set<Segment> checked = new HashSet<>();
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX / 2, box.minY / 2, box.minZ / 2),
                BlockPos.containing(box.maxX / 2, box.maxY / 2, box.maxZ / 2))) {
                var bucket = cells.computeIfAbsent(pos.asLong(), ignored -> new ArrayList<>());
                for (Segment other : bucket) if (other.track != track && checked.add(other)) {
                    Crossing crossing = intersect(s, other);
                    if (crossing != null && seen.add(key(crossing))) crossings.add(crossing);
                }
                bucket.add(s);
            }
        }
        List<FlangeCut> cuts = new ArrayList<>(); List<Piece> candidates = new ArrayList<>();
        var assembly=new TurnoutAssembly(tracks);
        for (Crossing c : crossings) {
            double sine = c.a.b.subtract(c.a.a).normalize().cross(c.b.b.subtract(c.b.a).normalize()).length();
            double channel = (2*Math.max(c.a.track.width,c.b.track.width)+Math.max(c.a.track.gap,c.b.track.gap)+.03)/sine+.05;
            var protectedRoutes=assembly.sharedMovingRoutes(c.a.track,c.b.track);
            approach(c.a, c.sa, c.extent, channel, cuts, candidates,protectedRoutes,assembly.physicalRoutes(c.a.track));
            approach(c.b, c.sb, c.extent, channel, cuts, candidates,protectedRoutes,assembly.physicalRoutes(c.b.track));
        }
        cuts = new ArrayList<>(new LinkedHashSet<>(cuts));
        cuts.forEach(occupancy::reserve);
        List<Piece> pieces = new ArrayList<>();
        candidates = mergeCandidates(candidates, occupancy, joinDistance);
        candidates = outsideMovingIntervals(candidates, tracks);
        candidates.sort(Comparator.comparingDouble((Piece p) -> p.to - p.from).reversed());
        for (Piece candidate : candidates) allocate(candidate, occupancy, pieces, 0);
        return new Plan(List.copyOf(cuts), List.copyOf(pieces), List.copyOf(crossings),assembly);
    }
    private static List<Piece> outsideMovingIntervals(List<Piece> candidates,List<Track> tracks) {
        Map<Track,List<GuardNetwork.Interval>> blocked=new IdentityHashMap<>();
        List<Piece> result=new ArrayList<>();
        for(var candidate:candidates) {
            var intervals=blocked.computeIfAbsent(candidate.track,t->{
                List<GuardNetwork.Interval> mapped=new ArrayList<>();
                for(var other:tracks)if(other.bladeLength>other.bladeStart&&(other==t||TurnoutAssembly.samePhysicalRoute(t,other))) {
                    var interval=GuardNetwork.map(new GuardNetwork.Interval(other,other.bladeSide,other.bladeStart,other.bladeLength),t);
                    if(interval!=null)mapped.add(interval);
                }
                return mapped;
            });
            List<Piece> remaining=List.of(candidate);
            for(var interval:intervals) {
                List<Piece> next=new ArrayList<>();double from=interval.from()-.35,to=interval.to()+.35;
                for(var p:remaining) {
                    if(p.to<=from||p.from>=to){next.add(p);continue;}
                    addCandidate(next,p.track,p.side,p.from,Math.min(p.to,from));
                    addCandidate(next,p.track,p.side,Math.max(p.from,to),p.to);
                }
                remaining=next;
            }
            result.addAll(remaining);
        }
        return result;
    }
    static List<Piece> mergeCandidates(List<Piece> input, RailClearance occupancy, double maxGap) {
        List<Piece> canonical = new ArrayList<>();
        for (Piece p : input) {
            for (Piece existing : canonical) {
                if (p.track == existing.track) break;
                var route = existing.track.route;
                var a = route.project(p.track.route.at(p.from).center()); var b = route.project(p.track.route.at(p.to).center());
                double middle = (p.from + p.to) / 2; var m = route.project(p.track.route.at(middle).center());
                if (Math.min(a.distance(), b.distance()) < 0 || Math.max(a.distance(), b.distance()) > existing.track.limit
                    || Math.abs(p.track.width - existing.track.width) > .001 || Math.abs(p.track.gap - existing.track.gap) > .001
                    || a.center().distanceTo(p.track.route.at(p.from).center()) > .02 || b.center().distanceTo(p.track.route.at(p.to).center()) > .02
                    || m.center().distanceTo(p.track.route.at(middle).center()) > .02 || Math.abs(a.forward().dot(p.track.route.at(p.from).forward())) < .999) continue;
                boolean same = true;
                for (double s = p.from; s <= p.to; s += .5) {
                    var f = p.track.route.at(s); var projected = route.project(f.center());
                    if (projected.center().distanceTo(f.center()) > .02 || Math.abs(projected.forward().dot(f.forward())) < .999) { same = false; break; }
                }
                if (!same) continue;
                int side = p.side * (a.forward().dot(p.track.route.at(p.from).forward()) > 0 ? 1 : -1);
                p = new Piece(existing.track, side, Math.min(a.distance(), b.distance()), Math.max(a.distance(), b.distance())); break;
            }
            canonical.add(p);
        }
        canonical.sort(Comparator.comparingDouble(Piece::from));
        List<Piece> merged = new ArrayList<>();
        for (Piece p : canonical) {
            boolean joined = false;
            for (int i = 0; i < merged.size(); i++) {
                var a = merged.get(i); if (a.track != p.track || a.side != p.side) continue;
                double gap = p.from - a.to;
                if (gap > maxGap) continue;
                if (gap > 0 && a.track.bladeLength > a.track.bladeStart
                    && p.from >= a.track.bladeStart-.35 && a.to <= a.track.bladeLength+.35) continue;
                // A small gap must also belong to the same local crossing neighbourhood.
                double shorter = Math.min(a.to - a.from, p.to - p.from);
                if (gap > Math.min(maxGap, shorter * .75)) continue;
                Piece combined = new Piece(a.track, a.side, Math.min(a.from, p.from), Math.max(a.to, p.to));
                boolean clear = true;
                if (gap > 0) for (double s = a.to - .65; s < p.from + .65; s += .125)
                    if (!occupancy.free(combined.center(s), combined.center(s + .125), combined.track.width + .003)) { clear = false; break; }
                if (!clear) continue;
                merged.set(i, combined); joined = true; break;
            }
            if (!joined) merged.add(p);
        }
        return merged;
    }
    private static String key(Crossing c) {
        Vec3 p = c.a.track.route.rail(c.sa, c.a.side);
        String a = direction(c.a.b.subtract(c.a.a)), b = direction(c.b.b.subtract(c.b.a));
        return Math.round(p.x * 16) + "," + Math.round(p.y * 16) + "," + Math.round(p.z * 16) + ":"
            + (a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a);
    }
    private static String direction(Vec3 v) {
        v = v.normalize(); if (v.x < -1e-6 || Math.abs(v.x) < 1e-6 && v.z < 0) v = v.scale(-1);
        return Math.round(v.x * 64) + "," + Math.round(v.y * 64) + "," + Math.round(v.z * 64);
    }
    static Crossing intersect(Segment a, Segment b) {
        Vec3 u = a.b.subtract(a.a), v = b.b.subtract(b.a);
        var fa = a.track.route.at((a.from + a.to) / 2); var fb = b.track.route.at((b.from + b.to) / 2);
        if (fa.up().dot(fb.up()) < 0.97) return null;
        double denominator = u.cross(v).dot(fa.up());
        double sine = Math.abs(denominator) / (u.length() * v.length());
        if (sine < 0.035) return null;
        Vec3 delta = b.a.subtract(a.a);
        double t = delta.cross(v).dot(fa.up()) / denominator, q = delta.cross(u).dot(fa.up()) / denominator;
        if (t < -1e-6 || t > 1 + 1e-6 || q < -1e-6 || q > 1 + 1e-6) return null;
        if (a.a.lerp(a.b, t).distanceToSqr(b.a.lerp(b.b, q)) > 0.0025) return null;
        double sa = a.from + t * (a.to - a.from), sb = b.from + q * (b.to - b.from);
        if (sa < 0.25 || sb < 0.25) return null;
        return new Crossing(a, sa, b, sb, Math.max(1.5, (2 * Math.max(a.track.width, b.track.width)
            + Math.max(a.track.gap, b.track.gap) + 0.1) / sine + 0.5));
    }
    private static void approach(Segment s, double distance, double extent, double channelReach, List<FlangeCut> cuts, List<Piece> candidates,Set<RailRoute> protectedRoutes,Set<RailRoute> sourceRoutes) {
        // The guard approach length is not the flange-channel length. Extending
        // every channel another 1.5m cut away the fixed heel on short turnouts.
        double from = Math.max(0, distance - channelReach), to = Math.min(s.track.limit, distance + channelReach);
        // Short prisms follow the actual curve instead of cutting a long straight trench through nearby rails.
        for (double d = from; d < to; d += 0.5) {
            double end = Math.min(to, d + 0.5), mid = (d + end) / 2;
            var f = s.track.route.at(mid);
            cuts.add(new FlangeCut(s.track.route.rail(mid, s.side), f.forward(), f.right().scale(-s.side), f.up(),
                (end - d) / 2 + 0.015, s.track.width, s.track.width + s.track.gap).protecting(protectedRoutes).beside(sourceRoutes));
        }
        for (int side : new int[] {-s.side, s.side}) {
            // Central toes clip the candidate at bladeStart. Shortening the
            // crossed side again could leave <0.8m and discard an otherwise
            // clear approach guard. Use the same local reach on both sides.
            double reach = side == s.side && s.track.bladeStart == 0 ? extent * 0.75 : extent;
            double start = Math.max(.35, distance - reach);
            double end = Math.min(s.track.limit, distance + reach);
            if (s.track.bladeLength > s.track.bladeStart) {
                // Keep the fixed approach as well as the heel continuation.
                // Splitting before canonicalisation also preserves both ends
                // when a crossing was discovered through the reverse route.
                addCandidate(candidates,s.track,side,start,Math.min(end,s.track.bladeStart-.35));
                addCandidate(candidates,s.track,side,Math.max(start,s.track.bladeLength+.35),end);
            } else addCandidate(candidates,s.track,side,start,end);
        }
    }
    private static void addCandidate(List<Piece> pieces,Track track,int side,double from,double to) {
        if(to-from>=.8)pieces.add(new Piece(track,side,from,to));
    }
    private static void allocate(Piece p, RailClearance occupancy, List<Piece> accepted, int depth) {
        int count = Math.max(1, (int) Math.ceil((p.to - p.from) / 0.125));
        double step = (p.to - p.from) / count;
        List<double[]> runs = new ArrayList<>(); double start = Double.NaN;
        for (int i = 0; i < count; i++) {
            double a = p.from + i * step, b = p.from + (i + 1) * step;
            if (occupancy.free(p.center(a), p.center(b), p.track.width + 0.003)) {
                if (Double.isNaN(start)) start = a;
            } else if (!Double.isNaN(start)) { runs.add(new double[] {start, a}); start = Double.NaN; }
        }
        if (!Double.isNaN(start)) runs.add(new double[] {start, p.to});
        if (runs.size() == 1 && runs.getFirst()[0] == p.from && runs.getFirst()[1] == p.to) {
            accepted.add(p);
            for (int i = 0; i < count; i++) occupancy.add(p.center(p.from + i * step), p.center(p.from + (i + 1) * step), p.track.width);
        } else if (depth < 3) for (double[] run : runs) if (run[1] - run[0] >= 0.8)
            allocate(new Piece(p.track, p.side, run[0], run[1]), occupancy, accepted, depth + 1);
    }
}
