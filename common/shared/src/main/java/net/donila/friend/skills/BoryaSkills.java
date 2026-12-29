package net.donila.friend.skills;

/** Идентификаторы новых узлов в основной ветке «Боря». */
public final class BoryaSkills {
    public static final String BAG_II = "bag_2";
    public static final String BAG_III = "bag_3";
    public static final String BUILD_UNLOCK = "build_unlock";
    public static final String BUILD_I = "build_fence";
    public static final String BUILD_II = "build_wall";

    public static final String TACZ_SINGLE = "tacz_single";
    public static final String TACZ_RELOAD = "tacz_reload";
    public static final String TACZ_SEQUENCE = "tacz_sequence";

    private static final String[] HOME = {BAG_II, BAG_III, BUILD_I, BUILD_II, TACZ_SINGLE, TACZ_RELOAD, TACZ_SEQUENCE, BUILD_UNLOCK};

    static int homeSkillCount() {
        return HOME.length;
    }

    static String homeSkill(int index) {
        return index >= 0 && index < HOME.length ? HOME[index] : null;
    }

    public static int homeSkillIndex(String id) {
        for (int i = 0; i < HOME.length; i++) {
            if (HOME[i].equals(id)) return i;
        }
        return -1;
    }

    public static int bagSlots() {
        if (learned(BAG_III)) return 27;
        return learned(BAG_II) ? 18 : 9;
    }

    public static boolean learned(String id) {
        return OpenSkills.opens("borya", id);
    }

    public static final String BED = "грядка";
    public static final String BEAST = "звери";

    public static final String FIRST_AID = "first_aid";
    public static final String RETURN_ITEMS = "return_items";

    // Вторая страница ветки «Боря» (Branches.BORYA_MORE). Покупаются за очки Бори, как «и1» или «бой».
    public static final String THICK_FUR = "thick_fur";
    public static final String GENEROUS = "generous";
    public static final String FISHING = "fishing";
    /** Только после {@link #FISHING}: проверка в {@link BoryaProgress#reachable}. */
    public static final String RICH_CATCH = "rich_catch";
    public static final String GO_TO_BLOCK = "go_to_block";
    public static final String SLEEP_GUARD = "sleep_guard";
    public static final String HOUSE_WALK = "house_walk";

    /** Толстая шерсть: Боря получает меньше урона. */
    public static boolean thickFur() {
        return learned(THICK_FUR);
    }

    /** Щедрый: фразы про подаренные цветы вдвое чаще (Flowers.pause). */
    public static boolean generous() {
        return learned(GENEROUS);
    }

    /** Рыбалка: Боря ловит рыбу у воды. */
    public static boolean fishing() {
        return learned(FISHING);
    }

    /** Богатый улов: за один вылов две рыбы. Без рыбалки не действует. */
    public static boolean richCatch() {
        return learned(FISHING) && learned(RICH_CATCH);
    }

    /** «Иди к этому блоку» в колесе. */
    public static boolean goToBlock() {
        return learned(GO_TO_BLOCK);
    }

    /** Охрана сна: Боря разгоняет мобов, из-за которых игрокам нельзя лечь спать. */
    public static boolean sleepGuard() {
        return learned(SLEEP_GUARD);
    }

    /** Обход дома: раз в день Боря осматривает дом и предлагает поправить одно (task/HouseWalk). */
    public static boolean houseWalk() {
        return learned(HOUSE_WALK);
    }

    public static int bit(String id) {
        return switch (id) {
            case FIRST_AID -> 1;
            case RETURN_ITEMS -> 2;
            default -> 0;
        };
    }

    public static String fromBit(int bit) {
        return switch (bit) {
            case 1 -> FIRST_AID;
            case 2 -> RETURN_ITEMS;
            default -> null;
        };
    }

    private BoryaSkills() {
    }
}
