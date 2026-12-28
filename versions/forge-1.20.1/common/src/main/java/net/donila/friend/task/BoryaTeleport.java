package net.donila.friend.task;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.debug.BoryaCommand;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.move.Heat;
import net.donila.friend.move.Terrain;
import net.donila.friend.okno.BoryaWindow;
import net.donila.friend.okno.BoryaWindowServer;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.OpenSkills;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.wheel.WheelShow;
import net.donila.friend.wood.Request;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * Teleporting with Borya on a server with a teleport mod: a player goes to Borya ({@code /borya tp}, {@code /tpa borya},
 * the far wheel), or calls him over ({@code /borya come}, the far wheel). Only while the server already has a teleport
 * mod (see {@link #teleportModPresent}): without one nobody gets a free teleport. Borya is shared, so he does not take
 * a request while another player is with him or he is busy with another player's job; the reply points to
 * {@code /tpa <player>}, and the teleport mod's own accept step decides.
 *
 * <p>The gate: TeleportCraft or a mod from {@code teleportcraft.mods} is loaded, or (with
 * {@code teleportcraft.detectTpa}) another mod registered a root {@code tpa} command. With TeleportCraft our
 * {@code borya}/{@code боря} are registered together with its {@code tpa}; to another mod's node they are added once
 * all mods registered their commands (first server tick and after every {@code /reload}), and only when the node is a
 * plain literal without a redirect or fork, so its requirement and arguments stay as they are.
 *
 * <p>A player's teleport posts the loader's teleport-command event first (the loader installs it, see
 * {@link #teleportCommand}), so TeleportCraft's {@code /back} remembers where the player came from, and other mods
 * can veto it.
 */
public final class BoryaTeleport implements FriendModule {
    // Also the prefix of the settings: servers already have teleportcraft.* in their file (1.21.1 uses teleport.*).
    public static final String ID = "teleportcraft";
    // Mods known to bring /tpa besides TeleportCraft; a server adds its own here.
    static final String TELEPORT_MODS = "teleportcraft,ftbessentials,essential_commands";
    private static final String[] TPA_NAMES = new String[]{"borya", "боря"};
    // Far-wheel items.
    public static final String TO_BORYA = "перенестись_к_боре";
    public static final String CALL = "позови_борю";
    // A player already this close does not need a teleport to him.
    static final double ALREADY_NEAR = 16.0;
    // His landing cell for a player: within this many blocks of him, reachable from his feet on foot.
    static final double LANDING_AROUND = 4.0;
    static final int LANDING_CELLS = 300;
    static final double LANDING_NOT_CLOSER = 1.5;
    // A line about a player popping up at most once a minute.
    static final long LINE_NOT_OFTEN = 1200L;
    private static final int[] ONE_STEP = new int[]{0, 1, -1};
    private static final double STANDING = 1.8;
    private static final Map<UUID, Long> TO_BORYA_IN = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> CALLED_IN = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SAID_IN = new ConcurrentHashMap<>();
    private static volatile TeleportCommand teleportCommand = (player, x, y, z) -> true;
    // Another mod's root "tpa" seen in the current command tree; the tree it was checked in.
    private static volatile boolean tpaFromMod;
    private static Commands checkedIn;

    /** The loader's teleport-command event: false when a mod cancelled the teleport. */
    public interface TeleportCommand {
        boolean allowed(ServerPlayer player, double x, double y, double z);
    }

    public static void register() {
        FriendModules.define(ID + ".toBorya", "true");
        FriendModules.define(ID + ".call", "true");
        FriendModules.define(ID + ".tpaAlias", "true");
        FriendModules.define(ID + ".wheel", "true");
        FriendModules.define(ID + ".remarks", "true");
        FriendModules.define(ID + ".fairRadius", "32");
        FriendModules.define(ID + ".toBoryaCooldown", "30");
        FriendModules.define(ID + ".callCooldown", "60");
        FriendModules.define(ID + ".mods", TELEPORT_MODS);
        FriendModules.define(ID + ".detectTpa", "true");
        // No required mod: the gate is checked on every request (teleportModPresent).
        FriendModules.register(ID, null, BoryaTeleport::new);
    }

    /** Called by the loader once: Forge posts {@code EntityTeleportEvent.TeleportCommand} here. */
    public static void teleportCommand(TeleportCommand check) {
        teleportCommand = check;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void init() {
        Platform.get().events().registerCommands((dispatcher, registry, environment) -> commands(dispatcher));
        if (!teleportCraft()) {
            Platform.get().events().serverTickEnd(BoryaTeleport::checkTpa);
            Platform.get().events().serverStopped(server -> {
                checkedIn = null;
                tpaFromMod = false;
            });
        }
    }

    static boolean option(String key) {
        return FriendModules.enabled(ID)
            && FriendModules.option(ID, true)
            && FriendModules.option(ID + "." + key, true)
            && teleportModPresent();
    }

    private static boolean teleportCraft() {
        return Platform.get().isModLoaded("teleportcraft");
    }

    /** The server already has a teleport mod: TeleportCraft, one from {@code .mods}, or another mod owns /tpa. */
    public static boolean teleportModPresent() {
        if (teleportCraft() || tpaFromMod && FriendModules.option(ID + ".detectTpa", true)) {
            return true;
        }

        for (String modId : FriendModules.text(ID + ".mods", TELEPORT_MODS).split(",")) {
            String trimmed = modId.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty() && Platform.get().isModLoaded(trimmed)) {
                return true;
            }
        }

        return false;
    }

    // Once per command tree: the first tick after start and after every /reload (it builds a new Commands). By then
    // every mod has registered its commands, whatever the loader's listener order.
    private static void checkTpa(MinecraftServer server) {
        Commands commands = server.getCommands();
        if (commands == checkedIn) {
            return;
        }

        checkedIn = commands;
        CommandNode<CommandSourceStack> tpa = commands.getDispatcher().getRoot().getChild("tpa");
        tpaFromMod = tpa != null;
        if (tpa == null) {
            McFriend.LOGGER.info("Боря: /tpa на сервере нет, перенос к Боре - только с модом из {}.mods", ID);
        } else if (!(tpa instanceof LiteralCommandNode) || tpa.getRedirect() != null || tpa.isFork()) {
            // A redirect or a fork would send our children elsewhere or run them per target: /borya tp only.
            McFriend.LOGGER.info("Боря: /tpa другого мода перенаправлен, borya к нему не добавляю - есть /borya tp");
        } else {
            for (String name : TPA_NAMES) {
                if (tpa.getChild(name) == null) {
                    tpa.addChild(
                        Commands.literal(name)
                            .requires(source -> player(source) && option("tpaAlias") && option("toBorya"))
                            .executes(c -> toBorya(c))
                            .build()
                    );
                }
            }

            McFriend.LOGGER.info("Боря: /tpa другого мода найден, добавил /tpa borya и /tpa боря");
        }

        // After /reload the players already got the tree without our children and with the old gate.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            commands.sendCommands(player);
        }
    }

    /** True when a player can use {@code /borya tp} or {@code /borya come}; then {@code /borya} needs no op. */
    public static boolean commands() {
        return option("toBorya") || option("call");
    }

    // TeleportCraft's "tpa" root has no requirement and no redirect, so these literals merge into it whatever the
    // order (Brigadier keeps the first root's requirement). A literal always wins over its player argument. Another
    // mod's "tpa" gets them later (checkTpa): registering the root first would drop that mod's requirement.
    private static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
            Commands.literal("borya")
                .requires(BoryaCommand::rootAllowed)
                .then(Commands.literal("tp").requires(source -> player(source) && option("toBorya")).executes(c -> toBorya(c)))
                .then(Commands.literal("come").requires(source -> player(source) && option("call")).executes(c -> call(c)))
        );
        if (!teleportCraft()) {
            return;
        }

        LiteralArgumentBuilder<CommandSourceStack> tpa = Commands.literal("tpa");
        for (String name : TPA_NAMES) {
            tpa.then(Commands.literal(name).requires(source -> player(source) && option("tpaAlias") && option("toBorya")).executes(c -> toBorya(c)));
        }
        dispatcher.register(tpa);
    }

    private static boolean player(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer;
    }

    private static int toBorya(CommandContext<CommandSourceStack> c) {
        return reply(c.getSource(), toBorya((ServerPlayer)c.getSource().getEntity()));
    }

    private static int call(CommandContext<CommandSourceStack> c) {
        return reply(c.getSource(), call((ServerPlayer)c.getSource().getEntity()));
    }

    private static int reply(CommandSourceStack source, Outcome outcome) {
        if (!outcome.done()) {
            source.sendFailure(Component.literal(outcome.message()));
            return 0;
        }

        if (!outcome.message().isEmpty()) {
            source.sendSuccess(() -> Component.literal(outcome.message()), false);
        }

        return 1;
    }

    /** Far-wheel items: shown only while no Borya is near enough for the usual wheel. */
    public static void wheel(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer) {
        if (!option("wheel")) {
            return;
        }

        if (option("toBorya")) {
            String whyNot = toBoryaRefusal(player, borya);
            answer.add(new WheelShow.Answer(TO_BORYA, PlayerLanguage.tr(player, "Перенестись к Боре"), whyNot.isEmpty(), whyNot));
        }

        if (option("call")) {
            String whyNot = callRefusal(player, borya);
            answer.add(new WheelShow.Answer(CALL, PlayerLanguage.tr(player, "Позови Борю"), whyNot.isEmpty(), whyNot));
        }
    }

    /** A far-wheel item was picked; false when it is not one of ours. */
    public static boolean wheelChoice(ServerPlayer player, String id) {
        Outcome outcome;
        if (TO_BORYA.equals(id) && option("wheel") && option("toBorya")) {
            outcome = toBorya(player);
        } else if (CALL.equals(id) && option("wheel") && option("call")) {
            outcome = call(player);
        } else {
            return false;
        }

        if (!outcome.message().isEmpty()) {
            player.displayClientMessage(Component.literal(outcome.message()), true);
        }

        return true;
    }

    // ---------------------------------------------------------------- player -> Borya

    public static Outcome toBorya(ServerPlayer player) {
        BoryaEntity borya = BoryaWindowServer.whose(player);
        String whyNot = toBoryaRefusal(player, borya);
        if (!whyNot.isEmpty()) {
            McFriend.LOGGER.info("Боря: {} просится ко мне — нет: {}", player.getGameProfile().getName(), whyNot);
            return new Outcome(false, whyNot);
        }

        ServerLevel world3 = (ServerLevel)borya.level();
        BlockPos spot = landing(world3, borya, Math.max(STANDING, player.getDimensions(Pose.STANDING).height));
        if (spot == null) {
            McFriend.LOGGER.info("Боря: {} просится ко мне — рядом со мной встать негде", player.getGameProfile().getName());
            return new Outcome(false, tr(player, "Рядом с Борей негде встать"));
        }

        double x = spot.getX() + 0.5;
        double y = Terrain.footHeight(world3, spot);
        double z = spot.getZ() + 0.5;
        // Before the teleport: TeleportCraft's /back stores the spot the player leaves.
        if (!teleportCommand.allowed(player, x, y, z)) {
            McFriend.LOGGER.info("Боря: {} просится ко мне — перенос отменил другой мод", player.getGameProfile().getName());
            return new Outcome(false, tr(player, "Перенос не вышел"));
        }

        String from = player.serverLevel().dimension().location() + " " + player.blockPosition().toShortString();
        float yaw = (float)(Mth.atan2(borya.getZ() - z, borya.getX() - x) * (180.0 / Math.PI)) - 90.0F;
        // As vanilla /tp does it: hold the chunk, get off a vehicle, out of bed.
        world3.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, new ChunkPos(spot), 1, player.getId());
        player.stopRiding();
        if (player.isSleeping()) {
            player.stopSleepInBed(true, true);
        }

        player.teleportTo(world3, x, y, z, yaw, 0.0F);
        player.setYHeadRot(yaw);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        TO_BORYA_IN.put(player.getUUID(), now(player));
        McFriend.LOGGER.info("Боря: {} перенёсся ко мне из {} на {}", player.getGameProfile().getName(), from, spot.toShortString());
        arrivedLine(borya, player);
        return new Outcome(true, "");
    }

    static String toBoryaRefusal(ServerPlayer player, BoryaEntity borya) {
        if (borya == null) {
            return tr(player, "Бори в этом мире нет");
        } else if (borya.perished() || borya.inFaint()) {
            return tr(player, "Боря в обмороке");
        } else if (borya.isSleeping()) {
            return tr(player, "Боря спит");
        } else if (borya.walled() != null) {
            return tr(player, "Боря замурован");
        } else if (player.level() == borya.level() && player.distanceTo(borya) <= ALREADY_NEAR) {
            return tr(player, "Боря и так рядом");
        }

        ServerPlayer with = companion(borya, player);
        if (with != null) {
            String name = with.getGameProfile().getName();
            return String.format(Locale.ROOT, tr(player, "Боря сейчас с %s. Попроси у него: /tpa %s"), name, name);
        }

        return cooldown(player, TO_BORYA_IN, "toBoryaCooldown");
    }

    // Free cells connected to his feet on foot: never behind his mine wall, inside a wall or across a walled box.
    static BlockPos landing(ServerLevel world3, BoryaEntity borya, double growth) {
        BlockPos offFrom = Terrain.footing(world3, borya.blockPosition(), growth);
        if (!Terrain.standable(world3, offFrom, growth)) {
            return null;
        }

        Heat heat = Heat.of(world3);
        List<BlockPos> place2 = new ArrayList<>();
        Road.goAround(
            world3,
            offFrom,
            growth,
            ONE_STEP,
            LANDING_CELLS,
            false,
            cell -> Math.hypot(cell.getX() + 0.5 - borya.getX(), cell.getZ() + 0.5 - borya.getZ()) <= LANDING_AROUND,
            thereTo -> {
                if (Math.hypot(thereTo.getX() + 0.5 - borya.getX(), thereTo.getZ() + 0.5 - borya.getZ()) >= LANDING_NOT_CLOSER
                    && Terrain.standable(world3, thereTo, growth)
                    && !Terrain.climbable(world3, thereTo)
                    && !Terrain.door(world3, thereTo)
                    && world3.getFluidState(thereTo).isEmpty()
                    && world3.getFluidState(thereTo.below()).isEmpty()
                    && Teleport.withoutDangerous(world3, thereTo, heat)) {
                    place2.add(thereTo);
                }

                return false;
            }
        );
        BlockPos nearest = null;
        for (BlockPos place3 : place2) {
            if (nearest == null || far(borya, place3) < far(borya, nearest)) {
                nearest = place3;
            }
        }

        return nearest;
    }

    private static double far(BoryaEntity borya, BlockPos where) {
        return borya.position().distanceToSqr(where.getX() + 0.5, where.getY(), where.getZ() + 0.5);
    }

    private static void arrivedLine(BoryaEntity borya, ServerPlayer player) {
        long now2 = borya.level().getGameTime();
        Long saidIn = SAID_IN.get(borya.getUUID());
        Task task2 = borya.tasks().current();
        if (option("remarks")
            && (saidIn == null || now2 - saidIn >= LINE_NOT_OFTEN || now2 < saidIn)
            && !borya.bubble().say()
            && !(task2 instanceof Fight)
            && !Foe.nearbyDangerous(borya)
            && borya.answer2(Lines.TPA_ARRIVED, player)) {
            SAID_IN.put(borya.getUUID(), now2);
        }
    }

    // ---------------------------------------------------------------- Borya -> player

    public static Outcome call(ServerPlayer player) {
        BoryaEntity borya = BoryaWindowServer.whose(player);
        String whyNot = callRefusal(player, borya);
        if (!whyNot.isEmpty()) {
            McFriend.LOGGER.info("Боря: {} зовёт меня — нет: {}", player.getGameProfile().getName(), whyNot);
            return new Outcome(false, whyNot);
        }

        if (ownJob(borya, player)) {
            borya.calledBy(player);
            markOwnJob(borya, player);
            CALLED_IN.put(player.getUUID(), now(player));
            borya.answer2(Lines.GO_BEHIND_BY_YOU, player);
            McFriend.LOGGER.info("Боря: {} зовёт меня посреди его же дела — доделаю, отдам и приду", player.getGameProfile().getName());
            return new Outcome(true, tr(player, "Боря доделает своё и придёт"));
        }

        // His own firewood is dropped, as on the wheel's "Иди за мной".
        if (ownFirewood(borya)) {
            Wood.oneselfThrow(borya);
        }

        ServerLevel world3 = (ServerLevel)borya.level();
        if (borya.distanceTo(player) <= Teleport.FAR) {
            follow(borya, player);
            CALLED_IN.put(player.getUUID(), now(player));
            borya.answer2(Lines.GO_BEHIND_BY_YOU, player);
            McFriend.LOGGER.info("Боря: {} зовёт меня — близко, иду сам", player.getGameProfile().getName());
            return new Outcome(true, tr(player, "Боря идёт к тебе"));
        }

        // Out of the player's sight, as his own teleports: he does not visibly pop up.
        BlockPos whereTo = Teleport.towardYouDat(world3, borya, player);
        if (whereTo == null) {
            whereTo = Teleport.whereTo(world3, borya, player);
        }

        if (whereTo == null) {
            McFriend.LOGGER.info("Боря: {} зовёт меня — рядом с ним, где он не видит, места нет", player.getGameProfile().getName());
            return new Outcome(false, tr(player, "Рядом с тобой Боре негде встать"));
        }

        double was = borya.distanceTo(player);
        borya.tasks().interrupted(borya, "позвали к себе");
        borya.stop();
        borya.teleportTo(whereTo.getX() + 0.5, Terrain.footHeight(world3, whereTo), whereTo.getZ() + 0.5);
        borya.setDeltaMovement(Vec3.ZERO);
        borya.resetFallDistance();
        follow(borya, player);
        CALLED_IN.put(player.getUUID(), now(player));
        McFriend.LOGGER.info(
            "Боря: {} позвал меня — был в {} бл, стал в {} бл, {}",
            new Object[]{player.getGameProfile().getName(), String.format("%.0f", was), String.format("%.1f", borya.distanceTo(player)), whereTo.toShortString()}
        );
        if (option("remarks")) {
            borya.answer2(Lines.CALLED_OVER, player);
        }

        return new Outcome(true, "");
    }

    // The same as the wheel's "Иди за мной": he follows the player who called him.
    private static void follow(BoryaEntity borya, ServerPlayer player) {
        borya.calledBy(player);
        borya.cancelGuideHome();
        borya.flip("ходить за мной", true);
        borya.mine().calledOver(borya);
    }

    // The order matters: he can't answer, then the other world, his mood, other players, his own business.
    static String callRefusal(ServerPlayer player, BoryaEntity borya) {
        if (borya == null) {
            return tr(player, "Бори в этом мире нет");
        } else if (borya.perished() || borya.inFaint()) {
            return tr(player, "Боря в обмороке");
        } else if (borya.isSleeping()) {
            return tr(player, "Боря спит");
        } else if (borya.walled() != null) {
            return tr(player, "Боря замурован");
        } else if (player.level() != borya.level() || !OtherWorld.top(player.level())) {
            // He never leaves his own world on a call.
            return tr(player, "Боря не может к тебе в другой мир");
        } else if (borya.angry() && borya.angryRefusal()) {
            return tr(player, "Боря злится");
        } else if (Tiredness.rested(borya) && Sleep.existsWhereLieDown(borya)) {
            return tr(player, "Боря без сил");
        }

        ServerPlayer with = companion(borya, player);
        if (with != null) {
            return String.format(Locale.ROOT, tr(player, "Боря сейчас с %s"), with.getGameProfile().getName());
        }

        UUID otherJob = otherJob(borya, player);
        if (otherJob != null) {
            ServerPlayer owner = player.server.getPlayerList().getPlayer(otherJob);
            return owner != null ? String.format(Locale.ROOT, tr(player, "Боря сейчас с %s"), owner.getGameProfile().getName()) : tr(player, "Боря сейчас занят");
        }

        if (ownJob(borya, player)) {
            // He does not move now: he finishes and comes on foot.
            return cooldown(player, CALLED_IN, "callCooldown");
        }

        Task task2 = borya.tasks().current();
        // A fight, danger, food, bed time: he stays where he is and does not vanish in the middle of it.
        if (task2 != null && !(task2 instanceof NothingToDo) && !(task2 instanceof Follow) && !ownFirewood(borya)
            || Foe.nearbyDangerous(borya)
            || Sleep.timeToSleep(borya)
            || borya.ordered()
            || borya.bed().carry2()
            || borya.isPassenger()
            || borya.conduct() != BoryaEntity.SeeOff.NO) {
            return tr(player, "Боря сейчас занят");
        }

        if (borya.onFootAfterDeaths()) {
            // His rule after your death: he comes on foot. A call must not get round it.
            return tr(player, "После твоей смерти Боря идёт пешком");
        } else if (borya.mine().cannotBehindByYou() || Cramped.underGround(player.serverLevel(), player.blockPosition()) && !OpenSkills.mine()) {
            return tr(player, "Ты в шахте, Боре туда нельзя");
        }

        return cooldown(player, CALLED_IN, "callCooldown");
    }

    private static boolean ownFirewood(BoryaEntity borya) {
        Request r2 = borya.firewood();
        return r2 != null && r2.oneself;
    }

    /**
     * His job for this very player (a mine trip, firewood, food): then he finishes it, hands it over and follows, as on
     * the wheel's "Иди за мной" (see {@link #markOwnJob}).
     */
    private static boolean ownJob(BoryaEntity borya, ServerPlayer player) {
        UUID you = player.getUUID();
        OwnMine.Expedition trip = borya.ownMine().inTrip() ? borya.ownMine().trip() : null;
        if (trip != null && you.equals(trip.whose)) {
            return true;
        }

        Request r2 = borya.firewood();
        if (r2 != null && !r2.oneself && you.equals(r2.whose) && (r2.go2() || r2.step2 == Request.Step.AT_MET)) {
            return true;
        }

        return you.equals(borya.foundFood());
    }

    static void markOwnJob(BoryaEntity borya, ServerPlayer player) {
        UUID you = player.getUUID();
        OwnMine.Expedition trip = borya.ownMine().inTrip() ? borya.ownMine().trip() : null;
        if (trip != null && you.equals(trip.whose)) {
            trip.behindMe = true;
            if (trip.throwName.isEmpty()) {
                trip.throwName = "за мной";
            }
            return;
        }

        Request r2 = borya.firewood();
        if (r2 != null && !r2.oneself && you.equals(r2.whose) && (r2.go2() || r2.step2 == Request.Step.AT_MET)) {
            r2.behindMe = true;
            r2.notEarly = -1L;
            if (r2.step2 == Request.Step.AT_MET) {
                r2.step2 = Request.Step.FROM_GIVE;
            }

            if (r2.throwName.isEmpty() || "топор".equals(r2.throwName)) {
                r2.throwName = "за мной";
            }

            borya.mine().calledOver(borya);
            return;
        }

        if (you.equals(borya.foundFood())) {
            borya.foundFoodCalledOver2();
            borya.mine().calledOver(borya);
        }
    }

    // Owner of his current job when that is another player.
    private static UUID otherJob(BoryaEntity borya, ServerPlayer player) {
        UUID you = player.getUUID();
        OwnMine.Expedition trip = borya.ownMine().inTrip() ? borya.ownMine().trip() : null;
        if (trip != null && trip.whose != null && !you.equals(trip.whose)) {
            return trip.whose;
        }

        Request r2 = borya.firewood();
        if (r2 != null && !r2.oneself && r2.whose != null && !you.equals(r2.whose) && (r2.go2() || r2.step2 == Request.Step.AT_MET)) {
            return r2.whose;
        }

        UUID food = borya.foundFood();
        if (food != null && !you.equals(food)) {
            return food;
        }

        UUID guided = borya.guidedHomePlayer();
        return guided != null && !you.equals(guided) ? guided : null;
    }

    // ---------------------------------------------------------------- shared

    /**
     * Another player who is with him now: riding with him, holding his window, or within the fair radius. He is
     * shared, so such a player has to agree first (TeleportCraft's /tpa to that player).
     */
    static ServerPlayer companion(BoryaEntity borya, ServerPlayer you) {
        Entity vehicle = borya.getVehicle();
        if (vehicle != null) {
            for (Entity passenger : vehicle.getPassengers()) {
                if (passenger instanceof ServerPlayer other && other != you) {
                    return other;
                }
            }
        }

        for (ServerPlayer other : you.server.getPlayerList().getPlayers()) {
            if (other != you && other.containerMenu instanceof BoryaWindow window && window.whose() == borya) {
                return other;
            }
        }

        double radius = FriendModules.integer(ID + ".fairRadius", 0, 256);
        ServerPlayer nearest = null;
        for (ServerPlayer other : ((ServerLevel)borya.level()).players()) {
            if (other != you
                && EntitySelector.NO_SPECTATORS.test(other)
                && other.isAlive()
                && other.distanceTo(borya) <= radius
                && (nearest == null || other.distanceTo(borya) < nearest.distanceTo(borya))) {
                nearest = other;
            }
        }

        return nearest;
    }

    private static String cooldown(ServerPlayer player, Map<UUID, Long> lastIn, String key) {
        Long wasIn = lastIn.get(player.getUUID());
        long wait = FriendModules.integer(ID + "." + key, 0, 3600) * 20L;
        long now2 = now(player);
        if (wasIn != null && now2 >= wasIn && now2 - wasIn < wait) {
            long seconds = (wait - (now2 - wasIn) + 19L) / 20L;
            return String.format(Locale.ROOT, tr(player, "Подожди %d с"), seconds);
        }

        return "";
    }

    private static long now(ServerPlayer player) {
        return player.server.getTickCount();
    }

    private static String tr(ServerPlayer player, String russian) {
        return PlayerLanguage.tr(player, russian);
    }

    /** Result of a request: done or refused, and the message for the player (already in the player's language). */
    public record Outcome(boolean done, String message) {
    }
}
