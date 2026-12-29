package net.donila.friend;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import net.donila.friend.platform.Network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 1.20.1: a packet writes itself; it is read by its TYPE field or by its static method that takes a buffer. */
final class PacketBytes {
    static final Class<?> PACKET = Network.Payload.class;

    private PacketBytes() {
    }

    static String id(Object packet) {
        return ((Network.Payload)packet).id().toString();
    }

    /** Id in the first argument of Network.s2c and Network.c2s. */
    static String declaredId(Object type) {
        return ((Network.Type<?>)type).id().toString();
    }

    static byte[] write(Object packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        ((Network.Payload)packet).write(buf);
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        return bytes;
    }

    /** Reads from the buffer; the caller looks whether anything is left in it. */
    static Object read(Class<?> packet, ByteBuf bytes) throws ReflectiveOperationException {
        FriendlyByteBuf buf = new FriendlyByteBuf(bytes);
        for (Field field : packet.getDeclaredFields()) {
            if (field.getType() == Network.Type.class) {
                field.setAccessible(true);
                return ((Network.Type<?>)field.get(null)).reader().read(buf);
            }
        }

        return reader(packet).invoke(null, buf);
    }

    static ItemStack named(Item item, String name) {
        return new ItemStack(item).setHoverName(Component.literal(name));
    }

    private static Method reader(Class<?> packet) throws NoSuchMethodException {
        List<Method> readers = Arrays.stream(packet.getDeclaredMethods())
            .filter(method -> Modifier.isStatic(method.getModifiers()) && !method.isSynthetic())
            .filter(method -> method.getReturnType() == packet)
            .filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[]{FriendlyByteBuf.class}))
            .toList();
        if (readers.size() != 1) {
            throw new NoSuchMethodException(packet.getName() + ": one reading method expected, found " + readers);
        }

        return readers.get(0);
    }
}
