package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.drop.ItemsInside;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.item.StoredItems;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.PlayerLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Вещи погибшего игрока: игрок погиб недалеко от Бори, его вещи высыпались на землю (обычная смерть без
 * keepInventory, без могилы GraveStone и без тела Corpse - те забирают вещи сами, их ведёт {@code modules/recovery};
 * вещи, которые Боря по просьбе хозяина достал из тела Corpse, тоже лежат здесь: {@link #keep}),
 * и Боря бежит их собирать ({@link SavesThings}), пока они не пропали. Собранное лежит отдельно от его мешка: не
 * тратится, не уходит в сундук, не дарится. Отдаёт он всё тому игроку, чьи это вещи, когда тот подходит к нему
 * ({@link #GIVES} блока) или когда игрок недалеко и Боря свободен - сам идёт к нему. Игрок не в сети или далеко -
 * Боря хранит вещи (в своём NBT, переживают перезапуск) и отдаёт при встрече. В инвентаре нет места - отдаёт, сколько
 * влезло, остальное позже; на землю у игрока ничего не роняет. Боря погиб по-настоящему или ушёл навсегда -
 * сбереженное ложится на землю там, где он был.
 *
 * <p>Какие вещи - сам мир говорит событием выпадения вещей при смерти игрока ({@code Events.playerDeathDrops}:
 * Forge и NeoForge - {@code LivingDropsEvent}, Fabric - новые сущности вещей у тела после смерти): Боря запоминает
 * ровно те сущности вещей, что из него вышли и на следующем тике действительно лежат в мире. Отменила событие
 * могила или тело - вещей на земле нет, и Боря ничего не ждёт.
 *
 * <p>По мотивам Velcheor137/borya_ai 7de6292 {@code life/Rescue}, {@code task/SavesThings}.
 */
public final class Rescue {
    /** Дальше от места гибели Боря о ней не узнаёт. */
    static final double HEARS = 100.0;
    /** Вещь на земле живёт 6000 тиков: позже её уже нет, не бежим. */
    static final long LIES = 5900L;
    /** Возраст вещи, которая не пропадает никогда (ItemEntity.setUnlimitedLifetime). */
    static final int UNLIMITED_AGE = -32768;
    /** Хозяин вещей так близко - Боря отдаёт их сам, чем бы ни был занят. */
    static final double GIVES = 4.0;
    /** Хозяин в этом мире и не дальше - Боря, если свободен, идёт к нему отдать. */
    static final double VISITS = 48.0;
    static final int OFTEN = 20;
    /** Не повторять «места нет» чаще, чем раз в полминуты. */
    static final long FULL_AGAIN = 600L;
    static final String SAVED = "Rescue";
    private static final String[] GIVE = new String[]{
        "Держи, всё собрал. Больше так не пугай.",
        "Вот твои вещи. Я всё сберёг.",
        "Твоё. Ничего не потерял."
    };
    /** Отдаёт, а часть вещей пропала (сгорела, исчезла) или осталась на земле: «всё собрал» было бы неправдой. */
    private static final String[] GIVE_SOME = new String[]{
        "Держи, это всё, что я успел собрать.",
        "Вот что я подобрал. Не всё, прости.",
        "Собрал, сколько смог. Держи."
    };
    /** Смерти этого тика: какие вещи вышли из игрока. Разбираются в конце тика сервера. */
    private static final List<Death> DEATHS = new ArrayList<>();
    /** Вещи на земле, которые он ждёт: сущность вещи - чья и до какого тика лежит. */
    private final Map<UUID, Lying> lying = new LinkedHashMap<>();
    /** Собранное, по хозяину. */
    private final Map<UUID, Kept> kept = new LinkedHashMap<>();

    /** count - сколько штук всего выпало (до лавы и огня). */
    record Death(ResourceKey<Level> world, UUID whose, String name, BlockPos where, List<UUID> items, int count) {
    }

    record Lying(UUID whose, long until) {
    }

    static final class Kept {
        String name = "";
        final List<ItemStack> things = new ArrayList<>();
        /**
         * Saved entries that cannot be read (their mod was removed): written back as they were. Not counted among the
         * things to give, so Borya neither walks to the owner nor speaks because of them.
         */
        final List<CompoundTag> unread = new ArrayList<>();
        /** Хозяину уже сказали, что вещи у Бори (до перезапуска). */
        boolean told;
        /** Сказал, что сейчас соберёт (до перезапуска). */
        boolean going;
        long fullSaid = Long.MIN_VALUE / 2;
        /**
         * Сколько штук выпало и сколько он поднял (за все смерти, пока сбережённое не отдано). Поднял меньше - часть
         * сгорела, пропала или осталась на земле, и «всё собрал» было бы неправдой.
         */
        int dropped;
        int gathered;
    }

    public static void register() {
        Platform.get().events().playerDeathDrops(Rescue::dropped);
        Platform.get().events().serverTickEnd(Rescue::deaths);
        Platform.get().events().serverStopped(server -> DEATHS.clear());
    }

    /** Загрузчик: игрок погиб, и эти вещи сейчас лягут на землю (событие не отменено). */
    private static void dropped(ServerPlayer player, List<ItemEntity> drops) {
        List<UUID> items = new ArrayList<>();
        int count = 0;
        for (ItemEntity drop : drops) {
            if (!keptByTravelersBackpack(drop)) {
                items.add(drop.getUUID());
                count += drop.getItem().getCount();
            }
        }

        if (items.isEmpty()) {
            return;
        }

        DEATHS.add(new Death(player.serverLevel().dimension(), player.getUUID(), player.getGameProfile().getName(), player.blockPosition(), items, count));
    }

    /**
     * Рюкзак Traveler's Backpack, который мод сам бережёт: он не пропадает (neverDespawn - вечная жизнь предмета,
     * setUnlimitedLifetime), не горит и не взрывается, а мод пишет игроку, где он лежит. Его Боря не поднимает -
     * игрок придёт за ним сам и найдёт там, где сказал мод. Рюкзак, поставленный модом блоком на месте гибели, сюда
     * вовсе не попадает (его нет среди вещей события). Мод настроен так, что рюкзак пропадёт, - спасает как обычно.
     */
    private static boolean keptByTravelersBackpack(ItemEntity drop) {
        return ItemsInside.travelersBackpack(drop.getItem()) && drop.getAge() == UNLIMITED_AGE;
    }

    private static void deaths(MinecraftServer server) {
        if (DEATHS.isEmpty()) {
            return;
        }

        List<Death> now = List.copyOf(DEATHS);
        DEATHS.clear();
        for (Death death : now) {
            ServerLevel level = server.getLevel(death.world());
            if (level != null) {
                heard(level, death);
            }
        }
    }

    private static void heard(ServerLevel level, Death death) {
        List<ItemEntity> items = new ArrayList<>();
        for (UUID id : death.items()) {
            if (level.getEntity(id) instanceof ItemEntity item && item.isAlive() && !item.getItem().isEmpty()) {
                items.add(item);
            }
        }

        if (items.isEmpty()) {
            return;
        }

        Vec3 where = Vec3.atCenterOf(death.where());
        BoryaEntity nearest = null;
        for (BoryaEntity borya : level.getEntities(ModEntities.BORYA, any -> any.isAlive() && !any.isRemoved())) {
            if (borya.position().distanceTo(where) <= HEARS && (nearest == null || borya.distanceToSqr(where) < nearest.distanceToSqr(where))) {
                nearest = borya;
            }
        }

        if (nearest != null) {
            nearest.life().rescue().lost(level, death, items);
        }
    }

    private void lost(ServerLevel level, Death death, List<ItemEntity> items) {
        long until = level.getGameTime() + LIES;
        for (ItemEntity item : items) {
            this.lying.put(item.getUUID(), new Lying(death.whose(), until));
        }

        Kept his = this.kept.computeIfAbsent(death.whose(), whose -> new Kept());
        his.name = death.name();
        his.going = false;
        his.dropped += death.count();
        McFriend.LOGGER.info("Боря: {} погиб у {} - на земле {} вещей, бегу собирать", new Object[]{death.name(), death.where().toShortString(), items.size()});
    }

    /** Эту вещь на земле Боря ждёт для хозяина: в свой мешок её не подбирает. */
    public boolean waits(ItemEntity item) {
        return this.lying.containsKey(item.getUUID());
    }

    boolean anyLying() {
        return !this.lying.isEmpty();
    }

    /** Вещи на земле, которые ещё есть, - живые сущности в этом мире. */
    List<ItemEntity> lyingThere(ServerLevel level) {
        List<ItemEntity> there = new ArrayList<>();
        for (UUID id : this.lying.keySet()) {
            if (level.getEntity(id) instanceof ItemEntity item && item.isAlive()) {
                there.add(item);
            }
        }

        return there;
    }

    /** Первый раз за эту смерть: Боря скажет, что идёт собирать. */
    boolean firstGoing(ItemEntity item) {
        Lying lies = this.lying.get(item.getUUID());
        Kept his = lies == null ? null : this.kept.get(lies.whose());
        if (his == null || his.going) {
            return false;
        }

        his.going = true;
        return true;
    }

    /** Поднять вещь: сущность уходит из мира, её предмет - в сбережённое для хозяина. */
    boolean take(BoryaEntity who, ItemEntity item) {
        Lying lies = this.lying.remove(item.getUUID());
        if (lies == null || !item.isAlive() || item.getItem().isEmpty()) {
            return false;
        }

        ItemStack thing = item.getItem().copy();
        item.discard();
        Kept his = this.kept.computeIfAbsent(lies.whose(), whose -> new Kept());
        his.things.add(thing);
        his.gathered += thing.getCount();
        his.told = false;
        McFriend.LOGGER.info("Боря: поднял вещь погибшего {} - {}", his.name, thing.getHoverName().getString() + " ×" + thing.getCount());
        return true;
    }

    /** Вещи из тела погибшего (Corpse): переложены все разом, поэтому «выпало» и «поднял» растут поровну. */
    public void keep(UUID whose, String name, List<ItemStack> things) {
        if (things.isEmpty()) {
            return;
        }

        Kept his = this.kept.computeIfAbsent(whose, owner -> new Kept());
        int count = count(things);
        his.name = name;
        his.things.addAll(things);
        his.dropped += count;
        his.gathered += count;
        his.told = false;
    }

    /** Хозяин в этом мире недалеко, а вещи его уже собраны: к нему можно сходить. */
    ServerPlayer toVisit(BoryaEntity who, ServerLevel level) {
        for (Map.Entry<UUID, Kept> entry : this.kept.entrySet()) {
            if (entry.getValue().things.isEmpty() || this.waitsFor(entry.getKey())) {
                continue;
            }

            ServerPlayer owner = receiver(level, entry.getKey());
            if (owner != null && owner.distanceTo(who) <= VISITS && owner.distanceTo(who) > GIVES) {
                return owner;
            }
        }

        return null;
    }

    private boolean waitsFor(UUID whose) {
        for (Lying lies : this.lying.values()) {
            if (lies.whose().equals(whose)) {
                return true;
            }
        }

        return false;
    }

    /** Игрок, которому можно отдать вещи сейчас: в сети, в этом мире, жив и не в творческом режиме (там вещь пропала бы). */
    private static ServerPlayer receiver(ServerLevel level, UUID whose) {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(whose);
        return owner != null && owner.level() == level && owner.isAlive() && !owner.isSpectator() && !owner.getAbilities().instabuild ? owner : null;
    }

    void tick(BoryaEntity who, ServerLevel level) {
        if (who.tickCount % OFTEN != 0 || this.lying.isEmpty() && this.kept.isEmpty()) {
            return;
        }

        long now = level.getGameTime();
        this.lying.entrySet().removeIf(entry -> {
            Entity item = level.getEntity(entry.getKey());
            return now > entry.getValue().until() || !(item instanceof ItemEntity) || !item.isAlive();
        });
        this.forgetGiven();
        if (who.perished() || who.inFaint()) {
            return;
        }

        for (Map.Entry<UUID, Kept> entry : this.kept.entrySet()) {
            Kept his = entry.getValue();
            if (his.things.isEmpty()) {
                continue;
            }

            ServerPlayer owner = receiver(level, entry.getKey());
            if (owner != null && owner.distanceTo(who) <= GIVES) {
                this.give(who, owner, his, now);
            } else if (!his.told && !this.waitsFor(entry.getKey())) {
                ServerPlayer online = level.getServer().getPlayerList().getPlayer(entry.getKey());
                if (online != null) {
                    his.told = true;
                    online.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        PlayerLanguage.tr(online, "Боря собрал твои вещи: %s шт. Подойди к нему - он отдаст."), count(his.things))));
                }
            }
        }
    }

    /** Everything given and nothing more to pick up: the record goes, or stays only for its unread entries. */
    void forgetGiven() {
        this.kept.entrySet().removeIf(entry -> {
            Kept his = entry.getValue();
            if (!his.things.isEmpty() || this.waitsFor(entry.getKey())) {
                return false;
            }

            // A later death starts counting from zero, as with a new record.
            his.dropped = 0;
            his.gathered = 0;
            return his.unread.isEmpty();
        });
    }

    /** Отдать хозяину рядом: в его инвентарь, сколько влезет; остальное ждёт следующей встречи. */
    public void give(BoryaEntity who, ServerPlayer owner) {
        Kept his = this.kept.get(owner.getUUID());
        if (his != null && !his.things.isEmpty() && owner.distanceTo(who) <= GIVES && receiver((ServerLevel)who.level(), owner.getUUID()) == owner) {
            this.give(who, owner, his, who.level().getGameTime());
        }
    }

    private void give(BoryaEntity who, ServerPlayer owner, Kept his, long now) {
        int was = count(his.things);
        Iterator<ItemStack> things = his.things.iterator();
        while (things.hasNext()) {
            ItemStack thing = things.next();
            owner.getInventory().add(thing);
            if (thing.isEmpty()) {
                things.remove();
            }
        }

        int left = count(his.things);
        int given = was - left;
        if (given > 0) {
            Gaze.at(who, owner.getEyePosition());
            who.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            String[] lines = his.gathered < his.dropped ? GIVE_SOME : GIVE;
            who.bubble().say2(lines[who.getRandom().nextInt(lines.length)]);
            owner.sendSystemMessage(Component.literal(String.format(Locale.ROOT, PlayerLanguage.tr(owner, "Боря вернул твои вещи: %s шт."), given)));
            McFriend.LOGGER.info("Боря: вернул {} вещи после смерти - {} шт., не влезло {}", new Object[]{his.name, given, left});
        }

        if (left > 0 && now - his.fullSaid >= FULL_AGAIN) {
            his.fullSaid = now;
            owner.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                PlayerLanguage.tr(owner, "Не влезло: %s шт. Освободи место - Боря отдаст остальное."), left)));
        }
    }

    private static int count(List<ItemStack> things) {
        int all = 0;
        for (ItemStack thing : things) {
            all += thing.getCount();
        }

        return all;
    }

    /** Всё сбережённое - на землю там, где Боря (погиб или ушёл): вещи не пропадают вместе с ним. */
    void dropAll(BoryaEntity who, String why) {
        int all = 0;
        for (Kept his : this.kept.values()) {
            for (ItemStack thing : his.things) {
                all += thing.getCount();
                who.spawnAtLocation(thing);
            }

            his.things.clear();
            // An unknown item cannot lie on the ground: the entries stay with him, and the log keeps them for an admin.
            if (!his.unread.isEmpty()) {
                McFriend.LOGGER.warn("Боря: {} - вещи неизвестных модов игрока {} на землю не положить: {}",
                    new Object[]{why, his.name, his.unread});
            }
        }

        this.lying.clear();
        this.forgetGiven();
        if (all > 0) {
            McFriend.LOGGER.info("Боря: {} - сбережённые вещи погибших ({} шт.) лежат у {}", new Object[]{why, all, who.blockPosition().toShortString()});
        }
    }

    void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (this.kept.isEmpty() && this.lying.isEmpty()) {
            return;
        }

        CompoundTag rescue = new CompoundTag();
        ListTag owners = new ListTag();
        this.kept.forEach((whose, his) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("Whose", whose);
            one.putString("Name", his.name);
            one.putInt("Dropped", his.dropped);
            one.putInt("Gathered", his.gathered);
            ListTag things = new ListTag();
            for (ItemStack thing : his.things) {
                things.add(thing.save(registries));
            }

            for (CompoundTag unread : his.unread) {
                things.add(unread.copy());
            }

            one.put("Things", things);
            owners.add(one);
        });
        rescue.put("Kept", owners);
        ListTag ground = new ListTag();
        this.lying.forEach((item, lies) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("Item", item);
            one.putUUID("Whose", lies.whose());
            one.putLong("Until", lies.until());
            ground.add(one);
        });
        rescue.put("Lying", ground);
        tag.put(SAVED, rescue);
    }

    void load(CompoundTag tag, HolderLookup.Provider registries) {
        this.kept.clear();
        this.lying.clear();
        CompoundTag rescue = tag.getCompound(SAVED);
        ListTag owners = rescue.getList("Kept", Tag.TAG_COMPOUND);
        for (int i = 0; i < owners.size(); i++) {
            CompoundTag one = owners.getCompound(i);
            if (!one.hasUUID("Whose")) {
                continue;
            }

            Kept his = new Kept();
            his.name = one.getString("Name");
            his.dropped = one.getInt("Dropped");
            his.gathered = one.getInt("Gathered");
            ListTag things = one.getList("Things", Tag.TAG_COMPOUND);
            for (int j = 0; j < things.size(); j++) {
                CompoundTag stored = things.getCompound(j);
                ItemStack thing = StoredItems.read(registries, stored);
                if (!thing.isEmpty()) {
                    his.things.add(thing);
                } else if (StoredItems.holdsItem(stored)) {
                    his.unread.add(stored.copy());
                }
            }

            if (!his.unread.isEmpty()) {
                McFriend.LOGGER.warn("Боря: {} сбережённых вещей игрока {} не прочитано (предмет неизвестен) - "
                    + "сохраню как есть", his.unread.size(), his.name);
            }

            this.kept.put(one.getUUID("Whose"), his);
        }

        ListTag ground = rescue.getList("Lying", Tag.TAG_COMPOUND);
        for (int i = 0; i < ground.size(); i++) {
            CompoundTag one = ground.getCompound(i);
            if (one.hasUUID("Item") && one.hasUUID("Whose")) {
                this.lying.put(one.getUUID("Item"), new Lying(one.getUUID("Whose"), one.getLong("Until")));
                this.kept.computeIfAbsent(one.getUUID("Whose"), whose -> new Kept());
            }
        }
    }
}
