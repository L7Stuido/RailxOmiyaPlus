package com.omiyaplus.railx.client;

import com.omiyaplus.railx.config.TrainRollConfig;
import com.omiyaplus.railx.mixin.CarriageBogeyAccessor;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * Derives a visual roll from Create's replicated track graph; no motion state is changed.
 *
 * <p>RailX stores cant as the normal supplied to Create's {@code BezierConnection}.
 * Create then interpolates that normal along each {@code TrackEdge}.  This class reads that
 * existing client-side graph data instead of introducing a second network payload or a second
 * track representation.</p>
 *
 * <p>The roll calculation compares two vectors in the plane perpendicular to the train's travel
 * axis: the projection of world-up and the projection of the track normal.  The signed angle
 * between those projections is the bank angle.  This removes vertical grade from the roll value,
 * so a train on a purely ascending or descending track remains upright.</p>
 */
public final class TrainRoll {
	private static final double EPSILON = 1.0e-8;
	private static final Vec3 WORLD_UP = new Vec3(0.0, 1.0, 0.0);
	private TrainRoll() {}

	public static float getCarriageRollDegrees(CarriageContraptionEntity entity, float partialTick) {
		if (!isEnabled()) {
			return 0.0f;
		}

		Carriage carriage = entity.getCarriage();
		if (carriage == null || carriage.train == null || carriage.train.graph == null || carriage.train.derailed) {
			return 0.0f;
		}

		// Averaging both bogey points prevents a long carriage from snapping at a cant transition.
		Vec3 normal = averageNormals(
			carriage.train.graph,
			carriage.getLeadingPoint(),
			carriage.getTrailingPoint()
		);
		if (normal == null) {
			return 0.0f;
		}

		// Create places the carriage's longitudinal axis according to the assembly orientation.
		// The axis must be derived dynamically; a fixed local axis is wrong for north/south trains.
		Direction forwardDirection = entity.getInitialOrientation().getCounterClockWise();
		if (!forwardDirection.getAxis().isHorizontal()) {
			return 0.0f;
		}

		Vec3 localForward = new Vec3(
			forwardDirection.getStepX(),
			forwardDirection.getStepY(),
			forwardDirection.getStepZ()
		);
		return calculateRollDegrees(entity.applyRotation(localForward, partialTick), normal);
	}

	public static float getBogeyRollDegrees(CarriageBogey bogey) {
		if (!isEnabled()) {
			return 0.0f;
		}

		Carriage carriage = ((CarriageBogeyAccessor) bogey).railxOmiyaPlus$getCarriage();
		if (carriage == null || carriage.train == null || carriage.train.graph == null || carriage.train.derailed) {
			return 0.0f;
		}

		TrackGraph graph = carriage.train.graph;
		TravellingPoint leading = bogey.leading();
		TravellingPoint trailing = bogey.trailing();
		Vec3 normal = averageNormals(graph, leading, trailing);
		Vec3 leadingPosition = positionAt(graph, leading);
		Vec3 trailingPosition = positionAt(graph, trailing);
		if (normal == null || leadingPosition == null || trailingPosition == null) {
			return 0.0f;
		}

		// Create's bogey transform maps local +Z from the leading wheel pair toward the trailing pair.
		return calculateRollDegrees(trailingPosition.subtract(leadingPosition), normal);
	}

	private static boolean isEnabled() {
		return TrainRollConfig.ENABLED.get() && TrainRollConfig.MAX_ROLL_DEGREES.get() > 0.0;
	}

	private static Vec3 averageNormals(TrackGraph graph, TravellingPoint... points) {
		Vec3 sum = Vec3.ZERO;
		int count = 0;
		for (TravellingPoint point : points) {
			Vec3 normal = normalAt(graph, point);
			if (normal == null) {
				continue;
			}
			sum = sum.add(normal);
			count++;
		}
		return count == 0 ? null : normalizeOrNull(sum);
	}

	private static Vec3 normalAt(TrackGraph graph, TravellingPoint point) {
		if (point == null || point.edge == null || point.edge.isInterDimensional()) {
			return null;
		}

		TrackEdge edge = point.edge;
		double length = edge.getLength();
		if (!Double.isFinite(length) || length <= EPSILON) {
			return null;
		}

		double t = clamp(point.position / length, 0.0, 1.0);
		return normalizeOrNull(edge.getNormal(graph, t));
	}

	private static Vec3 positionAt(TrackGraph graph, TravellingPoint point) {
		if (point == null || point.edge == null || point.edge.isInterDimensional()) {
			return null;
		}
		return point.getPosition(graph);
	}

	private static float calculateRollDegrees(Vec3 forward, Vec3 trackNormal) {
		// Project both reference vectors onto the cross-section of the train before measuring the
		// angle.  This deliberately ignores pitch and keeps cant independent from track gradient.
		Vec3 axis = normalizeOrNull(forward);
		if (axis == null) {
			return 0.0f;
		}

		Vec3 up = perpendicularTo(axis, WORLD_UP);
		Vec3 target = perpendicularTo(axis, trackNormal);
		if (up == null || target == null) {
			return 0.0f;
		}

		double sine = axis.dot(up.cross(target));
		double cosine = up.dot(target);
		double degrees = Math.toDegrees(Math.atan2(sine, cosine));
		double maximum = TrainRollConfig.MAX_ROLL_DEGREES.get();
		return (float) clamp(degrees, -maximum, maximum);
	}

	private static Vec3 perpendicularTo(Vec3 axis, Vec3 vector) {
		return normalizeOrNull(vector.subtract(axis.scale(axis.dot(vector))));
	}

	private static Vec3 normalizeOrNull(Vec3 vector) {
		return vector.lengthSqr() <= EPSILON ? null : vector.normalize();
	}

	private static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}
}
