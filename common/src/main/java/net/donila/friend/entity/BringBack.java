package net.donila.friend.entity;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.debug.BoryaCommand;
import net.donila.friend.mind.Settings;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.task.Departure;
import net.donila.friend.task.OtherWorld;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Вернуть Борю, который ушёл навсегда ({@link Departure}) или погиб по-настоящему (/kill, пустота): колокольчик
 * ({@code item/BoryaBell}) и {@code /borya return}. По мотивам Serj-Kir/mcfriend-remake {@code item/BoryaEggItem}.
 *
 * <p>Боря в мире один и ничей, поэтому второго создать нельзя: зовём, только когда его нет нигде — ни среди
 * загруженных сущностей всех миров (в том числе лежащим без сознания, его поднимают, а не зовут заново), ни в
 * незагруженном куске (запись {@link OwnLoading}), ни на руках у игрока (Carry On хранит его в данных игрока, в
 * сети или нет). Навыки лежат в мире ({@code mcfriend_skills}) и остаются; рюкзак, дом и дневник были в нём самом
 * и ушли вместе с ним — новый Боря приходит, как в новом мире ({@link Appearance#appeared}), но без стартового
 * набора: земля и кирка из первого появления остались там, где он умер.
 */
public final class BringBack {
    private static final String BORYA_ID = "mcfriend:borya";
    private static final String[] RETURN_LINES = new String[]{
        "Я вернулся. Давай в этот раз без глупостей, ладно?",
        "Ну вот, я снова здесь. Соскучились?",
        "Я вернулся. Рюкзак пустой, начнём сначала."
    };

    private BringBack() {
    }

    /** {@code /borya return [игрок]} — то же, что колокольчик, для оператора; без игрока зовёт к себе. */
    public static void register() {
        Platform.get().events().registerCommands((dispatcher, registry, environment) -> dispatcher.register(
            Commands.literal("borya")
                .requires(BoryaCommand::rootAllowed)
                .then(Commands.literal("return").requires(source -> source.hasPermission(2))
                    .executes(c -> command(c.getSource(), c.getSource().getPlayer()))
                    .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> command(c.getSource(), EntityArgument.getPlayer(c, "player")))))
        ));
    }

    private static int command(CommandSourceStack source, ServerPlayer player) {
        if (player == null) {
            source.sendFailure(Component.literal(tr(null, "Позвать Борю можно только к игроку: /borya return <игрок>")));
            return 0;
        }

        String whyNot = bring(player);
        if (!whyNot.isEmpty()) {
            source.sendFailure(Component.literal(whyNot));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(tr(source.getPlayer(), "Боря вернулся")), false);
        return 1;
    }

    /**
     * Почему звать нельзя, на языке игрока; пустая строка — можно. Записи {@link OwnLoading} о Боре, которого в его
     * загруженном куске нет, кладёт в {@code stale}: снимать их можно, только когда все проверки прошли (игрок мог
     * выйти, когда Боря сидел с ним в лодке, — тогда Боря в данных игрока, а запись нужна, когда тот вернётся).
     * Та же проверка не даёт второго Борю при первом входе в мир ({@link Appearance}).
     */
    static String whyNot(ServerPlayer player, List<Runnable> stale) {
        MinecraftServer server = player.getServer();
        if (server == null || !OtherWorld.top(player.level())) {
            return tr(player, "Боря живёт только в обычном мире: позови его там");
        }

        for (ServerLevel level : server.getAllLevels()) {
            for (BoryaEntity borya : level.getEntities(ModEntities.BORYA, anyOne -> true)) {
                // Убранный при загрузке (Departure: «ушёл навсегда») остаётся в списке до перезахода - это не Боря.
                if (borya.isRemoved()) {
                    continue;
                }
                BlockPos where = borya.blockPosition();
                String place = level.dimension().location().toString();
                return borya.perished()
                    ? String.format(Locale.ROOT, tr(player, "Боря лежит без сознания (%s, у %d %d %d): подними его"),
                        place, where.getX(), where.getY(), where.getZ())
                    : String.format(Locale.ROOT, tr(player, "Боря и так в мире (%s, у %d %d %d)"),
                        place, where.getX(), where.getY(), where.getZ());
            }
        }

        for (ServerLevel level : server.getAllLevels()) {
            OwnLoading data = OwnLoading.of(level);
            for (Map.Entry<UUID, Long> saved : data.saved().entrySet()) {
                ChunkPos piece = new ChunkPos(saved.getValue());
                if (level.areEntitiesLoaded(piece.toLong()) && level.getEntity(saved.getKey()) == null) {
                    stale.add(() -> {
                        data.forget(saved.getKey());
                        McFriend.LOGGER.info("Боря: возвращение — в куске {} ({}) его нет, запись {} снята",
                            piece, level.dimension().location(), saved.getKey());
                    });
                    continue;
                }
                int radius = Settings.get().ownLoading();
                level.getChunkSource().addRegionTicket(OwnLoading.ALARM, piece, radius, piece);
                return String.format(Locale.ROOT,
                    tr(player, "Боря где-то в мире (%s, у %d %d), но там не загружено. Бужу то место: попробуй ещё раз через пару секунд"),
                    level.dimension().location().toString(), piece.getMiddleBlockX(), piece.getMiddleBlockZ());
            }
        }

        for (ServerPlayer someone : server.getPlayerList().getPlayers()) {
            if (holdsBorya(someone.saveWithoutId(new CompoundTag()))) {
                return String.format(Locale.ROOT, tr(player, "Боря у игрока %s, на руках или в вещах: пусть отпустит его"),
                    someone.getGameProfile().getName());
            }
        }

        String offline = offlineHolder(server);
        if (offline != null) {
            return String.format(Locale.ROOT, tr(player, "Боря сохранён у игрока %s, а он не в сети: пусть зайдёт и отпустит его"),
                offline);
        }
        return "";
    }

    /** Позвать Борю к игроку, если можно. Возвращает пустую строку при успехе, иначе причину на языке игрока. */
    public static String bring(ServerPlayer player) {
        List<Runnable> stale = new ArrayList<>();
        String whyNot = whyNot(player, stale);
        if (!whyNot.isEmpty()) {
            McFriend.LOGGER.info("Боря: возвращение для {} — нельзя: {}", player.getGameProfile().getName(), whyNot);
            return whyNot;
        }

        stale.forEach(Runnable::run);
        MinecraftServer server = player.getServer();
        Departure.cameBack(server);
        BoryaEntity borya = Appearance.appeared(player, false);
        if (borya == null) {
            return tr(player, "Не вышло позвать Борю: попробуй ещё раз");
        }

        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.PORTAL, borya.getX(), borya.getY() + borya.getBbHeight() * 0.5, borya.getZ(),
            160, 0.6, borya.getBbHeight() * 0.5, 0.6, 0.8);
        level.playSound(null, borya.getX(), borya.getY(), borya.getZ(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.0F, 1.2F);
        borya.bubble().say2(RETURN_LINES[borya.getRandom().nextInt(RETURN_LINES.length)]);
        String name = player.getGameProfile().getName();
        for (ServerPlayer someone : server.getPlayerList().getPlayers()) {
            someone.sendSystemMessage(Component.literal(String.format(Locale.ROOT, tr(someone, "%s вернул Борю"), name)));
        }
        McFriend.LOGGER.info("Боря: вернулся — позвал {}, {}", name, borya.blockPosition().toShortString());
        return "";
    }

    /** Боря лежит в сохранённых данных игроков не в сети (Carry On пишет его в данные игрока). */
    private static String offlineHolder(MinecraftServer server) {
        File[] files = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).toFile().listFiles((folder, name) -> name.endsWith(".dat"));
        if (files == null) {
            return null;
        }

        for (File file : files) {
            UUID who;
            try {
                who = UUID.fromString(file.getName().substring(0, file.getName().length() - ".dat".length()));
            } catch (IllegalArgumentException notPlayer) {
                continue;
            }
            if (server.getPlayerList().getPlayer(who) != null) {
                continue;
            }

            try {
                if (holdsBorya(NbtIo.readCompressed(file.toPath(), NbtAccounter.unlimitedHeap()))) {
                    return server.getProfileCache() == null ? who.toString()
                        : server.getProfileCache().get(who).map(profile -> profile.getName()).orElse(who.toString());
                }
            } catch (IOException unreadable) {
                McFriend.LOGGER.warn("Боря: возвращение — не прочитал {}", file.getName(), unreadable);
            }
        }
        return null;
    }

    private static boolean holdsBorya(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if (BORYA_ID.equals(compound.getString("id"))) {
                return true;
            }
            for (String key : compound.getAllKeys()) {
                if (holdsBorya(compound.get(key))) {
                    return true;
                }
            }
        } else if (tag instanceof ListTag list) {
            for (Tag item : list) {
                if (holdsBorya(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String tr(Player player, String russian) {
        return PlayerLanguage.tr(player, russian);
    }
}
