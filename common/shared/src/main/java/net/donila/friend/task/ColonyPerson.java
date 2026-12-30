package net.donila.friend.task;

import java.util.UUID;
import net.donila.friend.home.HomeMemory;

/** Чьи права в колонии считаются для дела Бори ({@link Colonies}). Только выбор человека, без мира и MineColonies. */
final class ColonyPerson {
    /** Неясно, чьи права считать: земля колонии закрыта, кто бы ни стоял рядом ({@link Colonies}). */
    static final UUID UNKNOWN = null;

    private ColonyPerson() {
    }

    /** giver - для кого дело ({@link Task#doneFor}); null или сам Боря - своё дело ({@link #ownWork}). */
    static UUID of(UUID giver, UUID borya, UUID ownWork) {
        return giver == null || giver.equals(borya) ? ownWork : giver;
    }

    /** Своё дело - с правами хозяина дома; нет его - позвавшего за собой (caller), а никто не звал - неясно. */
    static UUID ownWork(UUID homeOwner, UUID caller) {
        return homeOwner != null ? homeOwner : caller;
    }

    /** Хозяин дома, а без дома - привала. Не HomeMemory.home(): у привала она даёт привал, а он бывает чужой. */
    static UUID homeOwner(HomeMemory.Home primary, HomeMemory.Home temporary) {
        HomeMemory.Home home = primary != null ? primary : temporary;
        return home == null ? UNKNOWN : home.whose();
    }

    /** Привал дал хозяин постоянного дома, а не гость. */
    static boolean ownCamp(HomeMemory.Home primary, HomeMemory.Home temporary) {
        return primary != null && temporary != null && primary.whose() != null && primary.whose().equals(temporary.whose());
    }

    /**
     * Кто просил то, что Боря добывает ради заказа на вещь: записанный в подзаказе, а в старом сохранении там сам Боря
     * или никто - тогда тот, кто дал заказ на вещь.
     */
    static UUID ofSupply(UUID stored, UUID borya, UUID craftGiver) {
        return stored == null || stored.equals(borya) ? craftGiver : stored;
    }
}
