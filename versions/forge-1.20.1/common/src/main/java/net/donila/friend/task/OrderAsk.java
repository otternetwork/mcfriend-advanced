package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.platform.Network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Окно заказа - серверу: смотрю (присылай состояние), закрыл, закажи вещь, закажи добычу, отмени заказ. */
public record OrderAsk(int action, String item, int count) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("order_ask");
    public static final int WATCH = 0;
    public static final int CLOSE = 1;
    public static final int CRAFT = 2;
    public static final int MINE = 3;
    public static final int CANCEL = 4;
    static final int ID_LENGTH = 256;

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.action);
        buf.writeUtf(this.item, ID_LENGTH);
        buf.writeVarInt(this.count);
    }

    public static OrderAsk read(FriendlyByteBuf buf) {
        return new OrderAsk(buf.readVarInt(), buf.readUtf(ID_LENGTH), buf.readVarInt());
    }
}
