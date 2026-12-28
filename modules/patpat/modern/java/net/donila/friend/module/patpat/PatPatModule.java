package net.donila.friend.module.patpat;

import java.util.Map;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.face.Trick;
import net.donila.friend.module.FriendModule;
import net.donila.friend.module.FriendModules;
import net.donila.friend.talk.Remark;
import net.donila.friend.task.Buildings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public final class PatPatModule implements FriendModule {
    private static final String ID = "patpat";
    private static final Map<BoryaEntity, Reaction> reactions = new WeakHashMap<>();

    @Override public String id() { return ID; }
    @Override public void serverStarted() { reactions.clear(); }

    public static void patted(BoryaEntity borya, ServerPlayer player) {
        if (!FriendModules.enabled(ID) || borya.level() != player.level()
                || !player.isAlive() || player.isSpectator() || player.distanceTo(borya) > 5
                || !canReact(borya)) return;

        long now = borya.level().getGameTime();
        Reaction reaction = reactions.computeIfAbsent(borya, ignored -> new Reaction());
        if (now < reaction.nextPat) {
            if (FriendModules.option("patpat.grumble", true) && now >= reaction.nextGrumble
                    && !borya.bubble().say() && Remark.say2(borya, McFriend.id("patpat_enough"), null)) {
                reaction.nextGrumble = now + 200;
            }
            return;
        }

        reaction.nextPat = now + 100;
        boolean admired = false;
        if (FriendModules.option("patpat.remarks", true)) {
            reaction.pendingUntil = now + 80;
            admired = admire(borya, reaction);
        }
        // Реплика мурчит сама. Без неё он всё равно радуется каждому поглаживанию, если не обижен.
        if (!admired && !borya.angry() && !borya.poutsOnPrep(player)) purr(borya);
        if (FriendModules.option("patpat.diary", true) && now >= reaction.nextDiary
                && borya.getRandom().nextInt(5) == 0) {
            reaction.nextDiary = now + 24000;
            borya.diary().write(now, "меня погладили", "Меня погладил " + player.getGameProfile().getName(), "", 1, "PatPat");
        }
    }

    @Override
    public void tick(BoryaEntity borya) {
        Reaction reaction = reactions.get(borya);
        if (reaction == null || reaction.pendingUntil == 0) return;
        if (borya.level().getGameTime() >= reaction.pendingUntil || !canReact(borya)) {
            reaction.pendingUntil = 0;
        } else if (borya.tickCount % 5 == 0) {
            admire(borya, reaction);
        }
    }

    private static boolean canReact(BoryaEntity borya) {
        return borya.isAlive() && !borya.perished() && !borya.isInvisible() && !borya.isSleeping()
            && !borya.inFaint() && !borya.fightHimNow() && !borya.runsAwayNow();
    }

    private static boolean admire(BoryaEntity borya, Reaction reaction) {
        if (borya.bubble().say() || !Remark.say2(borya, McFriend.id("patpat_admire"), null)) return false;
        reaction.pendingUntil = 0;
        return true;
    }

    private static void purr(BoryaEntity borya) {
        borya.eyes().antic(Trick.GLAD, 2.5F);
        borya.level().playSound(null, borya, SoundEvents.CAT_PURR, SoundSource.NEUTRAL, Buildings.quiet(borya), 1.0F);
    }

    private static final class Reaction {
        long pendingUntil;
        long nextPat;
        long nextGrumble;
        long nextDiary;
    }
}
