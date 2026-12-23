package net.donila.friend.item;

import java.util.List;
import net.donila.friend.entity.BringBack;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * Колокольчик Бори: зовёт Борю назад, если он ушёл навсегда или погиб ({@link BringBack}). Тратится, только когда
 * Боря пришёл; иначе остаётся у игрока, а причина пишется ему в чат.
 */
public class BoryaBell extends Item {
    private static final int RETRY_TICKS = 20;

    public BoryaBell(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack held = user.getItemInHand(hand);
        if (world.isClientSide) {
            return InteractionResultHolder.success(held);
        }
        if (!(user instanceof ServerPlayer player)) {
            return InteractionResultHolder.fail(held);
        }

        player.getCooldowns().addCooldown(this, RETRY_TICKS);
        String whyNot = BringBack.bring(player);
        if (!whyNot.isEmpty()) {
            player.sendSystemMessage(Component.literal(whyNot).withStyle(ChatFormatting.YELLOW));
            world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.6F, 0.5F);
            return InteractionResultHolder.fail(held);
        }

        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        return InteractionResultHolder.consume(held);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("item.mcfriend.borya_bell.desc").withStyle(ChatFormatting.GRAY));
    }
}
