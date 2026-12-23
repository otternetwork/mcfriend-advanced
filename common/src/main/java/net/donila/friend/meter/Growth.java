package net.donila.friend.meter;

import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Прокачки Бори от его же дел, нарочно скромные (по мотивам Serj-Kir/mcfriend-remake, «Прокачки от деятельности»).
 *
 * <ul>
 *   <li>Драки: каждые 2 минуты в бою - +1 к наибольшему здоровью, не больше +4 (у Serj-Kir +2 за 30 с).</li>
 *   <li>Выносливость: каждые 10 минут бега или работы киркой и топором - энергия тратится на 5% медленнее,
 *       не больше 15%.</li>
 *   <li>Выносливость еды: каждые 10 съеденных порций - сытость тратится на 5% медленнее, не больше 15%.</li>
 *   <li>Дальний бой: каждые 20 выстрелов - +0,1 к урону стрелы, не больше 5 уровней (у Serj-Kir 10 по +0,25).</li>
 * </ul>
 *
 * Хранятся только счётчики, уровни из них считаются; счётчики дальше потолка не растут. Всё в сущности Бори под
 * новым ключом «Рост»; без него - нули, как у нового Бори.
 */
public final class Growth {
    static final int FIGHT_TICKS_PER_HEALTH = 2400;
    static final int HEALTH_MAX = 4;
    static final int WORK_TICKS_PER_LEVEL = 12000;
    static final int MEALS_PER_LEVEL = 10;
    static final int ENDURANCE_MAX = 3;
    static final double ENDURANCE_STEP = 0.05;
    static final int SHOTS_PER_LEVEL = 20;
    static final int RANGED_MAX = 5;
    static final double RANGED_STEP = 0.1;
    /** В 1.21.1 модификатор атрибута узнаётся по id; в 1.20.1 - по UUID с тем же именем. */
    private static final ResourceLocation HEALTH_ID = McFriend.id("growth_health");
    private int fightTicks;
    private int workTicks;
    private int meals;
    private int shots;

    /** Каждый тик сервера, после усталости. */
    public void tick(BoryaEntity who) {
        if (who.fightHimNow() && this.fightTicks < FIGHT_TICKS_PER_HEALTH * HEALTH_MAX) {
            int was = this.healthBonus();
            this.fightTicks++;
            if (this.healthBonus() > was) {
                this.applyHealth(who);
                McFriend.LOGGER.info("Боря: окреп в драках - здоровье +{}", this.healthBonus());
            }
        }

        if ((who.isSprinting() || who.digNow()) && this.workTicks < WORK_TICKS_PER_LEVEL * ENDURANCE_MAX) {
            int was = this.staminaLevel();
            this.workTicks++;
            if (this.staminaLevel() > was) {
                McFriend.LOGGER.info("Боря: стал выносливее - уровень {}", this.staminaLevel());
            }
        }
    }

    /** Боря съел порцию (Tiredness.ate). */
    public void ate() {
        if (this.meals < MEALS_PER_LEVEL * ENDURANCE_MAX) {
            int was = this.foodLevel();
            this.meals++;
            if (this.foodLevel() > was) {
                McFriend.LOGGER.info("Боря: дольше сыт - уровень {}", this.foodLevel());
            }
        }
    }

    /** Боря выстрелил из лука или арбалета (Fight.shot). */
    public void shot() {
        if (this.shots < SHOTS_PER_LEVEL * RANGED_MAX) {
            int was = this.rangedLevel();
            this.shots++;
            if (this.rangedLevel() > was) {
                McFriend.LOGGER.info("Боря: метче стреляет - уровень дальнего боя {}", this.rangedLevel());
            }
        }
    }

    public int rangedLevel() {
        return Math.min(RANGED_MAX, this.shots / SHOTS_PER_LEVEL);
    }

    /** Прибавка к базовому урону стрелы от уровня дальнего боя (у обычной стрелы он 2). */
    public double arrowBonus() {
        return RANGED_STEP * this.rangedLevel();
    }

    public int healthBonus() {
        return Math.min(HEALTH_MAX, this.fightTicks / FIGHT_TICKS_PER_HEALTH);
    }

    public int staminaLevel() {
        return Math.min(ENDURANCE_MAX, this.workTicks / WORK_TICKS_PER_LEVEL);
    }

    public int foodLevel() {
        return Math.min(ENDURANCE_MAX, this.meals / MEALS_PER_LEVEL);
    }

    /** Множитель расхода энергии: 1,0 без прокачки, 0,85 на потолке. */
    public double energyDrain() {
        return 1.0 - ENDURANCE_STEP * this.staminaLevel();
    }

    /** Множитель расхода сытости: 1,0 без прокачки, 0,85 на потолке. */
    public double hungerDrain() {
        return 1.0 - ENDURANCE_STEP * this.foodLevel();
    }

    /**
     * Прибавка к здоровью - постоянный модификатор атрибута: он сохраняется вместе с атрибутами и читается раньше
     * здоровья, так что здоровье выше 20 после перезахода не обрезается.
     */
    public void applyHealth(BoryaEntity who) {
        AttributeInstance health = who.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) {
            return;
        }

        AttributeModifier old = health.getModifier(HEALTH_ID);
        int bonus = this.healthBonus();
        if (old != null && old.amount() == bonus) {
            return;
        }

        health.removeModifier(HEALTH_ID);
        if (bonus > 0) {
            health.addPermanentModifier(new AttributeModifier(HEALTH_ID, bonus, Operation.ADD_VALUE));
        }

        if (who.getHealth() > who.getMaxHealth()) {
            who.setHealth(who.getMaxHealth());
        }
    }

    public void save(CompoundTag tag) {
        CompoundTag mine = new CompoundTag();
        mine.putInt("бой", this.fightTicks);
        mine.putInt("работа", this.workTicks);
        mine.putInt("еда", this.meals);
        mine.putInt("выстрелы", this.shots);
        tag.put("Рост", mine);
    }

    public void load(CompoundTag tag) {
        CompoundTag mine = tag.getCompound("Рост");
        this.fightTicks = Math.max(0, mine.getInt("бой"));
        this.workTicks = Math.max(0, mine.getInt("работа"));
        this.meals = Math.max(0, mine.getInt("еда"));
        this.shots = Math.max(0, mine.getInt("выстрелы"));
    }
}
