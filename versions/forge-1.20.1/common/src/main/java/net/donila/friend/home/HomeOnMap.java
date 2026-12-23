package net.donila.friend.home;

import net.donila.friend.McFriend;
import net.donila.friend.platform.Network;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Where Borya's home is in the overworld, for the client's map (JourneyMap). {@code where} is null when there is no
 * home, or Borya is not in the overworld. Only 1.20.1.
 */
public record HomeOnMap(BlockPos where) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("home_on_map");
    public static final HomeOnMap NONE = new HomeOnMap(null);

    public ResourceLocation id() {
        return ID;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(this.where != null);
        if (this.where != null) {
            buf.writeBlockPos(this.where);
        }
    }

    public static HomeOnMap read(FriendlyByteBuf buf) {
        return buf.readBoolean() ? new HomeOnMap(buf.readBlockPos()) : NONE;
    }
}
