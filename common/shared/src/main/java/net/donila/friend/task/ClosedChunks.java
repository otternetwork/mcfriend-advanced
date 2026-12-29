package net.donila.friend.task;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;

/**
 * Закрытые куски вокруг одного Бори для {@link Colonies}, без мира и без MineColonies: у каждого человека, для которого
 * он работает, свой набор. Сменилось дело - меняется только то, чей набор сейчас в силе. Наборы не изменяются, новый
 * опрос делает новые: их читает и поиск пути в другом потоке. Человек null - ближайший игрок (ColonyPerson.NEAREST).
 */
final class ClosedChunks {
    private final Map<UUID, LongSet> byPerson = new HashMap<>();
    /** Что было закрыто вокруг до первого удачного опроса: пока ответа нет, оно закрыто каждому. */
    private final LongSet atStart;
    /** Известные куски колоний, кому бы они ни были открыты. */
    private LongSet colonies = LongSets.EMPTY_SET;
    private boolean asked;
    private int askedX;
    private int askedZ;
    private boolean colonyNear;
    private boolean anyClosed;
    private UUID person;
    private LongSet current;
    private List<LongSet> others = List.of();
    private final Map<LongSet, LongSet> withOthers = new IdentityHashMap<>();

    ClosedChunks(LongSet atStart) {
        this.atStart = atStart;
        this.current = atStart;
        this.anyClosed = !atStart.isEmpty();
    }

    /** Те из closed, что не дальше radius кусков от центра. */
    static LongOpenHashSet around(LongSet closed, int centreX, int centreZ, int radius) {
        LongOpenHashSet near = new LongOpenHashSet();
        for (long key : closed) {
            if (Math.abs(ChunkPos.getX(key) - centreX) <= radius && Math.abs(ChunkPos.getZ(key) - centreZ) <= radius) {
                near.add(key);
            }
        }
        return near;
    }

    /** Рядом колония или закрытое: иначе все наборы пусты, и чьи права считать, всё равно. */
    boolean matters() {
        return this.colonyNear || this.anyClosed;
    }

    /** Опрос вокруг этого куска, удачный или нет. */
    void askedAround(int chunkX, int chunkZ) {
        this.askedX = chunkX;
        this.askedZ = chunkZ;
    }

    /** Он дальше moved кусков от места последнего опроса: пешком так не уйти, это телепорт. */
    boolean movedFrom(int chunkX, int chunkZ, int moved) {
        return Math.abs(chunkX - this.askedX) > moved || Math.abs(chunkZ - this.askedZ) > moved;
    }

    boolean knows(UUID one) {
        return this.byPerson.containsKey(one);
    }

    LongSet of(UUID one) {
        LongSet closed = this.byPerson.get(one);
        return closed != null ? closed : this.asked ? LongSets.EMPTY_SET : this.atStart;
    }

    LongSet current() {
        return this.current;
    }

    void turnTo(UUID one) {
        this.person = one;
        this.current = this.of(one);
    }

    /**
     * Удачный опрос: seen - спрошенные куски, inColony - какие из них в колонии, shut - какие кому закрыты. Кого в shut
     * нет, того забывает. Кусок не из seen (не загружен или далеко) остаётся, каким был.
     */
    void judged(LongSet inColony, LongSet seen, Map<UUID, LongSet> shut) {
        Map<UUID, LongSet> renewed = new HashMap<>();
        shut.forEach((one, closed) -> renewed.put(one, renewed(this.of(one), seen, closed)));
        this.byPerson.clear();
        this.byPerson.putAll(renewed);
        this.asked = true;
        this.colonies = renewed(this.colonies, seen, inColony);
        this.colonyNear = !inColony.isEmpty();
        this.settle();
    }

    /** Опрос не удался: что известно, остаётся, а кого ещё не судили, тому закрыта вся известная земля колоний. */
    void notJudged(Set<UUID> persons) {
        for (UUID one : persons) {
            this.byPerson.putIfAbsent(one, this.asked ? this.colonies : this.atStart);
        }
        this.settle();
    }

    private void settle() {
        this.anyClosed = this.byPerson.values().stream().anyMatch(closed -> !closed.isEmpty());
        this.withOthers.clear();
        this.turnTo(this.person);
    }

    private static LongSet renewed(LongSet before, LongSet seen, LongSet shut) {
        LongOpenHashSet after = new LongOpenHashSet(before);
        after.removeAll(seen);
        after.addAll(shut);
        if (after.equals(before)) {
            return before;
        }
        return after.isEmpty() ? LongSets.EMPTY_SET : LongSets.unmodifiable(after);
    }

    /** Действующий набор вместе с наборами других Борь этого мира. Те же наборы - тот же ответ, без счёта заново. */
    LongSet with(List<LongSet> othersClosed) {
        if (!same(this.others, othersClosed)) {
            this.others = othersClosed;
            this.withOthers.clear();
        }
        if (othersClosed.isEmpty()) {
            return this.current;
        }
        return this.withOthers.computeIfAbsent(this.current, mine -> {
            LongOpenHashSet all = new LongOpenHashSet(mine);
            othersClosed.forEach(all::addAll);
            return LongSets.unmodifiable(all);
        });
    }

    private static boolean same(List<LongSet> one, List<LongSet> other) {
        if (one.size() != other.size()) {
            return false;
        }
        for (int i = 0; i < one.size(); i++) {
            if (one.get(i) != other.get(i)) {
                return false;
            }
        }
        return true;
    }
}
