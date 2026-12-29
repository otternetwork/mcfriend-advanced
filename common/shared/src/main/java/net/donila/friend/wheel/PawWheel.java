package net.donila.friend.wheel;

import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.box.Storage;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.home.StorageMarks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

// Колесо, когда игрок смотрит на хранилище: «Это Борин сундук» ставит на нём лапку (StorageMarks), «Сундук не
// Борин» снимает. Любой игрок: Боря один на всех. Место хранилища ездит в поле bed пакетов колеса (WheelShow,
// WheelPick), если под прицелом не кровать: так формат пакетов не меняется.
// По мотивам MrGlany/myfriend-Borya-reborn home/StockAccess (там - разрешение хозяина, здесь - подсказка для всех).
public final class PawWheel {
    static final String MARK = "сундук_борин";
    static final String UNMARK = "сундук_не_борин";

    private PawWheel() {
    }

    // Хранилище под прицелом игрока, на расстоянии руки, или null.
    public static BlockPos looked(ServerPlayer player, long look) {
        if (look == Long.MIN_VALUE) {
            return null;
        }

        BlockPos where = BlockPos.of(look);
        ServerLevel world3 = player.serverLevel();
        if (!world3.isLoaded(where) || player.getEyePosition().distanceTo(where.getCenter()) > Wheel.HAND) {
            return null;
        }

        return Storage.looks(world3, where, world3.getBlockState(where)) ? where.immutable() : null;
    }

    public static void answers(ServerPlayer player, BoryaEntity borya, BlockPos box, List<WheelShow.Answer> answer) {
        if (box == null || borya.perished()) {
            return;
        }

        ServerLevel world3 = player.serverLevel();
        if (StorageMarks.marked(world3, box)) {
            answer.add(new WheelShow.Answer(UNMARK, "Сундук не Борин", true, "", Wheel.HOME_FOLDER));
        } else {
            String cannot = cannot(world3, borya, box);
            answer.add(new WheelShow.Answer(MARK, "Это Борин сундук", cannot.isEmpty(), cannot, Wheel.HOME_FOLDER));
        }
    }

    private static String cannot(ServerLevel world3, BoryaEntity borya, BlockPos box) {
        HomeMemory.Home home = borya.home().home();
        if (borya.level() != world3 || home == null) {
            return "Дома нет";
        } else if (!BoryaBed.inHome(home, box)) {
            return "Сундук не в доме";
        } else if (!Storage.is(world3, box)) {
            // Ловушка или заперт (LockCode): Боря его не открывает.
            return "Боря его не открывает";
        } else {
            return "";
        }
    }

    public static boolean isChoice(String id) {
        return MARK.equals(id) || UNMARK.equals(id);
    }

    // Выбор проверяется заново, как при открытии колеса: блок могли сломать, дом - смениться.
    public static boolean choice(ServerPlayer player, BoryaEntity borya, BlockPos box, String id) {
        if (box == null || borya.perished()) {
            McFriend.LOGGER.info("Боря: колесо — «{}» уже нельзя: хранилища под прицелом нет", id);
            return false;
        }

        ServerLevel world3 = player.serverLevel();
        boolean mark = MARK.equals(id);
        if (mark && !cannot(world3, borya, box).isEmpty() || mark == StorageMarks.marked(world3, box)) {
            McFriend.LOGGER.info("Боря: колесо — «{}» уже нельзя ({})", id, box.toShortString());
            return false;
        }

        if (!StorageMarks.set(world3, box, mark)) {
            McFriend.LOGGER.info("Боря: колесо — «{}»: отметок в мире слишком много ({})", id, box.toShortString());
            return false;
        }

        McFriend.LOGGER.info("Боря: колесо — {} {} отметил {}", mark ? "Борин сундук" : "сундук не Борин",
            box.toShortString(), player.getName().getString());
        if (mark) {
            borya.bubble().say2("Мой сундук! Своё буду класть сюда.");
        } else {
            borya.bubble().say2("Ладно, не мой так не мой.");
        }

        return true;
    }
}
