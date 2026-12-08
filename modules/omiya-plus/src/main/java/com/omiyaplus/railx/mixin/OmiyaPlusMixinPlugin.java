package com.omiyaplus.railx.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import net.neoforged.fml.loading.LoadingModList;

import java.util.List;
import java.util.Set;

/** Loads optional compatibility mixins only when their target mod is present. */
public final class OmiyaPlusMixinPlugin implements IMixinConfigPlugin {
	private static final String SNR_HIGHLIGHTER_MIXIN =
		"com.omiyaplus.railx.mixin.SteamNRailsTrackEdgePointHighlighterMixin";

	@Override
	public void onLoad(String mixinPackage) {}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		if (mixinClassName.endsWith(".IrisStationShadows")) return hasVersion("iris", "1.8.14-beta.1+mc1.21.1");
		if (mixinClassName.endsWith(".LittleTilesCompileEndMixin"))
			return hasVersion("littletiles", "1.6.0-pre242");
		if (mixinClassName.endsWith(".ElectroEnergeticsWireVisualMixin"))
			return hasVersion("electroenergetics", "1.21.1-1.2.0-127");
		if (mixinClassName.endsWith(".PlatformDistantHorizonsMixin") || mixinClassName.endsWith(".TrackDistantSourceMixin")) return LoadingModList.get().getModFileById("distanthorizons") != null;
		if (mixinClassName.endsWith(".TrackContextAccessor") || mixinClassName.endsWith(".CommonTrackProviderAccessor")) return true;
		if (mixinClassName.contains(".mixin.lod.")) return LoadingModList.get().getModFileById("copycats") != null
			&& LoadingModList.get().getModFileById("distanthorizons") != null;
		if (mixinClassName.endsWith(".AdvancedRollerCopycatMixin")) return LoadingModList.get().getModFileById("copycats") != null;
		if (mixinClassName.contains(".turnout.Simurail")) return hasVersion("simurail", "0.1.6+mc1.21.1");
		if (!SNR_HIGHLIGHTER_MIXIN.equals(mixinClassName) && !mixinClassName.contains(".mixin.turnout.Snr")) return true;
		return LoadingModList.get().getModFileById("railways") != null;
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

	private static boolean hasVersion(String id, String version) {
		var file = LoadingModList.get().getModFileById(id);
		return file != null && file.getMods().stream().anyMatch(mod ->
			id.equals(mod.getModId()) && version.equals(mod.getVersion().toString()));
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
