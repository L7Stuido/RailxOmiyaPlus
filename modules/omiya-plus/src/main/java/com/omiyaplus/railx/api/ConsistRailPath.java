package com.omiyaplus.railx.api;

import com.google.gson.*;
import com.omiyaplus.railx.switches.TurnoutIds;
import com.omiyaplus.railx.switches.TurnoutState;
import com.omiyaplus.railx.switches.TurnoutStateInbox;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.*;
import java.util.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Read-only centreline query for vehicle placement. Call on the level's owning thread. */
public final class ConsistRailPath {
    private static final Gson JSON = new Gson();
    private static final double EPSILON = 1e-5;
    private record Hit(RailGeometry rail, double t, double distance, double alignment) {
        TrackNode endpoint() {
            if (t < EPSILON) return rail.edge.node1;
            if (t > 1 - EPSILON) return rail.edge.node2;
            return null;
        }
    }
    private record Point(double x, double y, double z, double dx, double dy, double dz,
                         double ux, double uy, double uz, String edge) {}
    private record Target(int index, double distance) {}

    private ConsistRailPath() {}

    public static String sample(Level level, String requestJson) {
        if (level == null) return error("请先进入世界");
        if (!level.isClientSide && (level.getServer() == null || !level.getServer().isSameThread()))
            return error("请在服务器主线程取样");
        var manager = Create.RAILWAYS.sided(level);
        if (manager == null || manager.trackNetworks == null) return error("轨网尚未加载");
        return sample(level.dimension(), manager.trackNetworks.values(), level.isClientSide, requestJson);
    }

    static String sample(ResourceKey<Level> dimension, Collection<TrackGraph> graphs, boolean client, String json) {
        try {
            if (json == null || json.length() > 262144) return error("轨道取样请求为空或过长");
            var root = JsonParser.parseString(json);
            if (!root.isJsonObject()) return error("需要轨道取样对象");
            var request = root.getAsJsonObject();
            var click = new Vec3(number(request.get("x")), number(request.get("y")), number(request.get("z")));
            var heading = new Vec3(number(request.get("dx")), 0, number(request.get("dz"))).normalize();
            if (!(heading.lengthSqr() > .99)) return error("请指定车头的水平方向");
            if (!request.has("distances") || !request.get("distances").isJsonArray()) return error("请提供沿轨距离数组");
            var offsets = request.getAsJsonArray("distances");
            if (offsets.isEmpty() || offsets.size() > 8192) return error("每次可取 1 至 8192 个点");
            List<Target> targets = new ArrayList<>(offsets.size());
            for (int i = 0; i < offsets.size(); i++) {
                double distance = number(offsets.get(i));
                if (Math.abs(distance) > 16384) return error("取样距离超过 16384 格");
                targets.add(new Target(i, distance));
            }
            targets.sort(Comparator.comparingDouble(target -> Math.abs(target.distance)));
            Hit hit = pick(dimension, graphs, client, click, heading);
            Point[] points = new Point[targets.size()];
            Map<String, TurnoutState> states = Map.of();
            if (client) {
                var snapshot = TurnoutStateInbox.get();
                if (snapshot.dimension().equals(dimension.location().toString())) states = snapshot.states();
            }
            walk(hit, targets, points, states, 1);
            walk(hit, targets, points, states, -1);
            return JSON.toJson(Map.of("ok", true, "points", points, "graph", hit.rail.graph.id.toString()));
        } catch (JsonParseException | NumberFormatException e) {
            return error("轨道取样 JSON 格式错误");
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        }
    }

    private static double number(JsonElement element) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()
                || !Double.isFinite(element.getAsDouble())) throw new IllegalArgumentException("坐标、方向和距离须为有限数字");
        return element.getAsDouble();
    }

    private static String error(String message) {
        return JSON.toJson(Map.of("ok", false, "error", message));
    }

    private static Hit pick(ResourceKey<Level> dimension, Collection<TrackGraph> graphs, boolean client,
                            Vec3 click, Vec3 heading) {
        List<Hit> hits = new ArrayList<>();
        for (TrackGraph graph : graphs) {
            var index = graph instanceof RailPickIndex.Owner owner ? owner.omiya$railPickIndex() : new RailPickIndex();
            for (var edge : index.nearby(graph, dimension, client, click)) {
                var rail = new RailGeometry(graph, edge);
                double t = rail.project(click);
                double distance = rail.position(t).distanceTo(click);
                if (distance <= RailPickIndex.RADIUS)
                    hits.add(new Hit(rail, t, distance, rail.tangent(t).dot(heading)));
            }
        }
        if (hits.isEmpty()) throw new IllegalArgumentException("点击位置 " + RailPickIndex.RADIUS + " 格内没有可用轨道");
        double nearest = hits.stream().mapToDouble(Hit::distance).min().orElseThrow();
        hits.removeIf(hit -> hit.distance > nearest + .001);
        hits.sort(Comparator.comparingDouble((Hit hit) -> -Math.abs(hit.alignment)).thenComparing(hit -> hit.rail.id));
        Hit first = hits.getFirst();
        for (int i = 1; i < hits.size(); i++) {
            Hit other = hits.get(i);
            if (Math.abs(first.alignment) - Math.abs(other.alignment) > .01) break;
            if (first.endpoint() == null || first.endpoint() != other.endpoint())
                throw new IllegalArgumentException("附近有多条等距轨道，请靠近目标股道重新选择");
        }
        // At a toe start on the unique approach so continuation always passes the switch check.
        var node = first.endpoint();
        if (node != null && first.rail.graph.getConnectionsFrom(node).size() > 2) {
            Hit approach = null;
            for (var hit : hits) {
                if (hit.endpoint() != node) continue;
                var outward = hit.rail.tangent(hit.t).scale(hit.t < .5 ? 1 : -1);
                boolean shared = hits.stream().anyMatch(other -> other != hit && other.endpoint() == node
                        && outward.dot(other.rail.tangent(other.t).scale(other.t < .5 ? 1 : -1)) > .875);
                if (!shared && Math.abs(hit.alignment) > .5) {
                    if (approach != null) throw new IllegalArgumentException("请避开交叉节点选择放车位置");
                    approach = hit;
                }
            }
            if (approach == null) throw new IllegalArgumentException("请在道岔前后选择明确的股道");
            return approach;
        }
        // A broadside view has no reliable forward component. Use the viewer's
        // right along this rail, so reversing the requested heading still flips it.
        if (Math.abs(first.alignment) < .01) {
            var right = new Vec3(-heading.z, 0, heading.x);
            return new Hit(first.rail, first.t, first.distance, first.rail.tangent(first.t).dot(right));
        }
        return first;
    }

    private static TrackEdge reverse(TrackGraph graph, TrackEdge edge) {
        TrackEdge back = graph.getConnectionsFrom(edge.node2).get(edge.node1);
        if (back == null) throw new IllegalArgumentException("轨道反向连接缺失，请重新选择");
        return back;
    }

    private static TrackEdge next(TrackGraph graph, TrackEdge incoming, Map<String, TurnoutState> states) {
        TrackNode node = incoming.node2;
        var exits = graph.getConnectionsFrom(node);
        var state = states.isEmpty() ? null : states.get(TurnoutIds.node(node.getLocation()));
        TrackEdge selected = null;
        for (var edge : exits.values()) {
            if (edge.node2 == incoming.node1 || !RailPickIndex.usable(edge, node.getLocation().getDimension())) continue;
            // SIG checks the whole route. Steam 'n' Rails checks the outgoing edge only,
            // so also test the reverse transition when tracing from a branch to the stem.
            if (!incoming.canTravelTo(edge)) continue;
            if (exits.size() > 2 && !reverse(graph, edge).canTravelTo(reverse(graph, incoming))) continue;
            if (state != null && !permitted(state, incoming, edge)) continue;
            if (selected != null) throw new IllegalArgumentException("道岔分支未确定，请先选择并锁定进路");
            selected = edge;
        }
        if (selected == null) throw new IllegalArgumentException("轨道长度不足、连接中断或道岔进路受限");
        if (incoming.getPosition(graph, 1).distanceToSqr(selected.getPosition(graph, 0)) > .001 * .001)
            throw new IllegalArgumentException("轨道接头有高差或错位，请检查连接");
        return selected;
    }

    private static boolean permitted(TurnoutState state, TrackEdge incoming, TrackEdge outgoing) {
        String a = TurnoutIds.edge(incoming), b = TurnoutIds.edge(outgoing);
        if (state.conflict() || state.blocked().contains(a) || state.blocked().contains(b)) return false;
        if (!state.route().isEmpty()) return state.route().equals(TurnoutIds.route(a, b));
        return state.selected().isEmpty() || state.selected().contains(a) || state.selected().contains(b);
    }

    private static void walk(Hit hit, List<Target> targets, Point[] points, Map<String, TurnoutState> states, int sign) {
        var rail = hit.rail;
        var graph = rail.graph;
        int direction = hit.alignment > 0 ? sign : -sign;
        double origin = rail.distance(hit.t);
        double remaining = direction > 0 ? rail.length - origin : origin;
        Set<String> visited = new HashSet<>();
        visited.add(rail.id);
        for (var target : targets) {
            if ((target.distance < 0) != (sign < 0)) continue;
            double offset = Math.abs(target.distance);
            while (offset > remaining + EPSILON) {
                TrackEdge current = direction > 0 ? rail.edge : reverse(graph, rail.edge);
                var next = next(graph, current, states);
                rail = new RailGeometry(graph, next);
                if (!visited.add(rail.id)) throw new IllegalArgumentException("取样距离使线路重复经过同一轨段");
                direction = 1;
                remaining += rail.length;
            }
            double t = rail.parameter(direction > 0 ? rail.length - (remaining - offset) : remaining - offset);
            var pos = rail.position(t);
            var forward = rail.tangent(t).scale(sign * direction);
            var up = rail.up(t, forward);
            points[target.index] = new Point(pos.x, pos.y, pos.z, forward.x, forward.y, forward.z, up.x, up.y, up.z, rail.id);
        }
    }
}
