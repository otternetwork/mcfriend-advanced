package net.donila.friend.entity;

import java.lang.reflect.Constructor;
import net.donila.friend.WithoutConstructor;
import net.donila.friend.talk.Bubble;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;

/** 1.21.1: loading tells clients through the synced speech bubble whether he perished. */
final class OwnEntityData {
    private OwnEntityData() {
    }

    /** The builder of SynchedEntityData wants every value of the entity, so its constructor gets the only one used. */
    static void fill(BoryaEntity borya) throws ReflectiveOperationException {
        EntityDataAccessor<CompoundTag> says = BoryaOwnSaveTest.says();
        SynchedEntityData.DataItem<?>[] items = new SynchedEntityData.DataItem<?>[says.id() + 1];
        items[says.id()] = new SynchedEntityData.DataItem<>(says, Bubble.began());
        Constructor<SynchedEntityData> data = SynchedEntityData.class.getDeclaredConstructor(
            SyncedDataHolder.class, SynchedEntityData.DataItem[].class
        );
        data.setAccessible(true);
        WithoutConstructor.set(Entity.class, "entityData", borya, data.newInstance(borya, items));
    }

    static boolean clientsSeeHimPerished(BoryaEntity borya) throws ReflectiveOperationException {
        return Bubble.fallen(borya.getEntityData().get(BoryaOwnSaveTest.says()));
    }
}
