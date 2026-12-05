package com.omiyaplus.railx.mixin;

import com.lhwdev.minecraft.railx.flexiTrack.FlexiTrackBlockEntity;
import com.lhwdev.minecraft.railx.flexiTrack.rotate.FlexiTrackRotateScrollBehaviors;
import com.omiyaplus.railx.client.FlexiWrenchExtraMode;
import com.omiyaplus.railx.client.HeightValueSettingsScreen;
import com.omiyaplus.railx.client.OffsetValueSettingsScreen;
import com.omiyaplus.railx.client.TurnoutStyleSettings;
import com.omiyaplus.railx.client.TurnoutOpeningSettings;
import com.omiyaplus.railx.height.FlexiTrackHeight;
import com.omiyaplus.railx.network.OffsetPayload;
import com.omiyaplus.railx.offset.FlexiTrackOffset;
import com.omiyaplus.railx.platform.PlatformBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds Height, Offset X, and Offset Z after RailX's Direction, Gradient, and Cant wrench modes. */
@Mixin(FlexiTrackRotateScrollBehaviors.class)
public abstract class FlexiTrackRotateScrollBehaviorsMixin {
	private FlexiTrackBlockEntity railxOmiyaPlus$blockEntity() {
		return (FlexiTrackBlockEntity) ((ScrollValueBehaviour) (Object) this).blockEntity;
	}
	@Inject(method="isActive",at=@At("RETURN"),cancellable=true)
	private void railxOmiyaPlus$appearanceActive(CallbackInfoReturnable<Boolean> cir){
		if(railxOmiyaPlus$blockEntity().getLevel()==null||!railxOmiyaPlus$blockEntity().getLevel().isClientSide)return;
		if(railxOmiyaPlus$blockEntity() instanceof PlatformBlockEntity
			&&(FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.TURNOUT||FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.OPENING)){
			// Mode selection is global: do not carry a track's turnout-only mode onto a platform.
			FlexiWrenchExtraMode.exit();
		}
		if(FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.TURNOUT||FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.OPENING){
			((ScrollValueBehaviour)(Object)this).label=Component.translatable(FlexiWrenchExtraMode.get()==FlexiWrenchExtraMode.OPENING?"railxomiyaplus.turnout.opening":"railxomiyaplus.turnout.appearance");
			cir.setReturnValue(true);
		}
		else if(!cir.getReturnValueZ()&&com.omiyaplus.railx.switches.client.TurnoutClient.endpoint(railxOmiyaPlus$blockEntity().getBlockPos())!=null)
			cir.setReturnValue(true);
	}

	@Inject(method = "onShortInteract", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$cycleExtraModes(
		Player player,
		InteractionHand hand,
		Direction side,
		BlockHitResult hitResult,
		CallbackInfo ci
	) {
		if (!player.level().isClientSide) {
			return;
		}

		if (FlexiWrenchExtraMode.isExtra()) {
			FlexiWrenchExtraMode next = FlexiWrenchExtraMode.get().next();
			if(railxOmiyaPlus$blockEntity() instanceof PlatformBlockEntity
				&&(next==FlexiWrenchExtraMode.TURNOUT||next==FlexiWrenchExtraMode.OPENING))next=FlexiWrenchExtraMode.NONE;
			if(next==FlexiWrenchExtraMode.OPENING&&!TurnoutOpeningSettings.available(railxOmiyaPlus$blockEntity().getBlockPos()))next=FlexiWrenchExtraMode.NONE;
			FlexiWrenchExtraMode.set(next);
			if (next != FlexiWrenchExtraMode.NONE) {
				ci.cancel();
			}
			return;
		}

		if (FlexiTrackRotateScrollBehaviors.Companion.getClientKind()
			== FlexiTrackRotateScrollBehaviors.Kind.Cant) {
			FlexiWrenchExtraMode.enterHeight();
			ci.cancel();
		}
	}

	@Inject(method = "createBoard(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lcom/simibubi/create/foundation/blockEntity/behaviour/ValueSettingsBoard;", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$createExtraBoard(
		Player player,
		BlockHitResult hitResult,
		CallbackInfoReturnable<ValueSettingsBoard> cir
	) {
		ValueSettingsBoard board = railxOmiyaPlus$extraBoard();
		if (board != null) {
			cir.setReturnValue(board);
		}
	}

	@Inject(method = "getValue", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$getExtraSlider(CallbackInfoReturnable<Integer> cir) {
		FlexiTrackBlockEntity blockEntity = railxOmiyaPlus$blockEntity();
		switch (FlexiWrenchExtraMode.get()) {
			case HEIGHT -> cir.setReturnValue(FlexiTrackHeight.toSliderValue(FlexiTrackHeight.get(blockEntity)));
			case OFFSET_X -> cir.setReturnValue(FlexiTrackOffset.toSliderValue(FlexiTrackOffset.getX(blockEntity)));
			case OFFSET_Z -> cir.setReturnValue(FlexiTrackOffset.toSliderValue(FlexiTrackOffset.getZ(blockEntity)));
			case TURNOUT -> cir.setReturnValue(TurnoutStyleSettings.slider(TurnoutStyleSettings.value(blockEntity.getBlockPos())));
			case OPENING -> cir.setReturnValue(TurnoutOpeningSettings.value(blockEntity.getBlockPos()).ordinal()*20);
			default -> {
			}
		}
	}

	@Inject(method = "formatValue", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$formatExtra(CallbackInfoReturnable<String> cir) {
		FlexiTrackBlockEntity blockEntity = railxOmiyaPlus$blockEntity();
		switch (FlexiWrenchExtraMode.get()) {
			case HEIGHT -> cir.setReturnValue(FlexiTrackHeight.format(FlexiTrackHeight.get(blockEntity)));
			case OFFSET_X -> cir.setReturnValue(FlexiTrackOffset.format(FlexiTrackOffset.getX(blockEntity)));
			case OFFSET_Z -> cir.setReturnValue(FlexiTrackOffset.format(FlexiTrackOffset.getZ(blockEntity)));
			case TURNOUT -> cir.setReturnValue(TurnoutStyleSettings.value(blockEntity.getBlockPos()).label().getString());
			case OPENING -> cir.setReturnValue(TurnoutOpeningSettings.value(blockEntity.getBlockPos()).label().getString());
			default -> {
			}
		}
	}

	@Inject(method = "getValueSettings", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$getExtraSettings(
		CallbackInfoReturnable<ValueSettingsBehaviour.ValueSettings> cir
	) {
		FlexiTrackBlockEntity blockEntity = railxOmiyaPlus$blockEntity();
		int slider = switch (FlexiWrenchExtraMode.get()) {
			case HEIGHT -> FlexiTrackHeight.toSliderValue(FlexiTrackHeight.get(blockEntity));
			case OFFSET_X -> FlexiTrackOffset.toSliderValue(FlexiTrackOffset.getX(blockEntity));
			case OFFSET_Z -> FlexiTrackOffset.toSliderValue(FlexiTrackOffset.getZ(blockEntity));
			case TURNOUT -> TurnoutStyleSettings.slider(TurnoutStyleSettings.value(blockEntity.getBlockPos()));
			case OPENING -> TurnoutOpeningSettings.value(blockEntity.getBlockPos()).ordinal()*20;
			default -> -1;
		};
		if (slider >= 0) {
			cir.setReturnValue(new ValueSettingsBehaviour.ValueSettings(0, slider));
		}
	}

	@Inject(method = "createBoardScreen", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$createExtraScreen(
		BlockPos pos,
		ValueSettingsBoard board,
		ValueSettingsBehaviour.ValueSettings valueSettings,
		Consumer<ValueSettingsBehaviour.ValueSettings> onHover,
		int netId,
		CallbackInfoReturnable<ValueSettingsScreen> cir
	) {
		switch (FlexiWrenchExtraMode.get()) {
			case HEIGHT -> cir.setReturnValue(new HeightValueSettingsScreen(pos, board, valueSettings, ignored -> {}, netId));
			case OFFSET_X -> cir.setReturnValue(new OffsetValueSettingsScreen(
				pos, OffsetPayload.AXIS_X, board, valueSettings, ignored -> {}, netId));
			case OFFSET_Z -> cir.setReturnValue(new OffsetValueSettingsScreen(
				pos, OffsetPayload.AXIS_Z, board, valueSettings, ignored -> {}, netId));
			case TURNOUT -> cir.setReturnValue(TurnoutStyleSettings.screen(pos,board,valueSettings,ignored->{},netId));
			case OPENING -> cir.setReturnValue(TurnoutOpeningSettings.screen(pos,board,valueSettings,netId));
			default -> {
			}
		}
	}

	@Inject(method = "addExtraTips", at = @At("HEAD"), cancellable = true)
	private void railxOmiyaPlus$addModeTip(List<MutableComponent> tips, CallbackInfo ci) {
		FlexiTrackRotateScrollBehaviors.Kind currentKind =
			FlexiTrackRotateScrollBehaviors.Companion.getClientKind();
		FlexiWrenchExtraMode extra = FlexiWrenchExtraMode.get();
		boolean railxSelected = extra == FlexiWrenchExtraMode.NONE;

		MutableComponent tip = Component.literal("Short click to cycle between ")
			.append(railxOmiyaPlus$modeName("Direction", railxSelected
				&& currentKind == FlexiTrackRotateScrollBehaviors.Kind.Direction))
			.append(", ")
			.append(railxOmiyaPlus$modeName("Gradient", railxSelected
				&& currentKind == FlexiTrackRotateScrollBehaviors.Kind.Gradient))
			.append(", ")
			.append(railxOmiyaPlus$modeName("Cant", railxSelected
				&& currentKind == FlexiTrackRotateScrollBehaviors.Kind.Cant))
			.append(", ")
			.append(railxOmiyaPlus$modeName("Height", extra == FlexiWrenchExtraMode.HEIGHT))
			.append(", ")
			.append(railxOmiyaPlus$modeName("Offset X", extra == FlexiWrenchExtraMode.OFFSET_X))
			.append(", ")
			.append(railxOmiyaPlus$modeName("Offset Z", extra == FlexiWrenchExtraMode.OFFSET_Z));
		if(!(railxOmiyaPlus$blockEntity() instanceof PlatformBlockEntity))tip.append(", ")
			.append(Component.translatable("railxomiyaplus.turnout.appearance").withStyle(extra==FlexiWrenchExtraMode.TURNOUT?ChatFormatting.GREEN:ChatFormatting.GRAY))
			.append(", ").append(Component.translatable("railxomiyaplus.turnout.opening").withStyle(extra==FlexiWrenchExtraMode.OPENING?ChatFormatting.GREEN:ChatFormatting.GRAY));
		tip.append(".");

		tips.add(tip);
		ci.cancel();
	}

	private ValueSettingsBoard railxOmiyaPlus$extraBoard() {
		return switch (FlexiWrenchExtraMode.get()) {
			case TURNOUT -> TurnoutStyleSettings.board();
			case OPENING -> TurnoutOpeningSettings.board();
			case HEIGHT -> new ValueSettingsBoard(
				Component.literal("Set Flexi Track ").append(Component.literal("Height").withStyle(ChatFormatting.YELLOW)),
				FlexiTrackHeight.SLIDER_STEPS,
				10,
				List.of(Component.literal("Height").withStyle(ChatFormatting.BOLD)),
				new ValueSettingsFormatter(settings -> Component.literal(
					FlexiTrackHeight.format(FlexiTrackHeight.fromSliderValue(settings.value()))
				))
			);
			case OFFSET_X -> new ValueSettingsBoard(
				Component.literal("Set Flexi Track ").append(Component.literal("Offset X").withStyle(ChatFormatting.YELLOW)),
				FlexiTrackOffset.SLIDER_STEPS,
				10,
				List.of(Component.literal("Offset X").withStyle(ChatFormatting.BOLD)),
				new ValueSettingsFormatter(settings -> Component.literal(
					FlexiTrackOffset.format(FlexiTrackOffset.fromSliderValue(settings.value()))
				))
			);
			case OFFSET_Z -> new ValueSettingsBoard(
				Component.literal("Set Flexi Track ").append(Component.literal("Offset Z").withStyle(ChatFormatting.YELLOW)),
				FlexiTrackOffset.SLIDER_STEPS,
				10,
				List.of(Component.literal("Offset Z").withStyle(ChatFormatting.BOLD)),
				new ValueSettingsFormatter(settings -> Component.literal(
					FlexiTrackOffset.format(FlexiTrackOffset.fromSliderValue(settings.value()))
				))
			);
			default -> null;
		};
	}

	private MutableComponent railxOmiyaPlus$modeName(String name, boolean selected) {
		return Component.literal(name).withStyle(selected ? ChatFormatting.GREEN : ChatFormatting.GRAY);
	}
}
