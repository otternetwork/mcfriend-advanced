package net.donila.friend.task;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.module.ToughAsNailsAccess;
import net.minecraft.world.entity.player.Player;

public final class ToughAsNails implements FriendModule {
    private static final String ID = "toughasnails";
    private static final long REMINDER = 20 * 90L;
    private final ToughAsNailsAccess api = new ToughAsNailsAccess();
    private final Map<BoryaEntity, Map<UUID, Long>> recent = new WeakHashMap<>();

    public static void register() {
        FriendModules.register(ID, ID, ToughAsNails::new);
    }

    @Override public String id() { return ID; }

    @Override
    public void serverStarted() {
        recent.clear();
        api.bind(true);
    }

    @Override
    public void tick(BoryaEntity who) {
        if (who.tickCount % 40 != 0 || !who.isAlive() || who.perished() || who.isSleeping()
                || who.inFaint() || who.bubble().say() || who.enemy().alert()) return;

        long now = who.level().getGameTime();
        Map<UUID, Long> reminders = recent.computeIfAbsent(who, ignored -> new HashMap<>());
        reminders.values().removeIf(until -> until <= now);

        // Ближайший из тех, кому подсказка нужна: творческий или уже предупреждённый рядом не заслоняет остальных.
        List<Player> nearby = new ArrayList<>();
        for (Player player : who.level().players()) {
            if (!player.isSpectator() && player.isAlive() && !player.isCreative() && player.distanceToSqr(who) <= 64.0
                    && !reminders.containsKey(player.getUUID()) && !who.refusesHelp(player)) {
                nearby.add(player);
            }
        }
        nearby.sort(Comparator.comparingDouble(player -> player.distanceToSqr(who)));
        for (Player player : nearby) {
            String line = api.temperature(player, who.level(), who.blockPosition());
            if ((line.isEmpty() || line.startsWith("tan_ambient_")) && api.thirsty(player)) line = "tan_player_thirst";
            if (line.isEmpty()) continue;
            // Эту подсказку он недавно говорил - посмотрим, не нужна ли следующему игроку другая.
            if (!who.answer2(McFriend.id(line), player)) continue;
            reminders.put(player.getUUID(), now + REMINDER);
            return;
        }
    }
}
