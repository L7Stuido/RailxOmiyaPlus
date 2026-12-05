package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.switches.BladeAnimation;
import net.minecraft.world.phys.Vec3;

/** Cached route frames and clearance-constrained deformation in the local track plane. */
public final class BladePath {
    /** Kept for compatibility with test fixtures that create synthetic routes. */
    public static final double GAUGE_HALF = TrackGauge.STANDARD_HALF;
    public final RailRoute route;
    public final double length, halfWidth, gap, throwDistance;
    public final double start;
    public final int side;
    private final RailRoute sibling;
    private final double toeOffset;
    BladePath(Vec3[] points, Vec3[] rights, double length, int side) {
        this(new RailRoute(points, rights), null, length, side, 0.13125, 0.14, 0.2);
    }
    public BladePath(RailRoute route, RailRoute sibling, double length, int side, double width, double gap, double throwDistance) {
        this(route,sibling,length,side,width,gap,throwDistance,0);
    }
    public BladePath(RailRoute route, RailRoute sibling, double length, int side, double width, double gap, double throwDistance,double start) {
        this(route, sibling, length, side, width, gap, throwDistance, start, 0);
    }
    private BladePath(RailRoute route, RailRoute sibling, double length, int side, double width, double gap,
                      double throwDistance, double start, double toeOffset) {
        this.toeOffset = toeOffset;
        this.route = route; this.sibling = sibling; this.length = length; this.side = side;
        this.halfWidth = width; this.gap = gap; this.throwDistance = throwDistance;
        this.start=start;
    }
    BladePath startingAt(double toe) {
        var frame = route.at(toe);
        var tip = route.rail(toe, side);
        var stock = sibling.rail(sibling.project(tip).distance(), side);
        // A shortened tongue starts where the two routes already diverge.
        // Its closed tip still seats against the stock rail.
        double offset = stock.subtract(tip).dot(frame.right());
        return new BladePath(route, sibling, start + length - toe, side, halfWidth, gap, throwDistance, toe, offset);
    }
    BladePath seated(double correction) {
        return new BladePath(route,sibling,length,side,halfWidth,gap,throwDistance,start,toeOffset+correction);
    }
    public RailRoute.Frame project(Vec3 world) { return route.project(world); }
    public Motion motion(Vec3 world) {
        // On a curve, nearest-polyline projection can put an offset rail's heel
        // slightly before its own station. The actual heel plane is fixed.
        var f = project(world);
        double distance=f.distance()-start;
        if(distance>=length-.05){
            var heel=route.at(start+length);
            if(world.subtract(heel.center()).dot(heel.forward())>=-1e-8)return new Motion(world,Vec3.ZERO);
        }
        double envelope = BladeAnimation.envelope(distance, length);
        double across = world.subtract(f.center()).dot(f.right()) - side * route.gaugeHalf;
        double taper = 0.06 + 0.94 * BladeAnimation.smooth(Math.max(0, distance) / (length * 0.75));
        double inset = halfWidth * 1.06 * envelope;
        double opening = throwDistance * envelope;
        if (sibling != null && distance >= 0 && distance < length) {
            var other = sibling.project(f.center());
            double separation = Math.abs(other.center().subtract(f.center()).dot(f.right()));
            inset = Math.max(inset, halfWidth * (1 + taper) - separation);
            opening = Math.max(opening, halfWidth * (1 + taper) + gap - separation - inset);
        }
        double resting = across * (taper - 1) - side * inset + toeOffset * envelope;
        return new Motion(world.add(f.right().scale(resting)), f.right().scale(-side * Math.max(0, opening) / throwDistance));
    }
    public record Motion(Vec3 closed, Vec3 openDirection) {}
}
