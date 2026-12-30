package net.donila.friend.talk;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Pattern;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.mind.Llm;
import net.donila.friend.mind.Settings;
import net.donila.friend.platform.Platform;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class BoryaChat {
    private static final Pattern ADDRESS = Pattern.compile(
        "^(?:@?(?:Боря|Borya)\\s*[,!:—-]\\s*|@(?:Боря|Borya)\\s+)(\\S.*)$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS
    );
    private static final int MAX_REPLY_CODE_POINTS = 360;
    private static final Set<BoryaEntity> PENDING = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** The latest question asked while he was still thinking, one per Borya. Server thread only. */
    private static final Map<BoryaEntity, Runnable> WAITING = new WeakHashMap<>();

    private static final ChatMemory MEMORY = new ChatMemory();

    /** Everyone who was here since the server started: players also ask about those who left. Server thread only. */
    private static final Set<String> SEEN_NAMES = new HashSet<>();

    private BoryaChat() {
    }

    public static void register() {
        Platform.get().events().playerJoin((player, server) -> {
            SEEN_NAMES.add(player.getGameProfile().getName());
            // An answer that came while the connection dropped may have been stored after the forget at leaving
            MEMORY.forget(player.getUUID());
        });
        Platform.get().events().playerDisconnect((player, server) -> MEMORY.forget(player.getUUID()));
        Platform.get().events().serverStopped(server -> {
            SEEN_NAMES.clear();
            // Its values hold the player and the Borya
            WAITING.clear();
            MEMORY.forgetAll();
        });
    }

    /** The AI was switched off. From any thread. */
    public static void forgetAll() {
        MEMORY.forgetAll();
    }

    public static void onMessage(ServerPlayer from, String message) {
        var addressed = ADDRESS.matcher(message.strip());
        if (!addressed.matches() || from.isSpectator()) return;

        MinecraftServer server = from.serverLevel().getServer();
        if (server.isSameThread()) {
            request(server, from, addressed.group(1));
        } else {
            String question = addressed.group(1);
            server.execute(() -> request(server, from, question));
        }
    }

    private static void request(MinecraftServer server, ServerPlayer from, String question) {
        int cleared = MEMORY.timesCleared();
        Settings settings = Settings.get();
        double range = Math.min(24.0, settings.hearingRange);
        if (!settings.enabled || !(range > 0) || server.getPlayerList().getPlayer(from.getUUID()) != from) return;

        double maxDistance = range * range;
        BoryaEntity borya = from.serverLevel().getEntities(ModEntities.BORYA, candidate ->
                canAnswer(from, candidate, maxDistance))
            .stream().min(Comparator.comparingDouble(from::distanceToSqr)).orElse(null);
        if (borya == null) return;
        if (!PENDING.add(borya)) {
            // Ещё думает над прошлым вопросом: последний новый ждёт, а не пропадает молча
            WAITING.put(borya, () -> request(server, from, question));
            return;
        }

        Llm.Settings provider = settings.forRequest();
        Set<String> names = playerNames(server);
        String asked = ChatPrompt.withoutNames(question, names);
        String language = PlayerLanguage.code(from);
        var between = new ChatMemory.Between(from.getUUID(), borya.getUUID());
        var setting = new ChatMemory.Setting(provider.url(), provider.model(), language);
        CompletableFuture<String> response;
        try {
            response = Llm.ask(provider, ChatPrompt.of(borya, language, names),
                MEMORY.earlier(between, setting, names, System.nanoTime()), asked);
        } catch (RejectedExecutionException full) {
            PENDING.remove(borya);
            return;
        }

        response.whenComplete((answer, failure) ->
            server.execute(() -> {
                PENDING.remove(borya);
                Runnable next = WAITING.remove(borya);
                if (next != null) server.execute(next);
                if (failure != null) {
                    McFriend.LOGGER.warn("Боря: модель не ответила на обращение в чате");
                    return;
                }
                if (answer == null || answer.isBlank()) {
                    McFriend.LOGGER.warn("Боря: модель вернула пустой ответ на обращение в чате");
                    return;
                }
                Settings current = Settings.get();
                if (!current.enabled || !provider.equals(current.forRequest())
                        || server.getPlayerList().getPlayer(from.getUUID()) != from || !canAnswer(from, borya, maxDistance)) return;

                String text = answer.strip().replaceAll("\\s+", " ");
                int codePoints = text.codePointCount(0, text.length());
                if (codePoints > MAX_REPLY_CODE_POINTS) {
                    text = text.substring(0, text.offsetByCodePoints(0, MAX_REPLY_CODE_POINTS)) + "…";
                }
                borya.bubble().say2(text, "спокойно", BoryaChat.class);
                Platform.get().sendToPlayer(from, new ChatReply(borya.getName().getString(), text));
                MEMORY.remember(between, setting, cleared, new Llm.Exchange(asked, text), playerNames(server),
                    System.nanoTime());
            }));
    }

    /** The names that must not leave the server ({@link ChatPrompt#withoutNames}). */
    private static Set<String> playerNames(MinecraftServer server) {
        Set<String> names = new HashSet<>(SEEN_NAMES);
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            names.add(online.getGameProfile().getName());
        }
        Collections.addAll(names, server.getPlayerList().getWhiteListNames());
        return names;
    }

    private static boolean canAnswer(ServerPlayer from, BoryaEntity borya, double maxDistance) {
        return from.isAlive() && !from.isSpectator() && borya.isAlive() && !borya.isSleeping() && !borya.inFaint()
            && borya.level() == from.level() && borya.distanceToSqr(from) <= maxDistance;
    }
}
