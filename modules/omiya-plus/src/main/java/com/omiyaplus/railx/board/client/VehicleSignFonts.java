package com.omiyaplus.railx.board.client;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.nio.file.Path;
import java.util.List;

/** Client thread bridge to the same local fonts, metrics and fallback runs as station LEDs. */
public final class VehicleSignFonts {
    private static final FontRenderContext DISPLAY = new FontRenderContext(null, true, false);
    private static volatile long revision;

    private VehicleSignFonts() {}

    public static Font screen(String selection, int size) {
        return SignFonts.screen(selection, size);
    }

    public static TextLayout layout(String text, Font font) {
        // TextLayout requires a non-empty run. Blank vehicle fields have zero advance.
        return SignFonts.layout(DISPLAY, text.isEmpty() ? "\u200B" : text, font);
    }

    public static List<String> choices() {
        return SignFonts.choices();
    }

    public static boolean accepts(Path file) {
        return file != null && file.getFileName() != null && SignFonts.accepts(file);
    }

    public static String importFile(Path file) throws Exception {
        if (!accepts(file)) throw new IllegalArgumentException("请选择 TTF、OTF 或 TTC 字体文件");
        return SignFonts.importFile(file);
    }

    /** Include this value in texture cache keys to pick up imports and resource reloads. */
    public static long revision() {
        return revision;
    }

    static void invalidate() {
        revision++;
    }
}
