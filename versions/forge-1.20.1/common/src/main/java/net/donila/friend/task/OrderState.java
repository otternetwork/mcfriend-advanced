package net.donila.friend.task;

import net.donila.friend.McFriend;
import net.donila.friend.platform.Network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * Состояние заказов Бори - окну заказа. open - открыть окно (выбор в колесе), mode - вкладка (0 - сделать вещь,
 * 1 - добыть блок). why/mineWhy - почему сейчас нельзя заказать (серая кнопка, по-русски, клиент переводит), refusal
 * - чем сервер ответил на последнюю попытку. kind - что идёт: "", "craft" или "mine"; item/count/made/delivered -
 * что, сколько надо, сделано (добыто), отдано; phase - чем занят (по-русски); waitItem/waitCount - чего ждёт.
 */
public record OrderState(
    boolean open,
    int mode,
    String why,
    String mineWhy,
    String refusal,
    String kind,
    String item,
    int count,
    int made,
    int delivered,
    String phase,
    String waitItem,
    int waitCount,
    String asker
) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("order_state");
    public static final String CRAFT = "craft";
    public static final String MINE = "mine";

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(this.open);
        buf.writeVarInt(this.mode);
        buf.writeUtf(this.why);
        buf.writeUtf(this.mineWhy);
        buf.writeUtf(this.refusal);
        buf.writeUtf(this.kind);
        buf.writeUtf(this.item);
        buf.writeVarInt(this.count);
        buf.writeVarInt(this.made);
        buf.writeVarInt(this.delivered);
        buf.writeUtf(this.phase);
        buf.writeUtf(this.waitItem);
        buf.writeVarInt(this.waitCount);
        buf.writeUtf(this.asker);
    }

    public static OrderState read(FriendlyByteBuf buf) {
        return new OrderState(
            buf.readBoolean(),
            buf.readVarInt(),
            buf.readUtf(),
            buf.readUtf(),
            buf.readUtf(),
            buf.readUtf(),
            buf.readUtf(),
            buf.readVarInt(),
            buf.readVarInt(),
            buf.readVarInt(),
            buf.readUtf(),
            buf.readUtf(),
            buf.readVarInt(),
            buf.readUtf()
        );
    }
}
