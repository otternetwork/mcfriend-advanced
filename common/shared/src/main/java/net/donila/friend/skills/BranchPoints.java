package net.donila.friend.skills;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/** Отдельные очки и прокачка веток «Садовничество» и «Животноводство». */
public final class BranchPoints {
    public static final int MAX_POINTS = 5;
    static final long COOLDOWN_TICK = 1200L;

    private BranchPoints() {
    }

    public static boolean own2(String branch) {
        return OpenSkills.GARDEN.equals(branch) || OpenSkills.HERD.equals(branch);
    }

    public static boolean opensBranch(String branch) {
        return switch (branch) {
            case OpenSkills.GARDEN -> OpenSkills.garden();
            case OpenSkills.HERD -> OpenSkills.husbandry();
            default -> false;
        };
    }

    public static int earned(String branch) {
        WorldSkills p = WorldSkills.get();
        int n = switch (branch) {
            case OpenSkills.GARDEN -> p.earnedGarden;
            case OpenSkills.HERD -> p.earnedHerd;
            default -> 0;
        };
        return Math.max(0, Math.min(MAX_POINTS, n));
    }

    public static int points(String branch) {
        if (!own2(branch)) {
            return 0;
        }
        return Math.max(0, earned(branch) - OpenSkills.opensInBranch(branch));
    }

    public static boolean existsWhatTake(String branch) {
        List<String> node = BranchPerks.orderly(branch);
        for (int i = 0; i < node.size(); i++) {
            // The same gap tolerance as the server's buy check: an old world may have a later perk without the one before.
            String item = SkillRules.ancestor(branch, node.get(i));
            if (reachable(branch, node.get(i), item)) {
                return true;
            }
        }
        return false;
    }

    public static boolean existsOnPrepWhatSpend(String branch) {
        return opensBranch(branch) && points(branch) > 0 && existsWhatTake(branch);
    }

    public static boolean reachable(String branch, String id, String item) {
        if (!own2(branch) || OpenSkills.opens(branch, id)) {
            return false;
        }
        return item == null || item.isEmpty() || OpenSkills.opens(branch, item);
    }

    public static synchronized boolean take2(String branch, String id, String item) {
        if (!own2(branch) || points(branch) <= 0 || !reachable(branch, id, item)) {
            return false;
        }
        OpenSkills.opens2(branch, id);
        return true;
    }

    public static synchronized boolean earned2(BoryaEntity who, String branch, int howMany) {
        if (who == null || !(who.level() instanceof ServerLevel world3) || !own2(branch) || howMany <= 0) {
            return false;
        }
        if (!opensBranch(branch)) {
            return false;
        }

        WorldSkills p = WorldSkills.get();
        int was = earned(branch);
        if (was >= MAX_POINTS) {
            return false;
        }

        long now2 = world3.getGameTime();
        long after = OpenSkills.GARDEN.equals(branch) ? p.pointsGardenAfter : p.pointsHerdAfter;
        if (now2 < after) {
            return false;
        }

        int became = Math.min(MAX_POINTS, was + howMany);
        if (OpenSkills.GARDEN.equals(branch)) {
            p.earnedGarden = became;
            p.pointsGardenAfter = now2 + COOLDOWN_TICK;
        } else {
            p.earnedHerd = became;
            p.pointsHerdAfter = now2 + COOLDOWN_TICK;
        }
        p.changed();

        McFriend.LOGGER.info("Боря: новое очко ветки {}, заработано {}, свободно {}", branch, became, points(branch));
        world3.sendParticles(ParticleTypes.HAPPY_VILLAGER, who.getX(), who.getY() + 1.0, who.getZ(), 40, 0.5, 0.9, 0.5, 0.05);
        who.showLevelN();

        String key = OpenSkills.GARDEN.equals(branch) ? "mcfriend.garden.point" : "mcfriend.herd.point";
        String keyChat = key + "_chat";
        for (Player player : world3.players()) {
            if (player.distanceTo(who) <= 32.0) {
                player.displayClientMessage(Component.translatable(key), true);
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.0F);
                player.playNotifySound((SoundEvent)SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.8F, 1.0F);
                player.displayClientMessage(
                    Component.translatable(keyChat, Component.keybind("key.mcfriend.skills")).withStyle(ChatFormatting.GREEN),
                    false
                );
            }
        }
        return true;
    }

    public static synchronized void plusPoints(String branch, int howMany) {
        if (!own2(branch) || howMany <= 0) {
            return;
        }
        WorldSkills p = WorldSkills.get();
        int became = Math.min(MAX_POINTS, earned(branch) + howMany);
        if (OpenSkills.GARDEN.equals(branch)) {
            p.earnedGarden = became;
        } else {
            p.earnedHerd = became;
        }
        p.changed();
    }

    public static synchronized void setDownTier(String branch, int tier) {
        if (!own2(branch)) {
            return;
        }
        // Первый навык открытой ветки бесплатный и остаётся (openFirst).
        int goals2 = Math.max(opensBranch(branch) ? 1 : 0, Math.min(MAX_POINTS, tier));
        OpenSkills.closesBranch(branch);
        List<String> node = BranchPerks.orderly(branch);
        for (int i = 0; i < Math.min(goals2, node.size()); i++) {
            OpenSkills.opens2(branch, node.get(i));
        }
        WorldSkills p = WorldSkills.get();
        int needEarned = Math.max(earned(branch), goals2);
        int pok = Math.max(1, goals2);
        if (OpenSkills.GARDEN.equals(branch)) {
            p.earnedGarden = needEarned;
            p.tierGardenShow = pok;
        } else {
            p.earnedHerd = needEarned;
            p.tierHerdShow = pok;
        }
        p.changed();
    }

    /** Реакции Бори при открытии веток и покупке новых перков садовничества/животноводства. */
    public static void tickReaction(BoryaEntity who) {
        if (who == null || !(who.level() instanceof ServerLevel world3) || !who.isAlive() || who.isSleeping() || who.inFaint()) {
            return;
        }
        WorldSkills p = WorldSkills.get();
        if (OpenSkills.garden() && !p.reactionGardenOpens) {
            p.reactionGardenOpens = true;
            p.changed();
            holiday(who, world3, Lines.GARDEN_OPENS);
            return;
        }
        if (OpenSkills.husbandry() && !p.reactionHerdOpens) {
            p.reactionHerdOpens = true;
            p.changed();
            holiday(who, world3, Lines.HERD_OPENS);
            return;
        }
        int GARDEN = OpenSkills.opensInBranch(OpenSkills.GARDEN);
        if (GARDEN > p.reactionGardenTier) {
            p.reactionGardenTier = GARDEN;
            p.changed();
            holiday(who, world3, Lines.GARDEN_TIER);
            return;
        }
        int HERD = OpenSkills.opensInBranch(OpenSkills.HERD);
        if (HERD > p.reactionHerdTier) {
            p.reactionHerdTier = HERD;
            p.changed();
            holiday(who, world3, Lines.HERD_TIER);
        }
    }

    private static void holiday(BoryaEntity who, ServerLevel world3, ResourceLocation line) {
        world3.sendParticles(ParticleTypes.HAPPY_VILLAGER, who.getX(), who.getY() + 1.0, who.getZ(), 24, 0.45, 0.8, 0.45, 0.04);
        who.showLevelMarker();
        Remark.say2(who, line, null);
    }

    public static synchronized void reset(String branch) {
        if (!own2(branch)) {
            return;
        }
        OpenSkills.closesBranch(branch);
        WorldSkills p = WorldSkills.get();
        if (OpenSkills.GARDEN.equals(branch)) {
            p.earnedGarden = 0;
            p.tierGardenShow = null;
            p.pointsGardenAfter = 0L;
            p.reactionGardenTier = 0;
        } else {
            p.earnedHerd = 0;
            p.tierHerdShow = null;
            p.pointsHerdAfter = 0L;
            p.reactionHerdTier = 0;
        }
        openFirst(p);
        p.changed();
    }

    /**
     * Первый навык грядок и зверей открывается вместе с веткой, бесплатно: он считается заработанным и сразу
     * потраченным очком, поэтому свободных очков столько же, сколько было. Второй раз ничего не меняет. Старым
     * сохранениям с открытой веткой навык выдаёт загрузка; купленный раньше остаётся купленным, очко не возвращается.
     * Блокировку не берёт: OpenSkills вызывает его под своей.
     */
    static void openFirst(WorldSkills p) {
        if (firstMissing(p, BoryaSkills.BED, OpenSkills.GARDEN, BranchPerks.HOE_TREE)) {
            p.earnedGarden = Math.min(MAX_POINTS, Math.max(0, p.earnedGarden) + 1);
            // Боря уже отметит саму ветку, отдельно радоваться бесплатному навыку не нужно.
            p.reactionGardenTier++;
            addOpened(p, OpenSkills.GARDEN, BranchPerks.HOE_TREE);
        }
        if (firstMissing(p, BoryaSkills.BEAST, OpenSkills.HERD, BranchPerks.SEEDS)) {
            p.earnedHerd = Math.min(MAX_POINTS, Math.max(0, p.earnedHerd) + 1);
            p.reactionHerdTier++;
            addOpened(p, OpenSkills.HERD, BranchPerks.SEEDS);
        }
    }

    private static boolean firstMissing(WorldSkills p, String boryaNode, String branch, String first) {
        return p.opens2.contains(OpenSkills.BORYA + "." + boryaNode) && !p.opens2.contains(branch + "." + first);
    }

    private static void addOpened(WorldSkills p, String branch, String first) {
        List<String> opened = new ArrayList<>(p.opens2);
        opened.add(branch + "." + first);
        p.opens2 = List.copyOf(opened);
    }
}
