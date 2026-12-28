package net.donila.friend.talk;

import java.util.Map;

/**
 * Паузы реплик о других модах, в тиках. Ответ на то, что сделал сам игрок (погладил, показал место), звучит почти
 * каждый раз; замечания о своей работе и о том, что вокруг, - редко.
 */
final class ModPauses {
    private static final long SECOND = 20L;
    private static final long MINUTE = 60 * SECOND;
    private static final Map<String, Long> PAUSES = Map.ofEntries(
        // Игрок что-то сделал и ждёт ответа.
        Map.entry("pingwheel_ack", 3 * SECOND),
        Map.entry("pingwheel_refuse", 3 * SECOND),
        Map.entry("pingwheel_ore", 3 * SECOND),
        Map.entry("pingwheel_enough", 30 * SECOND),
        Map.entry("patpat_admire", 15 * SECOND),
        Map.entry("patpat_enough", MINUTE),
        Map.entry("emotecraft_notice", 15 * SECOND),
        Map.entry("carry_safe", 30 * SECOND),
        Map.entry("tpa_arrived", 30 * SECOND),
        Map.entry("exposure_after", 30 * SECOND),
        Map.entry("exposure_blink", 30 * SECOND),
        Map.entry("exposure_shutter", MINUTE),
        Map.entry("exposure_pose", 2 * MINUTE),
        Map.entry("exposure_displayed", 2 * MINUTE),
        Map.entry("combat_roll_notice", 2 * MINUTE),
        // Предупреждения.
        Map.entry("weather2_tornado", MINUTE),
        Map.entry("weather2_shelter", MINUTE),
        Map.entry("weather2_storm", 5 * MINUTE),
        Map.entry("create_moving", MINUTE),
        Map.entry("securitycraft_trap", MINUTE),
        Map.entry("tan_player_thirst", 3 * MINUTE),
        Map.entry("tan_player_hot", 3 * MINUTE),
        Map.entry("tan_player_cold", 3 * MINUTE),
        // Своя работа, своя еда и то, что вокруг.
        Map.entry("butchercraft_carcass", 3 * MINUTE),
        Map.entry("dynamic_tree_falls", 5 * MINUTE),
        Map.entry("dynamic_tree_blocked", 5 * MINUTE),
        Map.entry("delight_stew", 5 * MINUTE),
        Map.entry("delight_soup", 5 * MINUTE),
        Map.entry("delight_meal", 5 * MINUTE),
        Map.entry("tan_ambient_hot", 10 * MINUTE),
        Map.entry("tan_ambient_cold", 10 * MINUTE),
        Map.entry("delight_tomatoes", 10 * MINUTE),
        Map.entry("delight_tomato_ready", 10 * MINUTE),
        Map.entry("delight_delivered", 10 * MINUTE),
        Map.entry("delight_rice", 10 * MINUTE),
        Map.entry("delight_onion", 10 * MINUTE),
        Map.entry("delight_wild", 10 * MINUTE),
        Map.entry("vinery_grapes", 10 * MINUTE),
        Map.entry("handlight_torch", 10 * MINUTE),
        Map.entry("dynamic_tree_planted", 10 * MINUTE),
        Map.entry("delight_pie", 20 * MINUTE),
        Map.entry("delight_feast", 20 * MINUTE),
        Map.entry("delight_pot", 20 * MINUTE),
        // Вещи уходят в сеть каждые 5 с, пока мешок не разберётся.
        Map.entry("ae2_deposit", 20 * MINUTE),
        Map.entry("rs_deposit", 20 * MINUTE)
    );

    private ModPauses() {
    }

    /** Пауза реплики или 0, если такой здесь нет. */
    static long ticks(String line) {
        return PAUSES.getOrDefault(line, 0L);
    }
}
