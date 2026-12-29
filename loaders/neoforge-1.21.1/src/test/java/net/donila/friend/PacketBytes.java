package net.donila.friend;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 1.21.1: a packet is written and read by the stream codec in its CODEC field. */
final class PacketBytes {
    static final Class<?> PACKET = CustomPacketPayload.class;

    private PacketBytes() {
    }

    static String id(Object packet) {
        return ((CustomPacketPayload)packet).type().id().toString();
    }

    /** Id in the first argument of Network.s2c and Network.c2s. */
    static String declaredId(Object type) {
        return ((CustomPacketPayload.Type<?>)type).id().toString();
    }

    static byte[] write(Object packet) throws ReflectiveOperationException {
        RegistryFriendlyByteBuf buf = buffer(Unpooled.buffer());
        codec(packet.getClass()).encode(buf, packet);
        byte[] bytes = new byte[buf.readableBytes()];
        buf.readBytes(bytes);
        return bytes;
    }

    /** Reads from the buffer; the caller looks whether anything is left in it. */
    static Object read(Class<?> packet, ByteBuf bytes) throws ReflectiveOperationException {
        return codec(packet).decode(buffer(bytes));
    }

    static ItemStack named(Item item, String name) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    private static RegistryFriendlyByteBuf buffer(ByteBuf bytes) {
        return new RegistryFriendlyByteBuf(bytes, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }

    @SuppressWarnings("unchecked")
    private static StreamCodec<RegistryFriendlyByteBuf, Object> codec(Class<?> packet)
        throws ReflectiveOperationException {
        Field field = packet.getDeclaredField("CODEC");
        field.setAccessible(true);
        return (StreamCodec<RegistryFriendlyByteBuf, Object>)field.get(null);
    }
}
