package net.donila.friend.talk;

import net.donila.friend.McFriend;
import net.donila.friend.platform.Network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public record ChatReply(String speaker, String text) implements Network.Payload {
    public static final ResourceLocation ID = McFriend.id("chat_reply");

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeUtf(speaker, 256);
        buffer.writeUtf(text, 1024);
    }

    public static ChatReply read(FriendlyByteBuf buffer) {
        return new ChatReply(buffer.readUtf(256), buffer.readUtf(1024));
    }
}
