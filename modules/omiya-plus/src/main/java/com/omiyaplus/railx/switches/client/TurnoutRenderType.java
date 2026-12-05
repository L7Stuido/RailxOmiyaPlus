package com.omiyaplus.railx.switches.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/** Terrain lighting and atlas mipmaps, with the ordinary cutout shader's 0.1 alpha threshold. */
final class TurnoutRenderType extends RenderType {
    // Iris mipmaps reduce the alpha of narrow opaque UV islands in PH's rail models.
    // CUTOUT_MIPPED's 0.5 discard loses entire rail faces at mip 3/4. Keep mipmapping
    // and depth writes, but use the less aggressive cutout shader. Using cutout()
    // directly would disable mipmaps; an entity shader would shade the mesh twice.
    static final RenderType TRACK = create("railxomiyaplus_turnout", DefaultVertexFormat.BLOCK,
        VertexFormat.Mode.QUADS, 262144, false, false,
        CompositeState.builder()
            .setShaderState(RENDERTYPE_CUTOUT_SHADER)
            .setTextureState(BLOCK_SHEET_MIPPED)
            .setLightmapState(LIGHTMAP)
            .createCompositeState(false));

    private TurnoutRenderType() {
        super("railxomiyaplus_turnout", DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS,
            262144, false, false, () -> {}, () -> {});
    }
}
