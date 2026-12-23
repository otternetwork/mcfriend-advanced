package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Окно заказа - серверу: смотрю (присылай состояние), закрыл, закажи вещь, закажи добычу, отмени заказ. MINE в 1.21.1
 * сервер пока отклоняет: заказа добычи здесь ещё нет.
 */
public record OrderAsk(int action, String item, int count) implements CustomPacketPayload {
    public static final Type<OrderAsk> TYPE = new Type<>(McFriend.id("order_ask"));
    public static final StreamCodec<FriendlyByteBuf, OrderAsk> CODEC = CustomPacketPayload.codec(OrderAsk::write, OrderAsk::read);
    public static final int WATCH = 0;
    public static final int CLOSE = 1;
    public static final int CRAFT = 2;
    public static final int MINE = 3;
    public static final int CANCEL = 4;
    static final int ID_LENGTH = 256;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.action);
        buf.writeUtf(this.item, ID_LENGTH);
        buf.writeVarInt(this.count);
    }

    private static OrderAsk read(FriendlyByteBuf buf) {
        return new OrderAsk(buf.readVarInt(), buf.readUtf(ID_LENGTH), buf.readVarInt());
    }
}
