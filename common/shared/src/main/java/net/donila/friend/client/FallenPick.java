package net.donila.friend.client;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.LyingBody;
import net.donila.friend.platform.ClientOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Прицел по Боре без сознания: цель - всё нарисованное тело, а не кубик 0,2 у шеи. Только на клиенте. */
@ClientOnly
public final class FallenPick {
    /** Насколько тело выступает за его собственный размер, с запасом. */
    private static final double BODY_SPREAD = 2.0;
    /** Кого поднимают зажатой кнопкой. */
    private static BoryaEntity heldOn;

    private FallenPick() {
    }

    /** Сразу после ванильного выбора цели; {@code reach} - дальность игрока по существам. */
    public static void afterPick(Minecraft client, float partialTick, double reach) {
        if (client.level == null || client.player == null || client.player.isSpectator()
                || client.getCameraEntity() != client.player) {
            heldOn = null;
            return;
        }
        aimAtBody(client, partialTick, reach);
        dropHeldPress(client);
    }

    private static void aimAtBody(Minecraft client, float partialTick, double reach) {
        Vec3 eyes = client.player.getEyePosition(partialTick);
        Vec3 look = client.player.getViewVector(partialTick);
        // Блок или существо ближе тела остаются целью
        double nearest = client.hitResult == null
            ? Double.MAX_VALUE : client.hitResult.getLocation().distanceToSqr(eyes);
        AABB around = new AABB(eyes, eyes.add(look.scale(reach))).inflate(BODY_SPREAD);
        for (BoryaEntity borya : client.level.getEntitiesOfClass(BoryaEntity.class, around, FallenPick::lies)) {
            Direction headTo = borya.getBedOrientation();
            if (headTo == null) {
                continue;
            }
            AABB body = LyingBody.box(borya.getPosition(partialTick), headTo, borya.getEyeHeight(Pose.STANDING));
            Vec3 hit = LyingBody.hit(body, eyes, look, reach);
            if (hit != null && hit.distanceToSqr(eyes) < nearest) {
                nearest = hit.distanceToSqr(eyes);
                client.hitResult = new EntityHitResult(borya, hit);
                client.crosshairPickEntity = borya;
            }
        }
    }

    private static boolean lies(BoryaEntity borya) {
        return borya.perished() && borya.hasPose(Pose.SLEEPING) && borya.isPickable();
    }

    /** Ожил под зажатой кнопкой - это нажатие кончилось: иначе следом сработает предмет в руке. */
    private static void dropHeldPress(Minecraft client) {
        boolean pressed = client.options.keyUse.isDown() && !client.player.isUsingItem();
        if (pressed && heldOn != null && !heldOn.perished()) {
            client.options.keyUse.setDown(false);
            pressed = false;
        }
        heldOn = pressed && client.hitResult instanceof EntityHitResult target
            && target.getEntity() instanceof BoryaEntity borya && borya.perished() ? borya : null;
    }
}
