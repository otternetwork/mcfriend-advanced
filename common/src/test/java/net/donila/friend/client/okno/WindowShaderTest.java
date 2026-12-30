package net.donila.friend.client.okno;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WindowShaderTest {
    private static final String SHADER = "/assets/mcfriend/shaders/core/okno_mir.json";

    // Minecraft 1.20.1 gives the vertex attributes fixed places only when the shader names them; without the list the
    // graphics driver chooses the order, and the ground in Borya's window was missing. Order as in the format BLOCK.
    @Test
    void theShaderNamesItsVertexAttributes() throws IOException {
        try (InputStream file = WindowShaderTest.class.getResourceAsStream(SHADER)) {
            assertNotNull(file);
            JsonObject shader = JsonParser.parseReader(new InputStreamReader(file, StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> names = new ArrayList<>();
            for (JsonElement name : shader.getAsJsonArray("attributes")) {
                names.add(name.getAsString());
            }

            assertEquals(List.of("Position", "Color", "UV0", "UV2", "Normal"), names);
        }
    }
}
