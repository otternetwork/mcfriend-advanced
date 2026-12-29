package net.donila.friend;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.WritableLevelData;
import sun.misc.Unsafe;

/** Objects of the game whose constructors need a running server. All fields are empty until a test fills them. */
public final class WithoutConstructor {
    private WithoutConstructor() {
    }

    public static <T> T make(Class<T> type) throws ReflectiveOperationException {
        Field unsafe = Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        return type.cast(((Unsafe)unsafe.get(null)).allocateInstance(type));
    }

    public static void set(Class<?> owner, String name, Object target, Object value)
        throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** A level that knows only the game time and the registries. */
    public static ServerLevel level(long gameTime) throws ReflectiveOperationException {
        Object data = Proxy.newProxyInstance(
            WritableLevelData.class.getClassLoader(), new Class<?>[]{WritableLevelData.class},
            (proxy, method, arguments) -> {
                if (method.getName().equals("getGameTime")) {
                    return gameTime;
                }

                throw new UnsupportedOperationException(method.toString());
            }
        );
        ServerLevel level = make(ServerLevel.class);
        set(Level.class, "levelData", level, data);
        set(Level.class, "registryAccess", level, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        return level;
    }
}
