package com.omiyaplus.railx.height;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.GlobalRailwayManager;
import com.simibubi.create.content.trains.track.BezierConnection;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;
import kotlin.Unit;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Coordinates RailX's track graph update after a node's vertical position changes. */
public final class FlexiTrackHeight {
	public static final String NBT_KEY = "RailxOmiyaPlusHeight";
	public static final String GRAPH_VERSION_NBT_KEY = "RailxOmiyaPlusHeightGraphVersion";
	public static final int GRAPH_VERSION = 5;
	public static final int SLIDER_STEPS = 100;
	public static final double MIN_METRES = -1.0;
	public static final double MAX_METRES = 1.0;
	private static final int LEGACY_HEIGHT_STEPS = 200;

	private FlexiTrackHeight() {}

	public static double get(FlexiTrackBlockEntity blockEntity) {
		return ((FlexiTrackHeightAccess) blockEntity).railxOmiyaPlus$getHeight();
	}

	public static int toSliderValue(double height) {
		double range = MAX_METRES - MIN_METRES;
		return Mth.clamp((int) Math.round((clamp(height) - MIN_METRES) / range * SLIDER_STEPS), 0, SLIDER_STEPS);
	}

	public static double fromSliderValue(int value) {
		double range = MAX_METRES - MIN_METRES;
		return clamp(MIN_METRES + Mth.clamp(value, 0, SLIDER_STEPS) / (double) SLIDER_STEPS * range);
	}

	public static String format(double height) {
		return String.format(java.util.Locale.ROOT, "%.2f m", clamp(height));
	}

	public static double clamp(double height) {
		return Mth.clamp(height, MIN_METRES, MAX_METRES);
	}

	/**
	 * Rebuilds every curve touching this node so Create's graph, renderer, and trains use the new endpoint.
	 */
	public static void setAndRebuild(FlexiTrackBlockEntity blockEntity, double requestedHeight) {
		double height = clamp(requestedHeight);
		FlexiTrackHeightAccess access = (FlexiTrackHeightAccess) blockEntity;
		boolean heightChanged = Math.abs(access.railxOmiyaPlus$getHeight() - height) >= 0.000001;
		boolean checkedLegacyGraph = access.railxOmiyaPlus$needsLegacyGraphCleanup();
		boolean legacyNodesRemoved = checkedLegacyGraph && removeLegacyNodePositions(blockEntity, access);
		access.railxOmiyaPlus$setNeedsLegacyGraphCleanup(false);
		// A graph-format upgrade must rebuild even when no legacy node was found: the
		// connection object may still have a stale remote endpoint cached in its NBT.
		if (!heightChanged && !checkedLegacyGraph && !legacyNodesRemoved) {
			if (checkedLegacyGraph) blockEntity.setChanged();
			return;
		}

		// updateEachConnections first removes the old node from Create's graph, then invokes
		// this callback before adding the replacement. Keep the old height active until that
		// removal has completed or TrackPropagator looks up the wrong node and leaves a stale
		// graph edge behind. Recalculate both curve starts while rebuilding: the remote start
		// can otherwise still contain a previous height when both ends have been adjusted.
		blockEntity.updateEachConnections(context -> {
			access.railxOmiyaPlus$setHeight(height);
			context.forEachConnections(connection -> {
				updateCurveStarts(blockEntity, context.getLevel(), connection);
				return Unit.INSTANCE;
			});
			return Unit.INSTANCE;
		});
	}

	/**
	 * The first height implementation changed the node height before removing the old graph.
	 * Its stale nodes are exactly at this block's own historical endpoints. Remove those exact
	 * positions before rebuilding, without touching unrelated tracks or graph consumers.
	 */
	private static boolean removeLegacyNodePositions(
		FlexiTrackBlockEntity blockEntity,
		FlexiTrackHeightAccess access
	) {
		if (blockEntity.getLevel() == null || blockEntity.getLevel().isClientSide()) {
			return false;
		}

		Set<TrackNodeLocation> currentLocations = collectLocalNodePositions(blockEntity, access,
			access.railxOmiyaPlus$getHeight());
		Set<TrackNodeLocation> legacyLocations = new HashSet<>();
		for (int step = 0; step <= LEGACY_HEIGHT_STEPS; step++) {
			double historicalHeight = MIN_METRES + step / 100.0;
			Set<TrackNodeLocation> historicalLocations = collectLocalNodePositions(
				blockEntity, access, historicalHeight
			);
			legacyLocations.addAll(historicalLocations);
			addLegacyGraphPositions(
				blockEntity.getLevel(), historicalLocations, historicalHeight, legacyLocations
			);
		}
		legacyLocations.removeAll(currentLocations);
		if (legacyLocations.isEmpty()) return false;

		GlobalRailwayManager manager = Create.RAILWAYS;
		Set<TrackGraph> graphsToSplit = new HashSet<>();
		boolean removedAny = false;
		for (TrackNodeLocation location : legacyLocations) {
			if (isBackedByAnotherTrack(blockEntity.getLevel(), blockEntity.getBlockPos(), location)) continue;
			for (TrackGraph graph : new ArrayList<>(manager.getGraphs(blockEntity.getLevel(), location))) {
				TrackNode node = graph.locateNode(location);
				if (node == null || !graph.removeNode(blockEntity.getLevel(), location)) continue;

				manager.sync.nodeRemoved(graph, node);
				if (graph.isEmpty()) {
					manager.removeGraphAndGroup(graph);
					manager.sync.graphRemoved(graph);
				} else {
					graphsToSplit.add(graph);
				}
				removedAny = true;
			}
		}

		if (!removedAny) return false;
		for (TrackGraph graph : graphsToSplit) {
			if (manager.trackNetworks.containsValue(graph)) {
				manager.updateSplitGraph(blockEntity.getLevel(), graph);
			}
		}
		manager.markTracksDirty();
		return true;
	}

	/**
	 * Recreate the endpoint encodings used before graph format 5. Formats before 4 placed the
	 * complete adjusted endpoint in the constructor; format 4 removed the exact height from the
	 * constructor and stored its rounded pixel value in yOffsetPixels. Try every valid smoothing
	 * value because it was not stored separately in the graph node. Coordinates backed by another
	 * real track are filtered before removal.
	 */
	private static void addLegacyGraphPositions(
		Level level,
		Set<TrackNodeLocation> currentFormatLocations,
		double height,
		Set<TrackNodeLocation> legacyLocations
	) {
		int heightPixels = Mth.clamp((int) Math.round(height * 16.0), -16, 16);
		for (TrackNodeLocation location : currentFormatLocations) {
			for (int smoothingPixels = 0; smoothingPixels <= 15; smoothingPixels++) {
				Vec3 actualEndpoint = location.getLocation()
					.subtract(0.0, smoothingPixels / 16.0, 0.0);

				// Formats 1-3: adjusted endpoint in the packed/exact coordinate.
				legacyLocations.add(new TrackNodeLocation.DiscoveredLocation(level, actualEndpoint)
					.withYOffset(smoothingPixels));

				// Format 4: exact height removed from the coordinate and rounded into YO.
				legacyLocations.add(new TrackNodeLocation.DiscoveredLocation(
					level, actualEndpoint.subtract(0.0, height, 0.0)
				).withYOffset(heightPixels + smoothingPixels));
			}
		}
	}

	/** Do not remove a legacy coordinate that is still an endpoint of another real track. */
	private static boolean isBackedByAnotherTrack(Level level, BlockPos ownerPos, TrackNodeLocation location) {
		for (BlockPos pos : location.allAdjacent()) {
			if (pos.equals(ownerPos) || !level.hasChunkAt(pos)) continue;

			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof ITrackBlock track)) continue;
			for (TrackNodeLocation.DiscoveredLocation end : track.getConnected(level, pos, state, false, null)) {
				if (end.equals(location)) return true;
			}
		}
		return false;
	}

	private static Set<TrackNodeLocation> collectLocalNodePositions(
		FlexiTrackBlockEntity blockEntity,
		FlexiTrackHeightAccess access,
		double height
	) {
		double previousHeight = access.railxOmiyaPlus$getHeight();
		List<BezierConnection> connections = new ArrayList<>(blockEntity.getConnections().values());
		List<net.createmod.catnip.data.Couple<Vec3>> previousStarts =
			new ArrayList<>(connections.size());
		try {
			access.railxOmiyaPlus$setHeight(height);
			for (BezierConnection connection : connections) {
				previousStarts.add(connection.starts.copy());
				updateCurveStarts(blockEntity, blockEntity.getLevel(), connection);
			}

			Set<TrackNodeLocation> locations = new HashSet<>();
			locations.addAll(blockEntity.getBlock().getConnected(
				blockEntity.getLevel(), blockEntity.getBlockPos(), blockEntity.getBlockState(), false, null
			));
			return locations;
		} finally {
			int index = 0;
			for (BezierConnection connection : connections) {
				connection.starts.setFirst(previousStarts.get(index).getFirst());
				connection.starts.setSecond(previousStarts.get(index).getSecond());
				index++;
			}
			access.railxOmiyaPlus$setHeight(previousHeight);
		}
	}

	public static void updateCurveStarts(
		FlexiTrackBlockEntity blockEntity,
		net.minecraft.world.level.Level level,
		BezierConnection connection
	) {
		connection.starts.setFirst(blockEntity.getBlock().getCurveStart(
			level,
			blockEntity.getBlockPos(),
			blockEntity.getBlockState(),
			connection.axes.getFirst()
		));

		BlockPos otherPos = connection.getKey();
		BlockState otherState = level.getBlockState(otherPos);
		if (otherState.getBlock() instanceof ITrackBlock otherTrack) {
			connection.starts.setSecond(otherTrack.getCurveStart(
				level, otherPos, otherState, connection.axes.getSecond()
			));
		}
	}
}
