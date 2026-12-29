package net.donila.friend.task;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.FakePlayers;
import net.donila.friend.talk.Lines;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

// Приветствие на три коротких приседания: любой игрок рядом трижды быстро присел, глядя на Борю, - Боря отвечает
// репликой и сам трижды приседает. Не задача: маршрут и дело не трогает, только когда ему нечего делать.
// Пауза - у реплики (Said, SNEAK_HELLO), общая на всех игроков.
// По мотивам Serj-Kir/mcfriend-remake task/SneakGreeting (реплики idle_shift_hello); там - только хозяину.
public final class SneakGreeting {
    static final double RANGE = 6.0;
    static final int TAPS = 3;
    // Все три приседания - за 2 с; дольше 12 тиков внизу - держит Shift, а не приседает.
    static final int WINDOW = 40;
    static final int LONGEST_PRESS = 12;
    static final int PULSE = 5;
    static final int ANSWER = TAPS * PULSE * 2;
    private final Map<UUID, SneakGreeting.Taps> players = new HashMap<>();
    private int answered = ANSWER;
    private boolean ownsCrouch;

    public void tick(BoryaEntity who) {
        if (who.level().isClientSide) {
            return;
        }

        if (this.answered < ANSWER) {
            this.answer(who);
        }

        List<Player> near = who.level().getEntitiesOfClass(Player.class, who.getBoundingBox().inflate(RANGE),
            player -> player.isAlive() && !player.isSpectator() && !FakePlayers.fake(player));
        Set<UUID> present = new HashSet<>();
        boolean ready = this.answered >= ANSWER && free(who) && who.getPose() == Pose.STANDING && !who.bubble().say()
            && who.said().may(Lines.SNEAK_HELLO, who.level().getGameTime());
        Player greeter = null;

        for (Player player : near) {
            present.add(player.getUUID());
            SneakGreeting.Taps taps = this.players.computeIfAbsent(player.getUUID(), id -> new SneakGreeting.Taps());
            // Нажатие Shift видим всегда: иначе зажатый заранее Shift сошёл бы за приседание.
            boolean sneaking = player.isShiftKeyDown();
            boolean wasSneaking = taps.sneaking;
            taps.sneaking = sneaking;
            if (taps.window > 0 && --taps.window == 0) {
                taps.clear();
            }

            if (!ready || who.poutsOnPrep(player) || !Watched.lookOnPrep(player, who) || !Sights.saw22(who, player)) {
                taps.clear();
            } else if (sneaking) {
                if (!wasSneaking) {
                    if (taps.window == 0) {
                        taps.window = WINDOW;
                        taps.count = 0;
                    }

                    taps.down = 1;
                } else if (taps.down > 0 && ++taps.down > LONGEST_PRESS) {
                    taps.clear();
                }
            } else if (wasSneaking && taps.down > 0 && taps.window > 0) {
                taps.down = 0;
                if (++taps.count >= TAPS) {
                    taps.clear();
                    if (greeter == null) {
                        greeter = player;
                    }
                }
            }
        }

        this.players.keySet().retainAll(present);
        if (greeter != null && who.answer2(Lines.SNEAK_HELLO, greeter)) {
            McFriend.LOGGER.info("Боря: {} трижды присел, глядя на меня — здороваюсь", greeter.getName().getString());
            this.answered = 0;
            this.crouch(who, true);
        }
    }

    // Отвечает тем же: три приседания по PULSE тиков. Занялся чем-то, лёг или поплыл - бросает.
    private void answer(BoryaEntity who) {
        if (!free(who) || who.getPose() != Pose.STANDING && who.getPose() != Pose.CROUCHING) {
            this.stop(who);
            return;
        }

        if (++this.answered >= ANSWER) {
            this.stop(who);
        } else {
            this.crouch(who, this.answered / PULSE % 2 == 0);
        }
    }

    // Ему нечего делать, стоит на месте и ничто не тревожит.
    static boolean free(BoryaEntity who) {
        Task current = who.tasks().current();
        boolean idle = current == null || current instanceof NothingToDo || current instanceof HomeIdle || who.tasks().standsBehindByYou(who);
        return idle
            && who.isAlive()
            && who.onGround()
            && !who.isPassenger()
            && who.getDeltaMovement().horizontalDistanceSqr() < 0.0025
            && !who.isSleeping()
            && !who.inFaint()
            && !who.ordered()
            && !who.runsAwayNow()
            && !who.angry()
            && !who.enemy().alert()
            && !who.isInWater()
            && !who.isInLava()
            && !who.onClimbable()
            && !who.isUsingItem()
            && !who.isOnFire();
    }

    private void crouch(BoryaEntity who, boolean down) {
        if (down) {
            if (!this.ownsCrouch && who.getPose() == Pose.STANDING) {
                who.crouch(true);
                this.ownsCrouch = true;
            }
        } else if (this.ownsCrouch) {
            who.crouch(false);
            this.ownsCrouch = false;
        }
    }

    private void stop(BoryaEntity who) {
        this.crouch(who, false);
        this.answered = ANSWER;
    }

    private static final class Taps {
        boolean sneaking;
        int down;
        int count;
        int window;

        void clear() {
            this.down = 0;
            this.count = 0;
            this.window = 0;
        }
    }
}
