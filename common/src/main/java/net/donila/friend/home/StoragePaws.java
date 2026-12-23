package net.donila.friend.home;

import net.donila.friend.McFriend;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// Борины хранилища рядом с игроком (StorageMarks) - клиент рисует на них лапку. dimension - мир, к которому они
// относятся: пакет мог прийти, пока игрок переходит в другой.
public record StoragePaws(ResourceLocation dimension, long[] marks) implements CustomPacketPayload {
    public static final Type<StoragePaws> TYPE = new Type<>(McFriend.id("storage_paws"));
    public static final StreamCodec<FriendlyByteBuf, StoragePaws> CODEC = CustomPacketPayload.codec(StoragePaws::write, StoragePaws::read);
    private static final int MOST = StorageMarks.MOST;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeLongArray(this.marks);
    }

    private static StoragePaws read(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        return new StoragePaws(dimension, buf.readLongArray(null, MOST));
    }
}
