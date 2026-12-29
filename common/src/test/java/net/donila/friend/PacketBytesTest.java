package net.donila.friend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.donila.friend.debug.BoxReport;
import net.donila.friend.debug.ChiselMode;
import net.donila.friend.debug.HoldKeys;
import net.donila.friend.debug.PathReport;
import net.donila.friend.debug.RouteReport;
import net.donila.friend.debug.TraceMode;
import net.donila.friend.entity.WorldLoaded;
import net.donila.friend.glow.TrackPayload;
import net.donila.friend.home.BoryaBeds;
import net.donila.friend.home.HomeOnMap;
import net.donila.friend.home.HomeZones;
import net.donila.friend.home.PlacedAsk;
import net.donila.friend.home.PlacedMarks;
import net.donila.friend.home.StoragePaws;
import net.donila.friend.okno.BoryaWindowBeings;
import net.donila.friend.okno.BoryaWindowFigure;
import net.donila.friend.okno.BoryaWindowOpen;
import net.donila.friend.okno.BoryaWindowState;
import net.donila.friend.okno.BoryaWindowWorld;
import net.donila.friend.okno.SpeechHistoryPacket;
import net.donila.friend.skills.MineWindow;
import net.donila.friend.skills.SkillSync;
import net.donila.friend.talk.CarrySpeech;
import net.donila.friend.talk.ChatReply;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.task.CraftingTableShow;
import net.donila.friend.task.OrderAsk;
import net.donila.friend.task.OrderQueueState;
import net.donila.friend.task.OrderState;
import net.donila.friend.wheel.WheelAsk;
import net.donila.friend.wheel.WheelPick;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData.DataValue;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The bytes of every packet stay as they are in the stored files, so a client and a server of different builds of one
 * version understand each other. PacketBytes is the part that differs between the game versions.
 */
class PacketBytesTest {
    private static final String FOLDER = "packets";
    private static final int BYTES_IN_LINE = 32;
    private static final BlockPos HERE = new BlockPos(-1200, -40, 3456);
    private static final BlockPos THERE = new BlockPos(17, 200, -90000);
    private static final BlockPos FAR = new BlockPos(5, 6, 7);

    @BeforeAll
    static void startGame() {
        GameBootstrap.start();
    }

    /**
     * Values of one packet differ from each other, so two swapped fields change the bytes. A packet with several forms
     * (a missing value, a short form) has a sample of each.
     */
    private static List<Object> samples() throws ReflectiveOperationException {
        List<Object> samples = new ArrayList<>();
        samples.add(new BoxReport(true, HERE, false, THERE));
        samples.add(new ChiselMode(true));
        samples.add(new HoldKeys(true, false, false));
        samples.add(new HoldKeys(false, true, false));
        samples.add(new HoldKeys(false, false, true));
        samples.add(new PathReport(300, List.of(HERE, THERE), 4, List.of(FAR), HERE, List.of(THERE), List.of(FAR, HERE)));
        samples.add(new PathReport(301, List.of(), 2, List.of(), null, List.of(), List.of()));
        samples.add(new RouteReport(302, List.of(HERE, THERE), List.of(3, -1), 4, FAR, 5, 6.5F, 700));
        samples.add(new RouteReport(303, List.of(), List.of(), 0, null, 1));
        samples.add(new TraceMode(true));
        samples.add(new WorldLoaded());
        samples.add(new TrackPayload(TrackPayload.SEARCH_FOUND));
        samples.add(new TrackPayload(TrackPayload.POS, 1.5, -2.25, 3.75, true));
        samples.add(new TrackPayload(TrackPayload.POS, 0.0, 0.0, 0.0, false));
        samples.add(new BoryaBeds(new long[]{HERE.asLong(), THERE.asLong()}));
        samples.add(new HomeOnMap(HERE));
        samples.add(new HomeOnMap(null));
        samples.add(new HomeZones(List.of(
            new HomeZones.Zone(
                new float[]{1.5F, 2.5F, 3.5F}, new float[]{-1.5F, -2.5F, -3.5F}, -60, 70, 0.75F, 5,
                new float[]{0.1F, 0.2F, 0.3F, 0.4F}, 0.6F, 0.7F, HomeZones.CAMP_ROLE
            ),
            new HomeZones.Zone(
                new float[]{8.0F}, new float[]{9.0F}, 10, 11, 0.5F, 12, new float[]{0.0F, 0.0F, 0.0F, 1.0F}, 0.8F, 0.9F, -1
            )
        )));
        samples.add(new PlacedAsk(48));
        samples.add(new PlacedMarks(new long[]{THERE.asLong(), FAR.asLong()}));
        samples.add(new StoragePaws(ResourceLocation.tryParse("minecraft:the_nether"), new long[]{HERE.asLong(), 1L}));
        samples.add(new BoryaWindowBeings(List.of(
            new BoryaWindowBeings.Being(
                304, ResourceLocation.tryParse("minecraft:player"), 1.25, 64.5, -3.75, 10.0F, 20.0F, 30.0F, 40.0F, 500,
                entityData(), equipment(), 0.25F, true, 6, 7, profile(), 8
            ),
            new BoryaWindowBeings.Being(
                305, ResourceLocation.tryParse("minecraft:cow"), 4.25, 65.5, -6.75, 11.0F, 21.0F, 31.0F, 41.0F, 501,
                List.of(), equipment(), 0.5F, false, 3, 4, null, 5
            )
        )));
        samples.add(new BoryaWindowFigure(
            306, 1.25, 64.5, -3.75, 502, entityData(), equipment(), 0.25F, true, 6, 7, 0.75F, false, 32, -1,
            10.0F, 20.0F, 30.0F, 40.0F
        ));
        samples.add(new BoryaWindowFigure(
            307, 2.25, 65.5, -4.75, 503, List.of(), equipment(), 0.5F, false, 8, 9, 0.625F, true, 33, 3,
            11.0F, 21.0F, 31.0F, 41.0F
        ));
        samples.add(new BoryaWindowOpen());
        samples.add(new BoryaWindowState(
            308, -10, 64, 20, 18.5F, 20.0F, 7.5F, 10.0F, 3.5F, 9.0F, "Рубит дерево", wornPickaxe(), 2,
            new ItemStack(Items.BREAD, 5), PacketBytes.named(Items.SHIELD, "Щит"), 0.1F, 0.2F, 0.3F, 0.4F, 6
        ));
        samples.add(new BoryaWindowWorld(
            309, List.of(new BoryaWindowWorld.Piece(HERE.asLong(), new byte[]{1, 2, 3}, new byte[]{4, 5}, new byte[]{-6})),
            new long[]{THERE.asLong(), FAR.asLong()}
        ));
        samples.add(new SpeechHistoryPacket(data()));
        samples.add(new MineWindow());
        samples.add(new CarrySpeech("Привет", "радость"));
        samples.add(new ChatReply("Боря", "Мяу"));
        samples.add(new PlayerLanguage("en_us"));
        samples.add(new CraftingTableShow(true, false));
        samples.add(new OrderAsk(OrderAsk.QUEUE_MINE, "minecraft:cobblestone", 64));
        samples.add(new OrderQueueState(6, List.of(
            new OrderQueueState.Entry(1, OrderState.CRAFT, "minecraft:iron_pickaxe", 2, "Alex"),
            new OrderQueueState.Entry(3, OrderState.MINE, "minecraft:cobblestone", 64, "Sam")
        )));
        samples.add(new OrderState(
            true, 2, "почему", "почему не добыть", "отказ", OrderState.CRAFT, "minecraft:iron_pickaxe", 5, 4, 3, "плавит",
            "minecraft:iron_ingot", 200, "Alex"
        ));
        samples.add(new WheelAsk(HERE.asLong()));
        samples.add(new WheelPick("дневник_отдай", THERE.asLong()));
        samples.add(new WheelShow("Что делать?", List.of(
            new WheelShow.Answer("спать", "Ложись спать", false, "Ещё день", "дом"),
            new WheelShow.Answer("идти", "Идём", true, "", "прогулка")
        ), FAR.asLong()));

        samples.add(hidden("net.donila.friend.module.recovery.RecoveryNetwork$Buy", 200));
        samples.add(hidden("net.donila.friend.module.recovery.RecoveryNetwork$State", 201, 2, 300, HERE));
        samples.add(hidden("net.donila.friend.module.recovery.RecoveryNetwork$State", 1, 2, 3, null));
        samples.add(hidden("net.donila.friend.skills.HomeSkillNetwork$Buy", 202));
        samples.add(hidden("net.donila.friend.skills.HomeSkillNetwork$State", 203, 40000, 300, 4));
        samples.add(hidden("net.donila.friend.skills.SkillSync$Snapshot", 310, data()));
        samples.add(hidden("net.donila.friend.skills.SkillSync$Buy", "fight", "м1"));
        samples.add(hidden("net.donila.friend.skills.SkillSync$ShowTier", "mine", 300));
        samples.add(hidden("net.donila.friend.skills.SkillSync$ShowTree", "mine", List.of(1, 300), List.of("к1", "к2")));
        samples.add(hidden("net.donila.friend.skills.SkillSync$Notice", 204));
        return samples;
    }

    /** A packet declared private inside the class that sends it. */
    private static Object hidden(String className, Object... values) throws ReflectiveOperationException {
        Constructor<?>[] constructors = Class.forName(className).getDeclaredConstructors();
        assertEquals(1, constructors.length, className);
        constructors[0].setAccessible(true);
        return constructors[0].newInstance(values);
    }

    /** Only the packet around the tag is checked here; its real keys are in WorldSkillsTest and SpeechHistoryTest. */
    private static CompoundTag data() {
        CompoundTag data = new CompoundTag();
        data.putString("text", "Привет");
        data.putInt("count", 5);
        data.putLong("time", 123456789012L);
        return data;
    }

    private static ItemStack wornPickaxe() {
        ItemStack pickaxe = new ItemStack(Items.IRON_PICKAXE);
        pickaxe.setDamageValue(17);
        return pickaxe;
    }

    /** At most one component on a stack: 1.21.1 writes several in an order that changes from run to run. */
    private static List<ItemStack> equipment() {
        List<ItemStack> equipment = List.of(
            wornPickaxe(), new ItemStack(Items.TORCH, 40), ItemStack.EMPTY, PacketBytes.named(Items.STICK, "Палка"),
            ItemStack.EMPTY, new ItemStack(Items.IRON_HELMET)
        );
        // The packets send items in this order and do not name the slots.
        List<EquipmentSlot> slots = List.of(
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST,
            EquipmentSlot.HEAD
        );
        assertEquals(slots, BoryaWindowFigure.PLACE);
        assertEquals(slots.size(), equipment.size());
        return equipment;
    }

    private static List<DataValue<?>> entityData() {
        List<DataValue<?>> values = new ArrayList<>();
        values.add(value(0, EntityDataSerializers.BYTE, (byte)32));
        values.add(value(1, EntityDataSerializers.INT, 300));
        values.add(value(9, EntityDataSerializers.FLOAT, 18.5F));
        values.add(value(17, EntityDataSerializers.STRING, "Боря"));
        values.add(value(18, EntityDataSerializers.BOOLEAN, true));
        return values;
    }

    private static <T> DataValue<T> value(int id, EntityDataSerializer<T> serializer, T value) {
        return new DataValue<>(id, serializer, value);
    }

    private static GameProfile profile() {
        GameProfile profile = new GameProfile(new UUID(12L, 34L), "Alex");
        profile.getProperties().put("textures", new Property("textures", "picture", "signature"));
        return profile;
    }

    private static Map<Class<?>, List<Object>> samplesByPacket() throws ReflectiveOperationException {
        return samples().stream().collect(Collectors.groupingBy(Object::getClass, LinkedHashMap::new, Collectors.toList()));
    }

    /** Every packet class of the compiled mod, private ones too. */
    static Set<String> packetsOfTheMod() throws IOException, URISyntaxException, ClassNotFoundException {
        Path classes = Path.of(McFriend.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertTrue(Files.isDirectory(classes), "not a folder with classes: " + classes);
        List<Path> files;
        try (Stream<Path> all = Files.walk(classes)) {
            files = all.filter(file -> file.toString().endsWith(".class")).toList();
        }

        String packetName = PacketBytes.PACKET.getName().replace('.', '/');
        Set<String> packets = new TreeSet<>();
        for (Path file : files) {
            // A packet class names the interface in its bytes; the others need not be loaded.
            if (!Files.readString(file, StandardCharsets.ISO_8859_1).contains(packetName)) {
                continue;
            }

            String path = classes.relativize(file).toString();
            String name = path.substring(0, path.length() - ".class".length()).replace(File.separatorChar, '.');
            Class<?> found = Class.forName(name, false, PacketBytesTest.class.getClassLoader());
            if (PacketBytes.PACKET.isAssignableFrom(found) && !found.isInterface()) {
                packets.add(name);
            }
        }

        assertFalse(packets.isEmpty(), "no packet classes in " + classes);
        return packets;
    }

    private static String fileName(Class<?> packet) {
        return packet.getName().substring("net.donila.friend.".length()).replace('$', '.') + ".txt";
    }

    @Test
    void everyPacketHasASample() throws IOException, URISyntaxException, ReflectiveOperationException {
        Set<String> withSample = new TreeSet<>();
        samplesByPacket().keySet().forEach(packet -> withSample.add(packet.getName()));
        assertEquals(packetsOfTheMod(), withSample, "packet classes of the mod and packets in samples() differ");
    }

    @Test
    void everyPacketHasItsOwnId() throws ReflectiveOperationException {
        Map<String, Class<?>> packets = new LinkedHashMap<>();
        for (Map.Entry<Class<?>, List<Object>> entry : samplesByPacket().entrySet()) {
            Class<?> other = packets.put(PacketBytes.id(entry.getValue().get(0)), entry.getKey());
            assertNull(other,"same id as " + entry.getKey());
        }
    }

    /** The other side knows only the numbers. */
    @Test
    void numbersOfActionsStayTheSame() {
        assertEquals(0, OrderAsk.WATCH);
        assertEquals(1, OrderAsk.CLOSE);
        assertEquals(2, OrderAsk.CRAFT);
        assertEquals(3, OrderAsk.MINE);
        assertEquals(4, OrderAsk.CANCEL);
        assertEquals(5, OrderAsk.QUEUE_CRAFT);
        assertEquals(6, OrderAsk.QUEUE_MINE);
        assertEquals(7, OrderAsk.QUEUE_REMOVE);
        assertEquals(8, OrderAsk.QUEUE_EARLIER);
        assertEquals(9, OrderAsk.QUEUE_LATER);

        assertEquals(0, TrackPayload.PASSIVE);
        assertEquals(1, TrackPayload.SEARCH_ON);
        assertEquals(2, TrackPayload.SEARCH_OFF);
        assertEquals(3, TrackPayload.SEARCH_FOUND);
        assertEquals(4, TrackPayload.POS);

        assertEquals(0, SkillSync.FIGHT_LOCK_BROKE);
        assertEquals(1, SkillSync.FIGHT_LOCK_CLOSED);
        assertEquals(2, SkillSync.MINE_PICKAXE_SHOWN);
        assertEquals(3, SkillSync.MINE_WINDOW_OPENED);
        assertEquals(4, SkillSync.MINE_BACK_IN_GAME);
    }

    @Test
    void noStoredFileIsLeftOfARemovedPacket() throws IOException, ReflectiveOperationException {
        Set<String> unknown = StoredFiles.names(FOLDER);
        samplesByPacket().keySet().forEach(packet -> unknown.remove(fileName(packet)));
        assertEquals(Set.of(), unknown, "stored files without a packet: delete them if the packet was removed on purpose");
    }

    @TestFactory
    List<DynamicTest> bytesStayTheSame() throws ReflectiveOperationException {
        List<DynamicTest> tests = new ArrayList<>();
        samplesByPacket().forEach((packet, samples) ->
            tests.add(DynamicTest.dynamicTest(packet.getName(), () -> checkBytes(packet, samples))));
        return tests;
    }

    private static void checkBytes(Class<?> packet, List<Object> samples) throws Exception {
        StringBuilder text = new StringBuilder(PacketBytes.id(samples.get(0))).append('\n');
        for (int i = 0; i < samples.size(); i++) {
            byte[] bytes = PacketBytes.write(samples.get(i));
            text.append("sample ").append(i + 1).append(", ").append(bytes.length).append(" bytes\n").append(hex(bytes));

            ByteBuf incoming = Unpooled.wrappedBuffer(bytes);
            Object read = PacketBytes.read(packet, incoming);
            assertEquals(0, incoming.readableBytes(), "bytes not read, sample " + (i + 1));
            assertEquals(hex(bytes), hex(PacketBytes.write(read)), "read and written again, sample " + (i + 1));
        }

        StoredFiles.check(FOLDER + "/" + fileName(packet), text.toString());
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (int from = 0; from < bytes.length; from += BYTES_IN_LINE) {
            int to = Math.min(bytes.length, from + BYTES_IN_LINE);
            text.append(HexFormat.of().formatHex(bytes, from, to)).append('\n');
        }

        return text.toString();
    }
}
