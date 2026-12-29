package net.donila.friend.entity;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.platform.Platform;
import net.donila.friend.McFriend;
import net.donila.friend.item.FormerOwnerPickaxe;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.task.Spots;
import net.donila.friend.task.Teleport;
import net.donila.friend.task.Departure;





import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

public final class Appearance extends SavedData {
    private static final String NAME = "mcfriend_borya_appeared";
    private static final Factory<Appearance> FACTORY = new Factory<>(Appearance::new, Appearance::load, null);
    private static final long FIRST_BOTTOM = 1L;
    public static boolean firstBottomOnPrepWall;
    private static final boolean WALL = System.getProperty("fabric-api.gametest") != null;
    private boolean decision;
    /** Решено по-настоящему: до 1.3.6 «решено» ставилось и там, где Боря так и не появился. */
    private boolean certain;
    private static final Set<UUID> LOADED = ConcurrentHashMap.newKeySet();

    public static boolean firstBottom(Level world3) {
        return (!WALL || firstBottomOnPrepWall) && world3.getGameTime() / 24000L < 1L && world3.getDayTime() / 24000L < 1L;
    }

    private Appearance() {
    }

    private static Appearance load(CompoundTag TAG, Provider registries) {
        Appearance memory = new Appearance();
        memory.decision = TAG.getBoolean("решено");
        memory.certain = TAG.getBoolean("точно");
        return memory;
    }

    public CompoundTag save(CompoundTag nbt, Provider registryLookup) {
        nbt.putBoolean("решено", this.decision);
        nbt.putBoolean("точно", this.certain);
        return nbt;
    }

    public static void register() {
        Platform.get().events().playerJoin((connection, server) -> entered(connection, server));
        Platform.get().events().playerDisconnect((connection, server) -> LOADED.remove(connection.getUUID()));
        Platform.get().network().c2s(WorldLoaded.TYPE, WorldLoaded.CODEC);
        Platform.get().network().onServer(WorldLoaded.TYPE, (sign, context) -> context.server().execute(() -> loaded2(context.player())));
    }

    public static void loaded2(ServerPlayer player) {
        if (player != null) {
            LOADED.add(player.getUUID());
        }
    }

    static boolean loaded(Player player) {
        return LOADED.contains(player.getUUID());
    }

    public static void greet(BoryaEntity borya) {
        if (!Lines.know(Lines.FIRST_PHRASE)) {
            borya.greet(false);
        } else {
            for (Player player : borya.level().players()) {
                if (player.isAlive()
                    && !player.isSpectator()
                    && loaded(player)
                    && Teleport.onPrepScreenN(player, borya)
                    && Remark.say2(borya, Lines.FIRST_PHRASE, null)) {
                    borya.greet(false);
                    McFriend.LOGGER.info("Боря: новый мир — ты меня увидел, первая фраза");
                    return;
                }
            }
        }
    }

    private static void entered(ServerPlayer player, MinecraftServer server) {
        LOADED.remove(player.getUUID());
        if (System.getProperty("fabric-api.gametest") == null) {
            ServerLevel world3 = server.overworld();
            Appearance memory = (Appearance)world3.getDataStorage().computeIfAbsent(FACTORY, "mcfriend_borya_appeared");
            if (!memory.decision || !memory.certain && neverLived(server)) {
                firstJoin(player, world3, memory);
            }
        }
    }

    /**
     * Первый вход в мир, где Бори ещё не было: он появляется рядом с игроком, когда бы тот ни зашёл. «решено» ставим,
     * только когда Боря уже есть — появился сейчас или уже где-то в мире (проверка колокольчика
     * {@link BringBack#whyNot}), или когда он ушёл навсегда. Не в обычном мире или не вышло — попробуем при следующем
     * входе.
     */
    private static void firstJoin(ServerPlayer player, ServerLevel world3, Appearance memory) {
        String name = player.getGameProfile().getName();
        if (Departure.leave2(world3)) {
            memory.decided();
            McFriend.LOGGER.info("Боря: первый вход {} — он ушёл из этого мира навсегда, не появляюсь", name);
            return;
        }
        if (player.serverLevel() != world3) {
            McFriend.LOGGER.info("Боря: первый вход {} — не в обычном мире ({}), появлюсь при входе в обычный", name,
                player.serverLevel().dimension().location());
            return;
        }

        List<Runnable> stale = new ArrayList<>();
        String whyNot = BringBack.whyNot(player, stale);
        if (!whyNot.isEmpty()) {
            memory.decided();
            McFriend.LOGGER.info("Боря: первый вход {} — он уже есть, второго не создаю: {}", name, whyNot);
            return;
        }

        stale.forEach(Runnable::run);
        BoryaEntity borya = appeared(player, true);
        if (borya == null) {
            McFriend.LOGGER.warn("Боря: первый вход {} — не появился, попробую при следующем входе", name);
            return;
        }
        memory.decided();
        borya.greet(true);
    }

    /**
     * Боря здесь не жил ни разу: файла с тем, где он сохранён ({@link OwnLoading}), в мире нет, а появляется он вместе с
     * Борей и больше не пропадает. Так выглядит старый мир, куда мод до 1.3.6 добавили поздно: он решал, что Боря уже
     * появлялся. Смотрим файл, а не данные в памяти: пустые заводятся сами.
     */
    private static boolean neverLived(MinecraftServer server) {
        return Files.notExists(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(OwnLoading.NAME + ".dat"));
    }

    private void decided() {
        this.decision = true;
        this.certain = true;
        this.setDirty();
    }

    /**
     * Боря появляется рядом с игроком. Земля и кирка бывшего хозяина ({@code starterKit}) — только при первом появлении:
     * вернувшийся после смерти Боря её не получает, старая лежит там, где он умер.
     */
    public static BoryaEntity appeared(ServerPlayer player, boolean starterKit) {
        ServerLevel world3 = player.serverLevel();
        if (Departure.leave2(world3)) {
            McFriend.LOGGER.info("Боря: ушёл из этого мира навсегда — не появляюсь");
            return null;
        }

        BoryaEntity borya = (BoryaEntity)ModEntities.BORYA.create(world3);
        if (borya == null) {
            return null;
        }

        if (starterKit) {
            borya.bag().setItem(35, new ItemStack(Items.DIRT, 64));
            borya.bag().setItem(36, new ItemStack(Items.DIRT, 64));
            borya.bag().setItem(27, FormerOwnerPickaxe.newName());
            McFriend.LOGGER.info("Боря: первое появление — в мешке стартовый набор: 2x64 земли и кирка бывшего хозяина");
        }
        BlockPos ya = player.blockPosition();
        BlockPos place3 = Spots.near(world3, Spots.of(world3), ya, 2, 4, 4, 3, ya, borya.getBbHeight());
        Vec3 where = Vec3.atBottomCenterOf(place3 != null ? place3 : ya);
        float turns = (float)(Math.atan2(player.getZ() - where.z, player.getX() - where.x) * 180.0 / Math.PI) - 90.0F;
        borya.moveTo(where.x, where.y, where.z, turns, 0.0F);
        borya.setYHeadRot(turns);
        borya.finalizeSpawn(world3, world3.getCurrentDifficultyAt(borya.blockPosition()), MobSpawnType.COMMAND, null);
        if (!world3.addFreshEntity(borya)) {
            McFriend.LOGGER.warn("Боря: не появился — мир не принял его (addFreshEntity: занят UUID или появление отменено), {}",
                borya.blockPosition().toShortString());
            return null;
        }
        if (borya.isRemoved()) {
            McFriend.LOGGER.warn("Боря: не появился — его убрали сразу при появлении ({}), {}", borya.getRemovalReason(),
                borya.blockPosition().toShortString());
            return null;
        }
        McFriend.LOGGER.info("Боря: новый мир — появился рядом с тобой, {}", borya.blockPosition().toShortString());
        return borya;
    }
}
