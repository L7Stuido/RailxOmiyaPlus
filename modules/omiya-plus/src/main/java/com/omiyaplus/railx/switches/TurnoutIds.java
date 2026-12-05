package com.omiyaplus.railx.switches;

import com.simibubi.create.content.trains.graph.*;
import net.minecraft.world.phys.Vec3;

/** Same stable node/edge names as OmiyaSignals, without linking that optional mod. */
public final class TurnoutIds {
    private TurnoutIds() {}
    public static String node(TrackNodeLocation p) {
        return (p.getDimension() == null ? "unknown" : p.getDimension().location()) + "@"
            + p.getX() + "," + p.getY() + "," + p.getZ() + "," + p.yOffsetPixels;
    }
    public static String edge(TrackEdge e) { return edge(node(e.node1.getLocation()), node(e.node2.getLocation())); }
    public static String edge(String a, String b) { return a.compareTo(b) <= 0 ? a + "~" + b : b + "~" + a; }
    public static String route(String a, String b) { return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a; }
    public static boolean containsEdge(String route, String edge) {
        int split = route.indexOf('|');
        return split >= 0 && (route.substring(0, split).equals(edge) || route.substring(split + 1).equals(edge));
    }
    public static boolean near(String node, String dimension, Vec3 player, double radius) {
        if (!node.startsWith(dimension + "@")) return false;
        try {
            String[] p = node.substring(dimension.length() + 1).split(",");
            return p.length == 4 && new Vec3(Integer.parseInt(p[0]) / 2.0,
                Integer.parseInt(p[1]) / 2.0 + Integer.parseInt(p[3]) / 16.0,
                Integer.parseInt(p[2]) / 2.0).distanceToSqr(player) <= radius * radius;
        } catch (NumberFormatException e) { return false; }
    }
}
