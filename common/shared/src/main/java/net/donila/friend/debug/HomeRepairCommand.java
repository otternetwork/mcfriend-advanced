package net.donila.friend.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.platform.Platform;
import net.donila.friend.task.HomeRepair;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Server-only hooks for the GitHub Actions home-repair scenarios. */
public final class HomeRepairCommand {
    private HomeRepairCommand() {
    }

    public static void register() {
        if (!Boolean.getBoolean("mcfriend.repairAcceptance")) return;
        Platform.get().events().registerCommands((dispatcher, registry, environment) -> dispatcher.register(
            Commands.literal("mcfriend_repair").requires(source -> source.hasPermission(2))
                .then(Commands.literal("snapshot").executes(c -> run(c.getSource(), HomeRepairCommand::snapshot)))
                .then(Commands.literal("scan").executes(c -> run(c.getSource(), HomeRepairCommand::scan)))
                .then(Commands.literal("accept").executes(c -> run(c.getSource(), HomeRepairCommand::accept)))
                .then(Commands.literal("pause").executes(c -> run(c.getSource(), HomeRepairCommand::pause)))
                .then(Commands.literal("resume").executes(c -> run(c.getSource(), HomeRepairCommand::resume)))
                .then(Commands.literal("status").executes(c -> run(c.getSource(), HomeRepairCommand::status)))
                .then(Commands.literal("give")
                    .then(Commands.argument("item", StringArgumentType.word())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                            .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "item"),
                                IntegerArgumentType.getInteger(c, "count"))))))
        ));
    }

    private static int run(CommandSourceStack source, Action action) {
        BoryaEntity borya = borya(source);
        if (borya == null) {
            fail(source, "CI_REPAIR_NO_BORYA");
            return 0;
        }
        return action.run(source, borya, borya.homeRepair());
    }

    private static int snapshot(CommandSourceStack source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.captureCi(borya);
        say(source, ok ? "CI_REPAIR_SNAPSHOT" : "CI_REPAIR_SNAPSHOT_FAIL");
        return ok ? 1 : 0;
    }

    private static int scan(CommandSourceStack source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.prepareCi(borya, source.getEntity() instanceof ServerPlayer player ? player : null);
        say(source, ok ? "CI_REPAIR_SCAN " + repair.status() : "CI_REPAIR_SCAN_EMPTY");
        return ok ? 1 : 0;
    }

    private static int accept(CommandSourceStack source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.acceptCi(borya);
        say(source, ok ? "CI_REPAIR_ACCEPT " + repair.status() : "CI_REPAIR_ACCEPT_FAIL");
        return ok ? 1 : 0;
    }

    private static int pause(CommandSourceStack source, BoryaEntity borya, HomeRepair repair) {
        repair.pauseCi();
        say(source, "CI_REPAIR_PAUSE " + repair.status());
        return 1;
    }

    private static int resume(CommandSourceStack source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.resumeCi(borya);
        say(source, ok ? "CI_REPAIR_RESUME " + repair.status() : "CI_REPAIR_RESUME_FAIL");
        return ok ? 1 : 0;
    }

    private static int status(CommandSourceStack source, BoryaEntity borya, HomeRepair repair) {
        say(source, "CI_REPAIR_STATUS " + repair.status());
        return 1;
    }

    private static int give(CommandSourceStack source, String itemId, int count) {
        BoryaEntity borya = borya(source);
        if (borya == null) {
            fail(source, "CI_REPAIR_NO_BORYA");
            return 0;
        }
        ResourceLocation key = ResourceLocation.tryParse(itemId.contains(":") ? itemId : "minecraft:" + itemId);
        Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
        if (item == Items.AIR) {
            fail(source, "CI_REPAIR_BAD_ITEM");
            return 0;
        }
        ItemStack stack = new ItemStack(item, count);
        if (borya.bag() instanceof BoryaSack sack) sack.addItem(stack);
        else borya.bag().setItem(0, stack);
        say(source, "CI_REPAIR_GIVE " + itemId + " " + count);
        return 1;
    }

    private static void say(CommandSourceStack source, String text) {
        McFriend.LOGGER.info(text);
        source.sendSuccess(() -> Component.literal(text), false);
    }

    private static void fail(CommandSourceStack source, String text) {
        McFriend.LOGGER.info(text);
        source.sendFailure(Component.literal(text));
    }

    private static BoryaEntity borya(CommandSourceStack source) {
        ServerLevel world = source.getLevel();
        return world.getEntities(ModEntities.BORYA, entity -> entity.isAlive()).stream().findFirst().orElse(null);
    }

    @FunctionalInterface
    private interface Action {
        int run(CommandSourceStack source, BoryaEntity borya, HomeRepair repair);
    }
}
