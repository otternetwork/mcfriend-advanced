package net.donila.friend.module.recovery;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.diary.Diary;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.BoryaProgress;
import net.donila.friend.skills.BoryaSkills;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.task.Enemies;
import net.donila.friend.task.Rescue;
import net.donila.friend.wheel.WheelShow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RecoveryModule {
    public static final String GRAVESTONE = "gravestone";
    public static final String CORPSE = "corpse";
    public static final String TOMBSTONE = "tombstone";
    private static final String RECOVERY = "recovery";
    private static final String LEAD = "recovery_lead/";
    private static final String YES = "recovery_yes/";
    private static final String NO = "recovery_no/";
    private static boolean supported;
    private static boolean hardcoreRevivalOnly;
    private static Provider selected;
    private static final Map<String, Provider> providers = new HashMap<>();
    private static final Map<UUID, Route> routes = new HashMap<>();
    private static final Map<UUID, UUID> announced = new HashMap<>();
    private static final Map<UUID, Integer> missingCorpse = new HashMap<>();
    private static final List<Entity> spawned = new ArrayList<>();
    private static final Map<String, DiaryWords> diary = Map.of(
        "revive_done", new DiaryWords("Поднял игрока", "Revived a player"),
        "revive_failed", new DiaryWords("Не успел поднять игрока", "Could not revive a player in time"),
        "grave_arrived", new DiaryWords("Проводил игрока к могиле", "Led a player to their grave"),
        "corpse_arrived", new DiaryWords("Нашёл тело игрока", "Found a player's body"),
        "corpse_carried", new DiaryWords("Забрал вещи по просьбе игрока", "Carried items at a player's request")
    );

    private RecoveryModule() {}

    public static void enablePlatform() {
        supported = true;
    }

    /**
     * Fabric and Forge 1.21.1: only first aid with Hardcore Revival. That mod (Balm) has the same public API on every
     * 1.21.1 loader and is read only through it; PlayerRevive and the grave mods are wired only on the platforms that
     * call {@link #enablePlatform} (NeoForge 1.21.1, Forge 1.20.1).
     */
    public static void enableHardcoreRevival() {
        hardcoreRevivalOnly = true;
    }

    public static void register() {
        RecoveryNetwork.register();
        if (!supported && !hardcoreRevivalOnly) return;
        List<String> integrations = supported
            ? List.of(PlayerReviveModule.ID, HardcoreRevivalModule.ID, GRAVESTONE, TOMBSTONE, CORPSE)
            : List.of(HardcoreRevivalModule.ID);
        if (supported) {
            FriendModules.define("recovery.provider", "auto");
            FriendModules.define(PlayerReviveModule.ID + ".assist", "true");
            FriendModules.define(PlayerReviveModule.ID + ".durationTicks", "100");
            FriendModules.define(PlayerReviveModule.ID + ".successChance", "100");
        }
        FriendModules.define(HardcoreRevivalModule.ID + ".assist", "true");
        FriendModules.define(HardcoreRevivalModule.ID + ".revive", "true");
        FriendModules.define(HardcoreRevivalModule.ID + ".successChance", "100");
        if (supported) {
            FriendModules.define(GRAVESTONE + ".guide", "true");
            FriendModules.define(GRAVESTONE + ".guard", "true");
            FriendModules.define(GRAVESTONE + ".marker", "true");
            FriendModules.define(TOMBSTONE + ".guide", "true");
            FriendModules.define(TOMBSTONE + ".guard", "true");
            FriendModules.define(TOMBSTONE + ".marker", "true");
            FriendModules.define(CORPSE + ".guard", "true");
            FriendModules.define(CORPSE + ".transfer", "true");
        }
        for (String id : integrations) {
            FriendModules.define(id + ".remarks", "true");
            FriendModules.define(id + ".diary", "true");
        }
        if (supported) FriendModules.register(PlayerReviveModule.ID, PlayerReviveModule.ID, PlayerReviveModule::new);
        FriendModules.register(HardcoreRevivalModule.ID, HardcoreRevivalModule.ID, HardcoreRevivalModule::new);
        if (supported) {
            FriendModules.register(GRAVESTONE, GRAVESTONE, () -> new Provider(GRAVESTONE));
            FriendModules.register(CORPSE, CORPSE, () -> new Provider(CORPSE));
            FriendModules.register(TOMBSTONE, TOMBSTONE, () -> new Provider(TOMBSTONE));
            String preference = FriendModules.text("recovery.provider", "auto").trim().toLowerCase(java.util.Locale.ROOT);
            selected = switch (preference) {
                case "auto" -> {
                    Provider grave = enabledProvider(GRAVESTONE);
                    if (grave == null) grave = enabledProvider(TOMBSTONE);
                    yield grave != null ? grave : enabledProvider(CORPSE);
                }
                case GRAVESTONE, TOMBSTONE, CORPSE -> enabledProvider(preference);
                default -> null;
            };
            if (selected == null && !preference.equals("auto")) {
                McFriend.LOGGER.warn("Recovery provider '{}' is unavailable. Item recovery is disabled.", preference);
            }
        }
        Platform.get().events().serverStarted(server -> McFriend.LOGGER.info(
            "Borya recovery: playerrevive={}, gravestone={}, corpse={}, tombstone={}, provider={}, hardcorerevival={}",
            DownedPlayerModule.available(PlayerReviveModule.ID), providers.containsKey(GRAVESTONE), providers.containsKey(CORPSE),
            providers.containsKey(TOMBSTONE),
            selected != null && selected.enabled() ? selected.id : "none",
            DownedPlayerModule.available(HardcoreRevivalModule.ID)));
        for (DiaryWords event : diary.values()) {
            Diary.category2(event.russian(), Diary.Category.YOU_AND_HE);
            Diary.category2(event.english(), Diary.Category.YOU_AND_HE);
        }
        Platform.get().events().serverTickEnd(RecoveryModule::tick);
        Platform.get().events().serverStopped(server -> {
            routes.clear();
            spawned.clear();
            announced.clear();
            missingCorpse.clear();
        });
        Platform.get().events().playerDisconnect((player, server) -> {
            UUID owner = player.getUUID();
            announced.remove(owner);
            routes.values().removeIf(route -> route.owner.equals(owner));
            missingCorpse.remove(owner);
        });
    }

    private static Provider enabledProvider(String id) {
        Provider provider = providers.get(id);
        return provider != null && provider.enabled() ? provider : null;
    }

    /** False: no mod for this skill is wired on this loader, so installing one would not help. */
    public static boolean supports(String skill) {
        return switch (skill) {
            case BoryaSkills.FIRST_AID -> supported || hardcoreRevivalOnly;
            case BoryaSkills.RETURN_ITEMS -> supported;
            default -> false;
        };
    }

    /** Names of the revive mods wired on this loader, for the texts of the first aid skill. */
    public static Component firstAidMods() {
        return supported
            ? Component.translatable("mcfriend.recovery.first_aid_mods", PlayerReviveModule.TITLE, HardcoreRevivalModule.TITLE)
            : Component.literal(HardcoreRevivalModule.TITLE);
    }

    public static boolean available(String skill) {
        return switch (skill) {
            case BoryaSkills.FIRST_AID -> DownedPlayerModule.available();
            case BoryaSkills.RETURN_ITEMS -> selected != null && selected.enabled();
            default -> false;
        };
    }

    public static int availability() {
        return (available(BoryaSkills.FIRST_AID) ? 1 : 0) | (available(BoryaSkills.RETURN_ITEMS) ? 2 : 0);
    }

    public static String revivalBlock(Player player) {
        if (!DownedPlayerModule.downed(player)) return "";
        return PlayerLanguage.code(player).equals("ru_ru")
            ? "Сначала тебя должны поднять" : "You need to be revived first";
    }

    public static void gravePlaced(BlockEntity grave) {
        placed(grave, GRAVESTONE);
    }

    public static void tombstonePlaced(BlockEntity grave) {
        placed(grave, TOMBSTONE);
    }

    private static void placed(BlockEntity grave, String provider) {
        if (selected == null || !selected.id.equals(provider) || !selected.enabled()
                || !(grave.getLevel() instanceof ServerLevel level) || level.getBlockEntity(grave.getBlockPos()) != grave) return;
        remember(level, grave.getBlockPos(), grave, null);
    }

    public static void corpseCreated(Entity corpse) {
        if (selected != null && selected.id.equals(CORPSE) && selected.enabled()
                && corpse.level() instanceof ServerLevel) spawned.add(corpse);
    }

    private static void remember(ServerLevel level, BlockPos pos, Object target, UUID entity) {
        RecoveryAdapter.Identity identity = selected.adapter.identify(target);
        if (identity == null) return;
        RecoveryVersion data = RecoveryVersion.get(level.getServer());
        RecoveryTarget former = data.targets.get(identity.owner());
        if (former != null && former.death().equals(identity.death())) return;
        data.targets.put(identity.owner(), new RecoveryTarget(selected.id, identity.owner(), identity.death(),
            level.dimension().location(), pos.immutable(), entity));
        data.setDirty();
        missingCorpse.remove(identity.owner());
        // A new death ends the help with the former one: otherwise he would count as busy with a body nobody asks about.
        routes.values().removeIf(route -> route.owner.equals(identity.owner()));
        if (entity == null || !option(CORPSE, "guard") || !BoryaSkills.learned(BoryaSkills.RETURN_ITEMS)
                || !(level.getPlayerByUUID(identity.owner()) instanceof ServerPlayer)) return;
        BoryaEntity guard = level.getEntitiesOfClass(BoryaEntity.class, new AABB(pos).inflate(24),
                borya -> able(borya) && !routes.containsKey(borya.getUUID()))
            .stream().min(Comparator.comparingDouble(borya -> borya.distanceToSqr(Vec3.atCenterOf(pos)))).orElse(null);
        if (guard != null) {
            routes.put(guard.getUUID(), new Route(identity.owner(), identity.death(), level.getServer().getTickCount() + 6000));
        }
    }

    private static void tick(MinecraftServer server) {
        for (Entity corpse : spawned) {
            if (corpse.level() instanceof ServerLevel level && level.getEntity(corpse.getUUID()) == corpse) {
                remember(level, corpse.blockPosition(), corpse, corpse.getUUID());
            }
        }
        spawned.clear();
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            RecoveryTarget target = current(player);
            BlockPos marker = null;
            if (target != null && player.isAlive() && !player.isSpectator()) {
                boolean sameWorld = target.dimension().equals(player.level().dimension().location());
                if (sameWorld && grave(target.provider()) && option(target.provider(), "marker")) marker = target.pos();
                // While he helps somebody else the wheel offers nothing: he says it when he is free.
                boolean helpsAnother = routes.values().stream().anyMatch(route -> !route.owner.equals(player.getUUID()));
                if (!helpsAnother && !target.death().equals(announced.put(player.getUUID(), target.death()))) {
                    if (sameWorld) say(player, target.provider(), grave(target.provider()) ? "grave_offer" : "corpse_offer");
                    else say(player, target.provider(), "other_dimension", target.dimension().toString());
                }
            }
            RecoveryNetwork.sendState(player, marker);
        }
        routes.entrySet().removeIf(entry -> {
            Route route = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(route.owner);
            RecoveryTarget target = player == null ? null : current(player);
            return target == null || !route.death.equals(target.death()) || server.getTickCount() > route.expires;
        });
    }

    private static RecoveryTarget current(ServerPlayer player) {
        if (!available(BoryaSkills.RETURN_ITEMS) || !BoryaSkills.learned(BoryaSkills.RETURN_ITEMS)) return null;
        RecoveryVersion data = RecoveryVersion.get(player.serverLevel().getServer());
        RecoveryTarget target = data.targets.get(player.getUUID());
        if (target == null || !target.provider().equals(selected.id)) return null;
        ServerLevel level = player.serverLevel().getServer().getLevel(ResourceKey.create(Registries.DIMENSION, target.dimension()));
        if (level == null || target.entity() == null && !level.hasChunkAt(target.pos())) return target;
        Object object = find(level, target);
        if (valid(target, object)) {
            missingCorpse.remove(target.owner());
            if (object instanceof Entity corpse && !target.pos().equals(corpse.blockPosition())) {
                target = new RecoveryTarget(target.provider(), target.owner(), target.death(), target.dimension(),
                    corpse.blockPosition(), target.entity());
                data.targets.put(target.owner(), target);
                data.setDirty();
            }
            return target;
        }
        if (target.entity() != null && object == null) {
            if (!level.hasChunkAt(target.pos()) || player.level() != level
                    || player.distanceToSqr(Vec3.atCenterOf(target.pos())) > 32 * 32) return target;
            int now = level.getServer().getTickCount();
            if (now - missingCorpse.computeIfAbsent(target.owner(), owner -> now) < 100) return target;
        }
        data.targets.remove(target.owner());
        missingCorpse.remove(target.owner());
        data.setDirty();
        return null;
    }

    private static Object find(ServerLevel level, RecoveryTarget target) {
        if (target.entity() == null) return level.getBlockEntity(target.pos());
        Entity entity = level.getEntity(target.entity());
        return entity == null || entity.isRemoved() ? null : entity;
    }

    private static boolean valid(RecoveryTarget target, Object object) {
        RecoveryAdapter.Identity identity = selected.adapter.identify(object);
        return identity != null && target.owner().equals(identity.owner()) && target.death().equals(identity.death());
    }

    public static void answers(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answers) {
        RecoveryTarget target = current(player);
        if (target == null || !player.isAlive() || player.isSpectator()
                || !able(borya) || player.distanceToSqr(borya) > 36
                || !target.dimension().equals(player.level().dimension().location())) return;
        Route route = routes.get(borya.getUUID());
        if (route != null && route.owner.equals(player.getUUID()) && route.death.equals(target.death())) {
            if (canOffer(player, borya, target, route)) {
                if (route.offer == null) route.offer = UUID.randomUUID();
                String folder = text(player, "Достать твои вещи из тела?", "Take your items out of the body?");
                answers.add(new WheelShow.Answer(YES + route.offer, text(player, "Да", "Yes"), true, "", folder));
                answers.add(new WheelShow.Answer(NO + route.offer, text(player, "Нет", "No"), true, "", folder));
            }
            return;
        }
        if (route != null || routes.values().stream().anyMatch(other -> other.owner.equals(player.getUUID()))) return;
        boolean grave = grave(target.provider());
        if (grave && !option(target.provider(), "guide") || !grave && !option(CORPSE, "guard") && !option(CORPSE, "transfer")) return;
        String label = grave ? text(player, "Проводи меня к могиле", "Lead me to my grave")
            : text(player, "Помоги вернуться к телу", "Help me return to my body");
        answers.add(new WheelShow.Answer(LEAD + target.death(), label, true, ""));
    }

    public static boolean isChoice(String id) {
        return id.startsWith(LEAD) || id.startsWith(YES) || id.startsWith(NO);
    }

    public static boolean choice(ServerPlayer player, BoryaEntity borya, String id) {
        RecoveryTarget target = current(player);
        if (target == null || !able(borya) || !player.isAlive() || player.isSpectator()
                || player.distanceToSqr(borya) > 36 || !target.dimension().equals(player.level().dimension().location())) return false;
        int now = player.serverLevel().getServer().getTickCount();
        if (id.equals(LEAD + target.death())) {
            boolean busy = routes.containsKey(borya.getUUID()) || routes.values().stream().anyMatch(route -> route.owner.equals(player.getUUID()));
            if (busy) return false;
            routes.put(borya.getUUID(), new Route(player.getUUID(), target.death(), now + 6000));
            return true;
        }
        Route route = routes.get(borya.getUUID());
        if (route == null || route.offer == null || !canOffer(player, borya, target, route)) return false;
        if (id.equals(NO + route.offer)) {
            // He is free again, and the player can still ask for help with this body.
            routes.remove(borya.getUUID());
            return true;
        }
        if (!id.equals(YES + route.offer)) return false;
        route.offer = null;
        Object corpse = find(player.serverLevel(), target);
        if (!valid(target, corpse)) return false;
        List<ItemStack> items;
        try {
            items = CorpseTransfer.take(selected.adapter, corpse);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            route.declined = true;
            McFriend.LOGGER.error("Corpse recovery failed for player {} and death {}", player.getUUID(), target.death(), failure);
            say(player, CORPSE, "corpse_transfer_failed");
            return false;
        }
        Rescue rescue = borya.life().rescue();
        rescue.keep(player.getUUID(), player.getGameProfile().getName(), items);
        // The body is empty now: nothing to guard or to come back for, and he is free for another player.
        routes.remove(borya.getUUID());
        RecoveryVersion data = RecoveryVersion.get(player.serverLevel().getServer());
        data.targets.remove(target.owner());
        data.setDirty();
        McFriend.LOGGER.info("Corpse recovery for player {} and death {} moved {} stacks to Borya {}",
            player.getUUID(), target.death(), items.size(), borya.getUUID());
        note(borya, player, CORPSE, "corpse_carried");
        say(player, CORPSE, "corpse_carried");
        rescue.give(borya, player);
        return true;
    }

    private static boolean canOffer(ServerPlayer player, BoryaEntity borya, RecoveryTarget target, Route route) {
        if (!route.owner.equals(player.getUUID()) || !route.death.equals(target.death())
            || !target.provider().equals(CORPSE) || !option(CORPSE, "transfer")
            || route.declined || !route.arrived || player.distanceToSqr(Vec3.atCenterOf(target.pos())) > 36
            || borya.distanceToSqr(Vec3.atCenterOf(target.pos())) > 16
            || danger(borya, target.pos()) || !player.serverLevel().hasChunkAt(target.pos())) return false;
        Object corpse = find(player.serverLevel(), target);
        return valid(target, corpse) && !selected.adapter.empty(corpse);
    }

    /** Кому он идёт помочь или чьи вещи ищет. */
    static UUID helped(BoryaEntity borya) {
        UUID downed = DownedPlayerModule.helped(borya);
        Route route = routes.get(borya.getUUID());
        return downed != null ? downed : route == null ? null : route.owner;
    }

    static BlockPos destination(BoryaEntity borya) {
        if (!(borya.level() instanceof ServerLevel level) || !able(borya)) return null;
        BlockPos firstAid = DownedPlayerModule.destination(borya);
        if (firstAid != null) return firstAid;
        Route route = routes.get(borya.getUUID());
        if (route == null) return null;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(route.owner);
        if (player == null) return null;
        RecoveryTarget target = current(player);
        if (target == null || !route.death.equals(target.death()) || !target.dimension().equals(level.dimension().location())
                || danger(borya, borya.blockPosition())) return null;
        boolean grave = grave(target.provider());
        if (grave && (!player.isAlive() || player.level() != level)) return null;
        if (!level.hasChunkAt(target.pos())) {
            route.arrived = false;
            return grave && player.distanceToSqr(borya) > 144 ? borya.blockPosition() : target.pos();
        }
        if (!valid(target, find(level, target)) || danger(borya, target.pos())) return null;
        if (borya.distanceToSqr(Vec3.atCenterOf(target.pos())) <= 16) {
            if (!route.arrived) {
                route.arrived = true;
                say(player, target.provider(), grave ? "grave_arrived" : "corpse_arrived");
                note(borya, player, target.provider(), grave ? "grave_arrived" : "corpse_arrived");
            }
            if (grave && !option(target.provider(), "guard")) {
                routes.remove(borya.getUUID());
                return null;
            }
            return grave || option(CORPSE, "guard") ? borya.blockPosition() : null;
        }
        route.arrived = false;
        if (grave && player.distanceToSqr(borya) > 144) return borya.blockPosition();
        return target.pos();
    }

    /** GraveStone and Tombstone graves: Borya guides and guards, the items stay for the owner to take. */
    private static boolean grave(String provider) {
        return provider.equals(GRAVESTONE) || provider.equals(TOMBSTONE);
    }

    static boolean able(BoryaEntity borya) {
        return borya.isAlive() && !borya.perished() && !borya.inFaint() && !borya.isSleeping()
            && !borya.isPassenger() && borya.walled() == null && !borya.ordered();
    }

    static boolean danger(BoryaEntity borya, BlockPos point) {
        return borya.getTarget() != null || borya.fightHimNow() || borya.runsAwayNow()
            || !borya.level().getEntitiesOfClass(Mob.class, new AABB(point).inflate(8), Enemies::angry).isEmpty();
    }

    private static String text(ServerPlayer player, String russian, String english) {
        return PlayerLanguage.code(player).equals("ru_ru") ? russian : english;
    }

    private static boolean option(String id, String option) {
        return FriendModules.option(id + "." + option, true);
    }

    static void say(ServerPlayer player, String id, String key, Object... arguments) {
        if (option(id, "remarks")) player.sendSystemMessage(Component.translatable("mcfriend.recovery." + key, arguments));
    }

    static void note(BoryaEntity borya, ServerPlayer player, String id, String key) {
        if (option(id, "diary")) {
            DiaryWords words = diary.get(key);
            String event = text(player, words.russian(), words.english());
            borya.diary().write(borya.level().getGameTime(), event, "", "", 1,
                "ты и он", "", player.getGameProfile().getName());
        }
    }

    private record DiaryWords(String russian, String english) {}

    private static final class Route {
        final UUID owner;
        final UUID death;
        final int expires;
        UUID offer;
        boolean arrived;
        boolean declined;

        Route(UUID owner, UUID death, int expires) {
            this.owner = owner;
            this.death = death;
            this.expires = expires;
        }
    }

    private static final class Provider implements FriendModule {
        final String id;
        RecoveryAdapter adapter;

        Provider(String id) { this.id = id; }

        @Override public String id() { return id; }

        @Override
        public void init() {
            try {
                adapter = new RecoveryAdapter(id);
                providers.put(id, this);
            } catch (ReflectiveOperationException | LinkageError failure) {
                McFriend.LOGGER.warn("Recovery provider '{}' has an incompatible backend", id, failure);
            }
        }

        boolean enabled() {
            return adapter.available() && (grave(id) ? option(id, "guide") || option(id, "marker")
                : option(id, "guard") || option(id, "transfer"));
        }
    }

    static void buy(ServerPlayer player, String id) {
        if (player.isAlive() && !player.isSpectator() && available(id)) BoryaProgress.take2(id);
        RecoveryNetwork.sendState(player, null);
    }
}
