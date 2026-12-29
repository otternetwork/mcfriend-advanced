package net.donila.friend;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.donila.friend.platform.Events;
import net.donila.friend.platform.Network;
import net.donila.friend.platform.Platform;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The order in which the mod declares its packets. On Forge 1.20.1 a packet travels under its number in this order, not
 * under its id: a new packet goes last, and any change of the list needs a new ForgeNetwork.PROTOCOL_VERSION.
 *
 * <p>McFriend.init itself runs here, on a loader that only writes down the declarations: no other mods, not a
 * development start, no events.
 */
@Tag("modInit")
class PacketOrderTest {
    private static final List<String> IDS = new ArrayList<>();
    private static final List<String> LINES = new ArrayList<>();

    @TempDir
    static Path gameFolder;

    @BeforeAll
    static void startMod() {
        GameBootstrap.start();
        openRegistries();
        Platform.install(loader());
        McFriend.init();
    }

    /** The mod makes its items and entity types in init; the loaders open the same registries before it. */
    private static void openRegistries() {
        List<Registry<?>> registries = List.of(
            BuiltInRegistries.ENTITY_TYPE, BuiltInRegistries.ATTRIBUTE, BuiltInRegistries.ITEM, BuiltInRegistries.MENU,
            BuiltInRegistries.SOUND_EVENT
        );
        for (Registry<?> registry : registries) {
            ((MappedRegistry<?>)registry).unfreeze();
        }
    }

    private static Platform loader() {
        Network network = answering(Network.class, PacketOrderTest::declared);
        Events events = answering(Events.class, (method, arguments) -> null);
        net.donila.friend.platform.Registry registry = answering(
            net.donila.friend.platform.Registry.class,
            // register returns the value it was given.
            (method, arguments) -> method.getName().equals("register") ? arguments[2] : null
        );
        return answering(Platform.class, (method, arguments) -> switch (method.getName()) {
            case "network" -> network;
            case "events" -> events;
            case "registry" -> registry;
            case "gameDir", "configDir" -> gameFolder;
            case "modVersion" -> "test";
            case "isDevelopment", "isModLoaded" -> false;
            default -> throw new UnsupportedOperationException("init asks the loader for " + method);
        });
    }

    private static Object declared(Method method, Object[] arguments) {
        String direction = switch (method.getName()) {
            case "s2c" -> "to client";
            case "c2s" -> "to server";
            default -> null;
        };
        if (direction != null) {
            String id = PacketBytes.declaredId(arguments[0]);
            LINES.add(IDS.size() + ", " + id + ", " + direction);
            IDS.add(id);
        }

        return null;
    }

    @FunctionalInterface
    private interface Answer {
        Object to(Method method, Object[] arguments);
    }

    private static <T> T answering(Class<T> type, Answer answer) {
        return type.cast(Proxy.newProxyInstance(
            type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) -> answer.to(method, arguments)
        ));
    }

    @Test
    void everyPacketIsDeclaredOnce() throws IOException, URISyntaxException, ClassNotFoundException {
        assertEquals(IDS.size(), new HashSet<>(IDS).size(), "a packet is declared twice: " + IDS);
        assertEquals(PacketBytesTest.packetsOfTheMod().size(), IDS.size(), "packet classes, declared packets: " + IDS);
    }

    @Test
    void orderStaysTheSame() throws IOException {
        StoredFiles.check("packet_order.txt", String.join("\n", LINES) + "\n");
    }
}
