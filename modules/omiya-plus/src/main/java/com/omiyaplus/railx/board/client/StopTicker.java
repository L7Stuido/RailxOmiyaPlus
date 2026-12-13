package com.omiyaplus.railx.board.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** One logical-pixel strip per face. All instances of that face share the same clock and texture. */
final class StopTicker {
    private static final int NEXT_TRAIN = -1;
    private static final int NEXT_TRAIN_TICKS = 160;
    private static final int HOLD_TICKS = 30;
    private static final int SPEED = 2;

    private final int top, width, height, margin;
    private final boolean led;
    private final BufferedImage strip;
    private final int[] nextTrain;
    private int previous = NEXT_TRAIN;

    StopTicker(BufferedImage face, Graphics2D g, String stops, String typeface, boolean led, boolean alternate) {
        this.led = led;
        top = led ? 18 : 123;
        margin = led ? 2 : 9;
        width = face.getWidth() - 2 * margin;
        height = face.getHeight() - top;
        nextTrain = alternate ? face.getRGB(margin, top, width, height, null, 0, width) : null;

        String text = led ? "停車駅 " + stops : stops;
        var layout = SignFonts.layout(g, text, SignFonts.screen(typeface, led ? 16 : 20));
        var bounds = layout.getPixelBounds(g.getFontRenderContext(), 0, 0);
        int left = Math.min(bounds.x, 0);
        int right = Math.max(bounds.x + bounds.width, (int)Math.ceil(layout.getAdvance()));
        strip = new BufferedImage(Math.max(width, right - left), height, BufferedImage.TYPE_INT_ARGB);
        var ink = strip.createGraphics();
        ink.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        ink.setColor(led ? new Color(20,22,20) : new Color(11,20,32));
        ink.fillRect(0, 0, strip.getWidth(), height);
        ink.setColor(led ? new Color(255,175,55) : new Color(223,228,213));
        layout.draw(ink, -left, led ? 15 : 20);
        ink.dispose();
    }

    static int offset(long tick, int overflow, boolean alternate) {
        int scrollTicks = Math.ceilDiv(overflow, SPEED);
        int duration = Math.max(80, scrollTicks + 2 * HOLD_TICKS);
        int page = alternate ? NEXT_TRAIN_TICKS : 0;
        int elapsed = Math.floorMod(tick, duration + page) - page;
        if (elapsed < 0) return NEXT_TRAIN;
        return Math.clamp((elapsed - HOLD_TICKS) * SPEED, 0, overflow);
    }

    void update(DynamicTexture texture, long tick) {
        int start = offset(tick, strip.getWidth() - width, nextTrain != null);
        if (start == previous) return;
        NativeImage pixels = texture.getPixels();
        if (pixels == null) return;
        int[] source = start == NEXT_TRAIN ? nextTrain : ((DataBufferInt)strip.getRaster().getDataBuffer()).getData();
        int stride = start == NEXT_TRAIN ? width : strip.getWidth();
        for (int y = 0; y < height; y++) {
            int index = y * stride + Math.max(start, 0);
            for (int x = margin; x < margin + width; x++) {
                BoardFaces.putCell(pixels, x, top + y, source[index++], led);
            }
        }
        int scale = led ? 3 : 1;
        texture.bind();
        pixels.upload(0, margin * scale, top * scale, margin * scale, top * scale,
            width * scale, height * scale, false, true, false, false);
        previous = start;
    }
}
