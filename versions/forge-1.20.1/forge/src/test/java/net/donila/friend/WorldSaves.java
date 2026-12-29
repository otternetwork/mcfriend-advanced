package net.donila.friend;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** 1.20.1: loading and saving take only the tag. */
final class WorldSaves {
    private WorldSaves() {
    }

    /** By the static loading method that the class gives to the game; it may be private. */
    static SavedData load(Class<? extends SavedData> type, CompoundTag saved) throws ReflectiveOperationException {
        Class<?>[] tagOnly = {CompoundTag.class};
        List<Method> loaders = Arrays.stream(type.getDeclaredMethods())
            .filter(method -> Modifier.isStatic(method.getModifiers()) && !method.isSynthetic())
            .filter(method -> method.getReturnType() == type)
            .filter(method -> Arrays.equals(method.getParameterTypes(), tagOnly))
            .toList();
        if (loaders.size() != 1) {
            throw new NoSuchMethodException(type.getName() + ": one loading method expected, found " + loaders);
        }

        Method loader = loaders.get(0);
        loader.setAccessible(true);
        return (SavedData)loader.invoke(null, saved);
    }

    static CompoundTag save(SavedData data) {
        return data.save(new CompoundTag());
    }
}
