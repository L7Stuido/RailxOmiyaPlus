package com.omiyaplus.railx.switches.client;

import com.omiyaplus.railx.RailxOmiyaPlus;
import com.simibubi.create.content.trains.track.TrackBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import java.util.List;

/** Static removal is rebuilt only when binding/topology changes, never while switching. */
@EventBusSubscriber(modid = RailxOmiyaPlus.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class TurnoutBlockModel extends BakedModelWrapper<BakedModel> {
	private static final ModelProperty<BladeBlockMask> MASK = new ModelProperty<>();
	public TurnoutBlockModel(BakedModel original) { super(original); }
	public static BakedModel unwrap(BakedModel model) {
		return model instanceof TurnoutBlockModel wrapped ? wrapped.originalModel : model;
	}
	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
		return TrackModelMaterials.block(state, originalModel.getQuads(state, face, random));
	}
	@Override
	public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
		ModelData original = originalModel.getModelData(world, pos, state, data);
		BladeBlockMask mask = TurnoutClient.blockMask(pos);
		return mask == null && !original.has(MASK) ? original : original.derive().with(MASK, mask).build();
	}
	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType type) {
		var quads = TrackModelMaterials.block(state, originalModel.getQuads(state, face, random, data, type));
		BladeBlockMask mask = data.get(MASK);
		return mask == null ? quads : mask.filter(quads, null);
	}
    @SubscribeEvent
    public static void pointMachineModels(ModelEvent.RegisterAdditional event) {
        for (var gauge : PointMachine.GaugeModels.values()) {
            event.register(gauge.bed);
            event.register(gauge.slide);
        }
    }

	@SubscribeEvent
	public static void wrapModels(ModelEvent.ModifyBakingResult event) {
		TrackModelMaterials.clear();
		for (var block : BuiltInRegistries.BLOCK) {
			if (!(block instanceof TrackBlock)) continue;
			for (var state : block.getStateDefinition().getPossibleStates()) {
				var key = BlockModelShaper.stateToModelLocation(state);
				event.getModels().computeIfPresent(key, (ignored, model) -> new TurnoutBlockModel(unwrap(model)));
			}
		}
		TurnoutClient.requestReload();
	}
}
