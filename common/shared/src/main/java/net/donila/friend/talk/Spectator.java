package net.donila.friend.talk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.FakePlayers;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.donila.friend.wood.Trees;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Боря-зритель, без зависимостей от других модов:
// - игрок рядом свалил целое дерево разом (FallingTree и похожие моды): после удара игрока по бревну за тот же тик
//   пропало не меньше WHOLE_TREE брёвен того же дерева. Брёвна считаем до удара: лоадер зовёт logBreaking, пока
//   дерево ещё стоит (Forge/NeoForge - BreakEvent с приоритетом HIGHEST, раньше FallingTree; Fabric -
//   PlayerBlockBreakEvents.BEFORE, а FallingTree на Fabric валит дерево только в AFTER), а смотрим в конце тика сервера;
// - игрок перенёс его заклинанием (Ars Nouveau Blink, Recall из Ars Additions: всё идёт через
//   EffectBlink.warpEntity, а тот шлёт событие EntityTeleportEvent.EnderEntity, Forge и NeoForge) - лоадер зовёт
//   movedByMagic, в конце тика, если он и правда сдвинулся, Боря говорит ближайшему игроку. На Fabric такого
//   события нет (и Ars Nouveau там нет).
// Редко: пауза у каждой реплики своя, по умолчанию у Said - 30 минут. Выключатель spectator.remarks=false.
public final class Spectator {
    public static final String OPTION = "spectator.remarks";
    static final int WHOLE_TREE = 6;
    static final int TREE_LOOK = 256;
    static final double SEES = 24.0;
    static final double CASTER = 16.0;
    static final double MOVED = 4.0;
    private static final List<Felling> FELLINGS = new ArrayList<>();
    private static final List<Moved> MOVES = new ArrayList<>();

    private Spectator() {
    }

    public static void register() {
        FriendModules.define(OPTION, "true");
        Platform.get().events().serverTickEnd(server -> settle());
    }

    // Игрок вот-вот сломает блок (дерево ещё целое).
    public static void logBreaking(Level level, Player player, BlockPos where, BlockState state) {
        if (!(level instanceof ServerLevel world3) || player == null || player.isSpectator() || FakePlayers.fake(player)
            || !Trees.log(state) || !FriendModules.option(OPTION, true) || watcher(world3, where, player) == null) {
            return;
        }

        // FallingTree шлёт такое же событие на каждое бревно, которое ломает сам: это бревно уже посчитано.
        for (Felling felling : FELLINGS) {
            if (felling.world3() == world3 && felling.tree().contains(where)) {
                return;
            }
        }

        Set<BlockPos> tree = tree(world3, where);
        if (tree.size() > WHOLE_TREE) {
            FELLINGS.add(new Felling(world3, player, where.immutable(), tree));
        }
    }

    // Чужое волшебство вот-вот перенесёт сущность (событие можно было отменить, поэтому смотрим в конце тика).
    public static void movedByMagic(Entity who) {
        if (who instanceof BoryaEntity borya && FriendModules.option(OPTION, true)) {
            MOVES.add(new Moved(borya, borya.position()));
        }
    }

    private static void settle() {
        for (Felling felling : FELLINGS) {
            int gone = 0;
            for (BlockPos log : felling.tree()) {
                if (!log.equals(felling.where()) && felling.world3().isLoaded(log) && !Trees.log(felling.world3().getBlockState(log))) {
                    gone++;
                }
            }

            BoryaEntity borya = gone >= WHOLE_TREE ? watcher(felling.world3(), felling.where(), felling.player()) : null;
            if (borya != null && borya.answer2(Lines.TREE_FELLED, felling.player())) {
                McFriend.LOGGER.info("Боря: {} свалил дерево разом ({} брёвен) — сказал", felling.player().getName().getString(), gone + 1);
            }
        }

        FELLINGS.clear();
        for (Moved moved : MOVES) {
            BoryaEntity borya = moved.borya();
            if (borya.isAlive() && !borya.isSleeping() && !borya.inFaint() && borya.position().distanceTo(moved.from()) > MOVED) {
                Player caster = nearest(borya, borya.position());
                if (caster == null) {
                    caster = nearest(borya, moved.from());
                }

                if (caster != null && borya.answer2(Lines.SPELL_MOVED, caster)) {
                    McFriend.LOGGER.info("Боря: перенесли волшебством на {} блоков, рядом {} — сказал",
                        Math.round(borya.position().distanceTo(moved.from())), caster.getName().getString());
                }
            }
        }

        MOVES.clear();
    }

    // Брёвна одного дерева от этого: соседние по граням, рёбрам и углам, не больше TREE_LOOK.
    private static Set<BlockPos> tree(ServerLevel world3, BlockPos where) {
        Set<BlockPos> tree = new LinkedHashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        tree.add(where.immutable());
        next.add(where.immutable());
        while (!next.isEmpty() && tree.size() < TREE_LOOK) {
            BlockPos log = next.poll();
            for (BlockPos near : BlockPos.betweenClosed(log.offset(-1, -1, -1), log.offset(1, 1, 1))) {
                if (tree.size() >= TREE_LOOK) {
                    break;
                }

                if (!tree.contains(near) && world3.isLoaded(near) && Trees.log(world3.getBlockState(near))) {
                    BlockPos found = near.immutable();
                    tree.add(found);
                    next.add(found);
                }
            }
        }

        return tree;
    }

    // Боря, который не спит и видит этого игрока, рядом с местом.
    private static BoryaEntity watcher(ServerLevel world3, BlockPos where, Player player) {
        return world3.getEntitiesOfClass(BoryaEntity.class, new AABB(where).inflate(SEES),
                borya -> borya.isAlive() && !borya.isSleeping() && !borya.inFaint() && borya.hasLineOfSight(player))
            .stream()
            .min(Comparator.comparingDouble(borya -> borya.distanceToSqr(Vec3.atCenterOf(where))))
            .orElse(null);
    }

    private static Player nearest(BoryaEntity borya, Vec3 where) {
        return borya.level().getNearestPlayer(where.x, where.y, where.z, CASTER,
            entity -> entity instanceof Player one && !one.isSpectator() && one.isAlive() && !FakePlayers.fake(one));
    }

    private record Felling(ServerLevel world3, Player player, BlockPos where, Set<BlockPos> tree) {
    }

    private record Moved(BoryaEntity borya, Vec3 from) {
    }
}
