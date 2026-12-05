package com.omiyaplus.railx.switches.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PointMachineUvTest {
    private static final String ROOT = "/assets/railxomiyaplus/";

    @Test void everyFaceHasSquareTexelsAtAllThreeGauges() throws Exception {
        try (var texture = getClass().getResourceAsStream(ROOT + "textures/block/point_machine.png")) {
            var atlas = ImageIO.read(texture);
            for (var gauge : List.of("", "_narrow", "_wide")) {
                for (var part : List.of("bed", "slide")) {
                    String model = "point_machine_" + part + gauge;
                    try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                        ROOT + "models/block/" + model + ".json"), StandardCharsets.UTF_8)) {
                        for (var element : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("elements")) {
                            var cube = element.getAsJsonObject();
                            for (var face : cube.getAsJsonObject("faces").entrySet()) {
                                String side = face.getKey();
                                int uAxis = side.equals("east") || side.equals("west") ? 2 : 0;
                                int vAxis = side.equals("up") || side.equals("down") ? 2 : 1;
                                var uv = face.getValue().getAsJsonObject().getAsJsonArray("uv");
                                String label = model + "/" + cube.get("name") + "/" + side;
                                // Baked partials are half-size. One baked unit spans
                                // two authoring units, each of which occupies two texels.
                                assertEquals(extent(cube, uAxis) * 4,
                                    Math.abs(uv.get(2).getAsDouble()-uv.get(0).getAsDouble()) * atlas.getWidth()/16, 1e-6, label);
                                assertEquals(extent(cube, vAxis) * 4,
                                    Math.abs(uv.get(3).getAsDouble()-uv.get(1).getAsDouble()) * atlas.getHeight()/16, 1e-6, label);
                            }
                        }
                    }
                }
            }
        }
    }

    private static double extent(JsonObject cube, int axis) {
        return cube.getAsJsonArray("to").get(axis).getAsDouble() - cube.getAsJsonArray("from").get(axis).getAsDouble();
    }
}
