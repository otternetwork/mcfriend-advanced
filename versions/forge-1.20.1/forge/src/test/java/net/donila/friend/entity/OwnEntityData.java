package net.donila.friend.entity;

import java.lang.reflect.Field;
import net.donila.friend.WithoutConstructor;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;

/** 1.20.1: whether he perished is saved from entity data, which only the constructor makes. */
final class OwnEntityData {
    private OwnEntityData() {
    }

    @SuppressWarnings("unchecked")
    static void fill(BoryaEntity borya) throws ReflectiveOperationException {
        Field perished = BoryaEntity.class.getDeclaredField("FALLEN_STATE");
        perished.setAccessible(true);
        SynchedEntityData data = new SynchedEntityData(borya);
        data.define((EntityDataAccessor<Boolean>)perished.get(null), false);
        WithoutConstructor.set(Entity.class, "entityData", borya, data);
    }

    /** He is saved from the same entity data that clients get. */
    static boolean clientsSeeHimPerished(BoryaEntity borya) {
        return borya.perished();
    }
}
