// По мотивам Madiii765/borya-is-stealing (CC0).
package net.donila.friend.task;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.food.Food;
import net.donila.friend.meter.Meter;
import net.donila.friend.mind.Settings;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.PlayerLanguage;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Шутка: игрок начинает есть, а Боря появляется у него за спиной и утаскивает кусок себе. Шанс на каждую попытку
 * поесть - {@link #CHANCE_FAR} (Боря в {@link #FAR} блоках), {@link #CHANCE_NEAR}, если Боря в {@link #NEAR} блоках;
 * после кражи у этого игрока - не раньше, чем через {@link #AGAIN} тиков. Боря переносится за спину игроку, туда,
 * где тот его не видит ({@link Teleport#behindBackN}); не нашлось места, а сам он не вплотную - кражи нет.
 *
 * <p>Кусок не пропадает: он ложится в мешок Бори, а если мешок полон - Боря тут же его съедает (сытость). Крадёт
 * только обычную еду без эффектов (не золотые яблоки, не гнилую плоть), не у игрока в творческом режиме (там кусок
 * создался бы из ничего) и никогда - последнюю еду у голодного (сытость {@link #STARVING} и меньше, еды в
 * инвентаре одна штука). Только когда Боря без дел, спокоен и не спит. Выключатель {@link Settings#foodTheft}
 * (mcfriend.json, на сервере - один на всех игроков), по умолчанию включён, как в оригинале (там выключателя нет).
 *
 * <p>По мотивам Madiii765/borya-is-stealing (CC0, {@code BoryaIsStealing}).
 */
public final class StealsFood {
    static final double NEAR = 10.0;
    static final double FAR = 32.0;
    static final float CHANCE_NEAR = 0.15F;
    static final float CHANCE_FAR = 0.05F;
    static final long AGAIN = 1200L;
    static final int STARVING = 6;
    /** За спиной - не дальше стольких блоков; уже так близко - крадёт и без переноса. */
    static final double BEHIND = 3.0;
    private static final String[] STOLE = new String[]{
        "Ой. Это было твоё? Очень вкусно.",
        "Делиться надо! Спасибо.",
        "Я только попробовать."
    };
    /** Игрок - тик последней кражи у него; до перезапуска сервера. */
    private static final Map<UUID, Long> LAST = new HashMap<>();

    private StealsFood() {
    }

    public static void register() {
        Platform.get().events().useItem(StealsFood::used);
        Platform.get().events().serverStopped(server -> LAST.clear());
    }

    public static boolean enabled() {
        return Settings.get().foodTheft;
    }

    public static void toggle() {
        Settings settings = Settings.get();
        settings.foodTheft = !settings.foodTheft;
        settings.save();
    }

    private static InteractionResultHolder<ItemStack> used(Player player, Level level, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !enabled() || !(player instanceof ServerPlayer you) || !(level instanceof ServerLevel world)
            || you.isCreative() || you.isSpectator() || !tasty(you, stack) || starving(you)) {
            return InteractionResultHolder.pass(stack);
        }

        long now = world.getGameTime();
        Long last = LAST.get(you.getUUID());
        if (last != null && now >= last && now - last < AGAIN) {
            return InteractionResultHolder.pass(stack);
        }

        BoryaEntity borya = nearest(world, you);
        if (borya == null) {
            return InteractionResultHolder.pass(stack);
        }

        double far = borya.distanceTo(you);
        if (world.getRandom().nextFloat() >= (far <= NEAR ? CHANCE_NEAR : CHANCE_FAR)) {
            return InteractionResultHolder.pass(stack);
        }

        boolean appeared = Teleport.behindBackN(borya, you, BEHIND);
        if (!appeared && far > BEHIND) {
            return InteractionResultHolder.pass(stack);
        }

        LAST.put(you.getUUID(), now);
        steal(borya, you, world, stack.split(1), appeared);
        return InteractionResultHolder.fail(stack);
    }

    /** Обычная еда без эффектов, которую игрок сейчас и правда начнёт есть. */
    private static boolean tasty(ServerPlayer you, ItemStack stack) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        return Food.edible(stack) && food != null && food.effects().isEmpty() && you.canEat(food.canAlwaysEat());
    }

    /** Голоден, а еды - эта последняя штука. */
    private static boolean starving(ServerPlayer you) {
        if (you.getFoodData().getFoodLevel() > STARVING) {
            return false;
        }

        int food = 0;
        for (int slot = 0; slot < you.getInventory().getContainerSize(); slot++) {
            ItemStack stack = you.getInventory().getItem(slot);
            if (Food.edible(stack)) {
                food += stack.getCount();
            }
        }

        return food <= 1;
    }

    private static BoryaEntity nearest(ServerLevel world, ServerPlayer you) {
        BoryaEntity nearest = null;
        for (BoryaEntity borya : world.getEntitiesOfClass(BoryaEntity.class, you.getBoundingBox().inflate(FAR), StealsFood::free)) {
            if (borya.distanceTo(you) <= FAR && (nearest == null || borya.distanceTo(you) < nearest.distanceTo(you))) {
                nearest = borya;
            }
        }

        return nearest;
    }

    private static boolean free(BoryaEntity borya) {
        return borya.isAlive() && !borya.isRemoved() && !borya.perished() && !borya.inFaint() && !borya.isSleeping()
            && !borya.isPassenger() && !borya.angry() && !borya.enemy().alert() && borya.tasks().withoutDoes();
    }

    private static void steal(BoryaEntity borya, ServerPlayer you, ServerLevel world, ItemStack bite, boolean appeared) {
        String name = bite.getHoverName().getString();
        ItemStack left = borya.stow(bite);
        boolean ate = !left.isEmpty();
        if (ate) {
            // Мешок полон: съедает сразу, кусок не пропадает зря.
            Meter satiety = borya.meters().get("сытость");
            if (satiety != null) {
                satiety.add(Food.restores(left));
            }

            world.playSound(null, borya.getX(), borya.getY(), borya.getZ(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 1.0F, 1.2F);
        }

        world.playSound(null, you.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 1.0F, 1.2F);
        if (appeared) {
            world.playSound(null, borya.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.7F, 1.3F);
        }

        Gaze.at(borya, you.getEyePosition());
        borya.swing(InteractionHand.MAIN_HAND);
        borya.bubble().say2(STOLE[borya.getRandom().nextInt(STOLE.length)]);
        you.sendSystemMessage(Component.literal(PlayerLanguage.tr(you, "Боря стащил у тебя еду!")));
        McFriend.LOGGER.info("Боря: стащил у {} {} - {}{}", new Object[]{you.getGameProfile().getName(), name, ate ? "съел сразу" : "в мешок",
            appeared ? ", появился за спиной" : ""});
    }
}
