// По мотивам Borya Plus (https://github.com/andrermakov2013-ctrl/Borya-plus), с разрешения автора.
package net.donila.friend.task;

import java.util.ArrayList;
import java.util.List;
import net.donila.friend.McFriend;
import net.donila.friend.platform.Network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Очередь заказов Бори - окну заказа, по порядку: номер пункта, что (craft или mine), вещь, сколько и кто попросил;
 * most - сколько пунктов влезает. Сервер шлёт её только окну, которое о ней знает (OrderAsk.WATCH с {@link #ASKS}):
 * старый клиент этого сообщения не понимает.
 *
 * <p>По мотивам Borya Plus {@code network/BoryaTabletStatePayload} (список поручений для планшета).
 */
public record OrderQueueState(int most, List<Entry> items) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("order_queue");
    public static final String ASKS = "queue";
    static final int MOST_SENT = 16;

    public record Entry(int number, String kind, String item, int count, String asker) {
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(this.most);
        int sent = Math.min(MOST_SENT, this.items.size());
        buf.writeVarInt(sent);
        for (int i = 0; i < sent; i++) {
            Entry entry = this.items.get(i);
            buf.writeVarInt(entry.number());
            buf.writeUtf(entry.kind());
            buf.writeUtf(entry.item(), OrderAsk.ID_LENGTH);
            buf.writeVarInt(entry.count());
            buf.writeUtf(entry.asker());
        }
    }

    public static OrderQueueState read(FriendlyByteBuf buf) {
        int most = buf.readVarInt();
        int size = Math.min(MOST_SENT, buf.readVarInt());
        List<Entry> items = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            items.add(new Entry(buf.readVarInt(), buf.readUtf(), buf.readUtf(OrderAsk.ID_LENGTH), buf.readVarInt(), buf.readUtf()));
        }

        return new OrderQueueState(most, items);
    }
}
