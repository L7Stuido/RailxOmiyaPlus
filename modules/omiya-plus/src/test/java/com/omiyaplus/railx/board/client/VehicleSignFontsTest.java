package com.omiyaplus.railx.board.client;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class VehicleSignFontsTest {
    @Test void sharesStationGlyphsMetricsAndImportFolder(@TempDir Path instance) throws Exception {
        FMLPaths.loadAbsolutePaths(instance);
        var font = VehicleSignFonts.screen("", 16);
        assertEquals(SignFonts.screen("", 16), font);
        assertEquals(font, VehicleSignFonts.screen("missing-font-1234", 16));
        assertEquals(0, VehicleSignFonts.layout("", font).getAdvance());
        var graphics = new BufferedImage(256, 32, BufferedImage.TYPE_INT_ARGB).createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            for (String field : List.of("07H", "武蔵小金井", "MUSASHI-KOGANEI", "开往热海站")) {
                var station = SignFonts.layout(graphics, field, font);
                var vehicle = VehicleSignFonts.layout(field, font);
                assertTrue(vehicle.getAdvance() > 0);
                assertEquals(station.getAdvance(), vehicle.getAdvance());
                assertEquals(station.getBounds(), vehicle.getBounds());
            }
        } finally {
            graphics.dispose();
        }

        assertTrue(VehicleSignFonts.accepts(Path.of("display.TTC")));
        assertTrue(VehicleSignFonts.accepts(Path.of("display.otf")));
        assertFalse(VehicleSignFonts.accepts(Path.of("other.zip")));
        Path source = instance.resolve("自定义.ttf");
        try (var in = getClass().getResourceAsStream("/assets/railxomiyaplus/sign_fonts/biz_udp_gothic_regular.ttf")) {
            assertNotNull(in);
            Files.copy(in, source);
        }
        long revision = VehicleSignFonts.revision();
        String name = VehicleSignFonts.importFile(source);
        assertTrue(VehicleSignFonts.revision() > revision);
        assertEquals(name, VehicleSignFonts.importFile(source));
        assertTrue(VehicleSignFonts.choices().contains(name));
        assertEquals(SignFonts.choices(), VehicleSignFonts.choices());
        assertEquals(SignFonts.screen(name, 24), VehicleSignFonts.screen(name, 24));
        try (var files = Files.list(instance.resolve("railxomiyaplus/fonts"))) {
            var copies = files.toList();
            assertEquals(1, copies.size());
            assertEquals(-1L, Files.mismatch(source, copies.getFirst()));
        }
    }
}
