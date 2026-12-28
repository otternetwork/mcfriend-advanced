package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/**
 * Что из блоков других модов ({@link ModThings}) Боря уже знает и когда о чём говорил. Вид - имя файла реплик
 * (thing_fridge). Здесь только решения и сохранение, без мира, поэтому всё проверяется тестами.
 */
public final class ThingMemory {
    /** Об одном виде - не чаще раза в игровые сутки. */
    static final long DAY = 24000L;
    /** Вещь простояла столько рядом или дома, и ею уже пользуются: удивляться поздно, даже если он её не видел. */
    static final long STOOD = 1200L;
    private static final String SAVED = "Вещи модов";
    private final Set<String> familiar = new LinkedHashSet<>();
    private final Map<String, Long> lastSaid = new HashMap<>();
    /** Когда новый вид впервые оказался рядом или дома. Не сохраняется. */
    private final Map<String, Long> since = new HashMap<>();
    /** Вид последней реплики между делом; пусто - она была о другом. */
    private String lastTopic = "";
    /** Вещи дома хоть раз учтены: до этого удивляться нельзя. */
    private boolean settled;

    // Не сохраняются: после загрузки мира всё вокруг и дома учитывается заново.
    boolean lookedAround;
    Vec3 homeSeen;
    /** Пока звучит реплика этого хозяина, Боря смотрит на вещь. */
    Object speech;
    Vec3 lookAt;

    /** Вид рядом с Борей: видит ли он хоть одну такую вещь. */
    record Sighting(String kind, boolean visible) {
    }

    /**
     * Чему удивиться. Занят - всё новое молча становится знакомым. Свободен - удивляется ближайшему новому, что
     * видит, остальное новое молча знакомо; если нового не видно (за стеной), оно пока остаётся новым.
     *
     * @param nearby виды от ближнего к дальнему
     * @return вид для реплики первого взгляда или null
     */
    String notice(List<Sighting> nearby, boolean free) {
        String surprise = null;
        if (free) {
            for (Sighting sighting : nearby) {
                if (sighting.visible() && !this.familiar.contains(sighting.kind())) {
                    surprise = sighting.kind();
                    break;
                }
            }

            if (surprise == null) {
                return null;
            }
        }

        for (Sighting sighting : nearby) {
            this.familiar.add(sighting.kind());
        }

        return surprise;
    }

    /** Эти виды стоят рядом или дома: простоявшее {@link #STOOD} знакомо молча. */
    void standing(Collection<String> kinds, long now) {
        for (String kind : kinds) {
            Long first = this.since.putIfAbsent(kind, now);
            if (first != null && now - first >= STOOD) {
                this.familiar.add(kind);
            }
        }
    }

    boolean knows(String kind) {
        return this.familiar.contains(kind);
    }

    boolean knowsAnything() {
        return !this.familiar.isEmpty();
    }

    void learn(Collection<String> kinds) {
        this.familiar.addAll(kinds);
    }

    boolean settled() {
        return this.settled;
    }

    void settle() {
        this.settled = true;
    }

    /** О чём из этого можно сказать между делом: знакомое, не то же, что в прошлый раз, и не чаще раза в сутки. */
    List<String> topics(Collection<String> nearby, long now) {
        List<String> topics = new ArrayList<>();
        for (String kind : nearby) {
            Long said = this.lastSaid.get(kind);
            if (this.familiar.contains(kind) && !kind.equals(this.lastTopic) && (said == null || now - said >= DAY)) {
                topics.add(kind);
            }
        }

        return topics;
    }

    void said(String kind, long now) {
        this.lastSaid.put(kind, now);
        this.lastTopic = kind;
    }

    /** Между делом сказано о другом: мысль, разговор, шутка. */
    void saidOther() {
        this.lastTopic = "";
    }

    public void save(CompoundTag tag) {
        CompoundTag all = new CompoundTag();
        ListTag known = new ListTag();
        for (String kind : this.familiar) {
            known.add(StringTag.valueOf(kind));
        }

        CompoundTag when = new CompoundTag();
        for (Map.Entry<String, Long> one : this.lastSaid.entrySet()) {
            when.putLong(one.getKey(), one.getValue());
        }

        all.put("знает", known);
        all.put("говорил", when);
        all.putString("прошлая", this.lastTopic);
        all.putBoolean("освоился", this.settled);
        tag.put(SAVED, all);
    }

    public void load(CompoundTag tag, long now) {
        CompoundTag all = tag.getCompound(SAVED);
        this.familiar.clear();
        this.lastSaid.clear();
        this.since.clear();
        ListTag known = all.getList("знает", Tag.TAG_STRING);
        for (int i = 0; i < known.size(); i++) {
            this.familiar.add(known.getString(i));
        }

        CompoundTag when = all.getCompound("говорил");
        for (String kind : when.getAllKeys()) {
            this.lastSaid.put(kind, Math.min(when.getLong(kind), now));
        }

        this.lastTopic = all.getString("прошлая");
        this.settled = all.getBoolean("освоился");
        this.lookedAround = false;
        this.homeSeen = null;
        this.speech = null;
        this.lookAt = null;
    }
}
