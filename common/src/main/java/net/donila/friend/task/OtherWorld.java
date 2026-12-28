package net.donila.friend.task;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.donila.friend.platform.Platform;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;


import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

public final class OtherWorld {
    static final double CAUGHT_UP = 10.0;
    static final double STEPPED_TO = 5.0;
    static final int HOLD = 1;
    private boolean homeOnFoot;
    private BlockPos whereTo;
    private boolean youReturn;
    // Вернулся из ада, а не из Края или мира другого мода: только тогда спросит, как там в аду.
    private boolean fromHell;
    private final Set<Long> hold3 = new HashSet<>();
    private boolean dragonVictory;
    private final NetherTrip netherTrip = new NetherTrip();
    public static boolean YOU_OUTSIDE_FOR_WALL;
    // Попавшие в чужой мир за этот тик сервера; живёт до конца тика.
    private static final Set<BoryaEntity> STRANDED = new HashSet<>();

    public boolean homeOnFoot() {
        return this.homeOnFoot;
    }

    public BlockPos whereTo() {
        return this.whereTo;
    }

    public NetherTrip netherTrip() {
        return this.netherTrip;
    }

    public static boolean top(Level world3) {
        return OtherWorld.World.which2(world3) == OtherWorld.World.TOP;
    }

    public static void underKey() {
        Platform.get().events().playerChangedWorld((you, fromWhere, whereTo) -> {
            NetherTrip.crossed(you, fromWhere, whereTo);
            for (ServerLevel world3 : you.server.getAllLevels()) {
                if (top(world3)) {
                    for (BoryaEntity borya : world3.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
                        // Ушёл (или пришёл) не тот, кто позвал «Иди за мной», а позвавший здесь: Боря остаётся с ним
                        if (borya.followsOther(you)) {
                            McFriend.LOGGER.info("Боря: {} сменил мир, а я иду за {} — остаюсь с ним",
                                you.getGameProfile().getName(), borya.caller().getGameProfile().getName());
                            continue;
                        }
                        borya.otherWorld().youCrossed(borya, OtherWorld.World.which2(fromWhere), OtherWorld.World.which2(whereTo));
                    }
                }
            }
        });
        Platform.get().events().entityUnload(
                (who2, edge) -> {
                    if (who2 instanceof EnderDragon
                        && who2.getRemovalReason() == RemovalReason.KILLED
                        && OtherWorld.World.which2(edge) == OtherWorld.World.EDGE
                        && !edge.players().isEmpty()) {
                        for (ServerLevel world3 : edge.getServer().getAllLevels()) {
                            if (top(world3)) {
                                for (BoryaEntity borya : world3.getEntities(ModEntities.BORYA, b -> b.isAlive())) {
                                    if (borya.met().met2(Lines.MINE_DRAGON) == 0) {
                                        borya.otherWorld().dragonVictory = true;
                                        McFriend.LOGGER.info("Боря: дракон в Крае убит, пока ты там — при встрече порадуюсь");
                                    }
                                }
                            }
                        }
                    }
                }
            );
        // В чужой мир его переносят только мимо changeDimension (/tp и перенос копией у Waystones: новый Боря
        // в том мире). Игроков там может не быть, а мир без игроков и без закреплённых кусков через 300 тиков
        // перестаёт тикать сущности (emptyTime в ServerLevel.tick), так что своего тика он бы там не дождался.
        // Домой его отправляет следующий тик сервера.
        Platform.get().events().entityLoad((who2, world3) -> {
            if (who2 instanceof BoryaEntity borya && !top(world3) && !borya.otherWorld().netherTrip().there(borya)) {
                STRANDED.add(borya);
            }
        });
        Platform.get().events().serverTickEnd(server -> {
            for (BoryaEntity borya : List.copyOf(STRANDED)) {
                STRANDED.remove(borya);
                if (!borya.isRemoved()) {
                    borya.backFromOtherWorld();
                }
            }
            NetherTrip.watch(server);
        });
        Platform.get().events().playerDisconnect(NetherTrip::loggedOff);
    }

    public void youCrossed(BoryaEntity who, OtherWorld.World fromWhere, OtherWorld.World whereTo) {
        if (whereTo == OtherWorld.World.TOP) {
            if (this.homeOnFoot && fromWhere != OtherWorld.World.TOP) {
                this.youReturn = true;
                this.fromHell = fromWhere == OtherWorld.World.HELL;
                McFriend.LOGGER.info("Боря: ты вернулся из {}, я иду домой — догонишь, пойду с тобой", fromWhere.from2());
            }
        } else if (fromWhere == OtherWorld.World.TOP) {
            if (this.netherTrip.crossing() != null) {
                // Идёт за тобой в портал (NetherTrip); пока идёт, куски держат его живым.
                McFriend.LOGGER.info("Боря: ты ушёл {} — иду за тобой в портал, домой не иду", whereTo.into2());
                this.holdAtOnceNow(who);
                return;
            }

            boolean button = who.switched("ходить за мной");
            boolean inPlaceInMine = who.mine().locked();
            boolean sawOff = who.conduct() != BoryaEntity.SeeOff.NO && Cramped.underGround(who.level(), who.blockPosition());
            if (button) {
                who.flip("ходить за мной", false);
            }

            BlockPos home2 = this.home2(who);
            if (whereTo == OtherWorld.World.EDGE) {
                this.homeOnFoot = false;
                this.youReturn = false;
                boolean TRANSFER = Teleport.inWorld(who, home2, "ты ушёл в Край — сразу " + (who.home().home() != null ? "домой" : "к точке появления мира"));
                McFriend.LOGGER.info("Боря: ты в Крае — кнопка {}, {}", button ? "погасла" : "не была", TRANSFER ? "перенёсся" : "перенестись не вышло");
                this.holdAtOnceNow(who);
            } else {
                if (!button && !inPlaceInMine && !sawOff) {
                    McFriend.LOGGER.info("Боря: ты ушёл {} — живу, как жил", whereTo.into2());
                } else {
                    this.homeOnFoot = true;
                    this.whereTo = home2;
                    this.youReturn = false;
                    who.conduct(BoryaEntity.SeeOff.NO);
                    who.stop();
                    McFriend.LOGGER
                        .info(
                            "Боря: ты ушёл {} ({}) — иду {} пешком, {}",
                            new Object[]{
                                whereTo.into2(),
                                button ? "с кнопкой" : (inPlaceInMine ? "шахта вместе" : "проводы"),
                                who.home().home() != null ? "домой" : "к точке появления",
                                home2.toShortString()
                            }
                        );
                }

                this.holdAtOnceNow(who);
            }
        }
    }

    private void holdAtOnceNow(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            this.hold(world3, who);
        }
    }

    private BlockPos home2(BoryaEntity who) {
        HomeMemory.Home home = who.home().home();
        return home != null ? HomeIdle.floor(who.level(), home, who.getBbHeight()) : who.level().getSharedSpawnPos();
    }

    public void tick(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            if (who.tickCount % 10 == 0 && this.homeOnFoot) {
                this.roadHome(world3, who);
            }

            if (who.tickCount % 20 == 0) {
                this.hold(world3, who);
                this.gladVictory(world3, who);
            }

            this.netherTrip.tick(who);
        }
    }

    private void gladVictory(ServerLevel world3, BoryaEntity who) {
        if (this.dragonVictory) {
            if (who.met().met2(Lines.MINE_DRAGON) > 0) {
                this.dragonVictory = false;
            } else if (!who.isSleeping() && !who.inFaint()) {
                Player you = world3.getNearestPlayer(who, 10.0);
                if (you != null && !you.isSpectator() && you.isAlive() && who.hasLineOfSight(you)) {
                    if (Remark.say2(who, Lines.MINE_DRAGON, null)) {
                        who.met().met(Lines.MINE_DRAGON);
                        this.dragonVictory = false;
                        McFriend.LOGGER.info("Боря: ты вернулся из Края с победой — радуюсь");
                    }
                }
            }
        }
    }

    private void roadHome(ServerLevel world3, BoryaEntity who) {
        if (this.whereTo == null) {
            this.homeOnFoot = false;
        } else {
            double dx = this.whereTo.getX() + 0.5 - who.getX();
            double dz = this.whereTo.getZ() + 0.5 - who.getZ();
            if (Math.sqrt(dx * dx + dz * dz) <= 5.0) {
                this.homeOnFoot = false;
                this.youReturn = false;
                who.stop();
                McFriend.LOGGER.info("Боря: дошёл {} пешком", who.home().home() != null ? "домой" : "до точки появления");
            } else if (this.youReturn) {
                Player you = world3.getNearestPlayer(who, 10.0);
                if (you != null && !you.isSpectator() && you.isAlive() && who.hasLineOfSight(you)) {
                    this.homeOnFoot = false;
                    this.youReturn = false;
                    who.stop();
                    who.calledBy(you);
                    who.flip("ходить за мной", true);
                    who.behindMeFromHere(you.blockPosition(), world3.getGameTime());
                    Set<String> hell = this.fromHell ? Set.of("из ада") : Set.of();
                    boolean willSay = Remark.say2(who, Lines.MINE_RETURN, null, hell);
                    McFriend.LOGGER.info("Боря: ты догнал меня по дороге домой — снова «иди за мной»{}", willSay ? ", рад" : "");
                }
            }
        }
    }

    private void hold(ServerLevel world3, BoryaEntity who) {
        boolean must = this.homeOnFoot;

        for (ServerPlayer player : world3.getServer().getPlayerList().getPlayers()) {
            if (!top(player.level())) {
                must = true;
            }
        }

        if (YOU_OUTSIDE_FOR_WALL) {
            must = true;
        }

        Set<Long> piece2 = new HashSet<>();
        if (must && top(world3)) {
            ChunkPos ts = who.chunkPosition();

            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    piece2.add(ChunkPos.asLong(ts.x + dx, ts.z + dz));
                }
            }
        }

        for (long toward : piece2) {
            if (!this.hold3.contains(toward) && !world3.getForcedChunks().contains(toward)) {
                world3.setChunkForced(ChunkPos.getX(toward), ChunkPos.getZ(toward), true);
                this.hold3.add(toward);
            }
        }

        for (long toward : Set.copyOf(this.hold3)) {
            if (!piece2.contains(toward)) {
                world3.setChunkForced(ChunkPos.getX(toward), ChunkPos.getZ(toward), false);
                this.hold3.remove(toward);
            }
        }
    }

    public void release2(BoryaEntity who) {
        if (who.level() instanceof ServerLevel world3) {
            for (long toward : this.hold3) {
                world3.setChunkForced(ChunkPos.getX(toward), ChunkPos.getZ(toward), false);
            }

            this.hold3.clear();
        }
    }

    public int hold2() {
        return this.hold3.size();
    }

    public void save(CompoundTag tag) {
        CompoundTag my2 = new CompoundTag();
        my2.putBoolean("домойПешком", this.homeOnFoot);
        my2.putBoolean("тыВернулся", this.youReturn);
        my2.putBoolean("изАда", this.fromHell);
        my2.putBoolean("драконПобеждён", this.dragonVictory);
        if (this.whereTo != null) {
            my2.putLong("куда", this.whereTo.asLong());
        }

        my2.putLongArray("держу", this.hold3.stream().mapToLong(Long::longValue).toArray());
        this.netherTrip.save(my2);
        tag.put("mcfriend_другой_мир", my2);
    }

    public void load(CompoundTag tag) {
        if (tag.contains("mcfriend_другой_мир")) {
            CompoundTag my2 = tag.getCompound("mcfriend_другой_мир");
            this.homeOnFoot = my2.getBoolean("домойПешком");
            this.youReturn = my2.getBoolean("тыВернулся");
            this.fromHell = my2.getBoolean("изАда");
            this.dragonVictory = my2.getBoolean("драконПобеждён");
            this.whereTo = my2.contains("куда") ? BlockPos.of(my2.getLong("куда")) : null;
            this.hold3.clear();

            for (long toward : my2.getLongArray("держу")) {
                this.hold3.add(toward);
            }

            this.netherTrip.load(my2);
        }
    }

    public enum World {
        TOP,
        HELL,
        EDGE,
        // Миры из модов: Сумеречный лес, данж Blood Magic, карманный мир Iron's. Для Бори это как ад.
        FOREIGN;

        // По ключу мира, а не по типу: у миров из модов свои типы (или тип обычного мира), а свой мир
        // у Бори только сам обычный мир. По типу Сумеречный лес раньше считался обычным миром.
        public static OtherWorld.World which2(Level world3) {
            if (world3.dimension() == Level.OVERWORLD) {
                return TOP;
            } else if (world3.dimension() == Level.NETHER) {
                return HELL;
            } else {
                return world3.dimension() == Level.END ? EDGE : FOREIGN;
            }
        }

        String from2() {
            return this == HELL ? "ада" : (this == EDGE ? "Края" : "чужого мира");
        }

        String into2() {
            return this == HELL ? "в ад" : "в чужой мир";
        }
    }
}
