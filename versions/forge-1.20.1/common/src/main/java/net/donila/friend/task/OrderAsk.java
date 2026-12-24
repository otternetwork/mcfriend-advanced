package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.platform.Network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Окно заказа - серверу: смотрю (присылай состояние; item {@link OrderQueueState#ASKS} - и очередь), закрыл, закажи
 * вещь, закажи добычу, отмени заказ; поставь вещь или добычу в очередь, убери пункт очереди, подвинь его раньше или
 * позже (у пунктов очереди count - номер пункта). Старый сервер новые действия просто не знает и пропускает.
 */
public record OrderAsk(int action, String item, int count) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("order_ask");
    public static final int WATCH = 0;
    public static final int CLOSE = 1;
    public static final int CRAFT = 2;
    public static final int MINE = 3;
    public static final int CANCEL = 4;
    public static final int QUEUE_CRAFT = 5;
    public static final int QUEUE_MINE = 6;
    public static final int QUEUE_REMOVE = 7;
    public static final int QUEUE_EARLIER = 8;
    public static final int QUEUE_LATER = 9;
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
