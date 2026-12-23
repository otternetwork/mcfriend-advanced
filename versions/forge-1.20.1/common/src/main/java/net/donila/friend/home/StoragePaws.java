package net.donila.friend.home;


import net.donila.friend.platform.Network;
import net.donila.friend.McFriend;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

// Борины хранилища рядом с игроком (StorageMarks) - клиент рисует на них лапку. dimension - мир, к которому они
// относятся: пакет мог прийти, пока игрок переходит в другой.
public record StoragePaws(ResourceLocation dimension, long[] marks) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("storage_paws");
    private static final int MOST = StorageMarks.MOST;

    public ResourceLocation id() {
        return ID;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(this.dimension);
        buf.writeLongArray(this.marks);
    }

    public static StoragePaws read(FriendlyByteBuf buf) {
        ResourceLocation dimension = buf.readResourceLocation();
        return new StoragePaws(dimension, buf.readLongArray(null, MOST));
    }
}
