package net.donila.friend.home;

import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Where Borya's home is in the overworld, for the client's map (JourneyMap). {@code where} is null when there is no
 * home, or Borya is not in the overworld.
 */
public record HomeOnMap(BlockPos where) implements CustomPacketPayload {
    public static final Type<HomeOnMap> TYPE = new Type<>(McFriend.id("home_on_map"));
    public static final StreamCodec<FriendlyByteBuf, HomeOnMap> CODEC = CustomPacketPayload.codec(HomeOnMap::write, HomeOnMap::read);
    public static final HomeOnMap NONE = new HomeOnMap(null);

    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeBoolean(this.where != null);
        if (this.where != null) {
            buf.writeBlockPos(this.where);
        }
    }

    private static HomeOnMap read(FriendlyByteBuf buf) {
        return buf.readBoolean() ? new HomeOnMap(buf.readBlockPos()) : NONE;
    }
}
