package net.donila.friend.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.platform.Platform;
import net.donila.friend.task.HomeRepair;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Identifier;
import net.minecraft.util.registry.Registry;

/** Server-only hooks for the GitHub Actions home-repair scenarios. */
public final class HomeRepairCommand {
    private HomeRepairCommand() {
    }

    public static void register() {
        if (!Boolean.getBoolean("mcfriend.repairAcceptance")) return;
        Platform.get().events().registerCommands((dispatcher, dedicated, integrated) -> dispatcher.register(
            CommandManager.literal("mcfriend_repair").requires(source -> source.hasPermissionLevel(2))
                .then(CommandManager.literal("snapshot").executes(c -> run(c.getSource(), HomeRepairCommand::snapshot)))
                .then(CommandManager.literal("scan").executes(c -> run(c.getSource(), HomeRepairCommand::scan)))
                .then(CommandManager.literal("accept").executes(c -> run(c.getSource(), HomeRepairCommand::accept)))
                .then(CommandManager.literal("pause").executes(c -> run(c.getSource(), HomeRepairCommand::pause)))
                .then(CommandManager.literal("resume").executes(c -> run(c.getSource(), HomeRepairCommand::resume)))
                .then(CommandManager.literal("status").executes(c -> run(c.getSource(), HomeRepairCommand::status)))
                .then(CommandManager.literal("give")
                    .then(CommandManager.argument("item", StringArgumentType.word())
                        .then(CommandManager.argument("count", IntegerArgumentType.integer(1, 64))
                            .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "item"),
                                IntegerArgumentType.getInteger(c, "count"))))))
        ));
    }

    private static int run(ServerCommandSource source, Action action) {
        BoryaEntity borya = borya(source);
        if (borya == null) {
            fail(source, "CI_REPAIR_NO_BORYA");
            return 0;
        }
        return action.run(source, borya, borya.homeRepair());
    }

    private static int snapshot(ServerCommandSource source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.captureCi(borya);
        say(source, ok ? "CI_REPAIR_SNAPSHOT" : "CI_REPAIR_SNAPSHOT_FAIL");
        return ok ? 1 : 0;
    }

    private static int scan(ServerCommandSource source, BoryaEntity borya, HomeRepair repair) {
        ServerPlayerEntity player = source.getEntity() instanceof ServerPlayerEntity ? (ServerPlayerEntity) source.getEntity() : null;
        boolean ok = repair.prepareCi(borya, player);
        say(source, ok ? "CI_REPAIR_SCAN " + repair.status() : "CI_REPAIR_SCAN_EMPTY");
        return ok ? 1 : 0;
    }

    private static int accept(ServerCommandSource source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.acceptCi(borya);
        say(source, ok ? "CI_REPAIR_ACCEPT " + repair.status() : "CI_REPAIR_ACCEPT_FAIL");
        return ok ? 1 : 0;
    }

    private static int pause(ServerCommandSource source, BoryaEntity borya, HomeRepair repair) {
        repair.pauseCi();
        say(source, "CI_REPAIR_PAUSE " + repair.status());
        return 1;
    }

    private static int resume(ServerCommandSource source, BoryaEntity borya, HomeRepair repair) {
        boolean ok = repair.resumeCi(borya);
        say(source, ok ? "CI_REPAIR_RESUME " + repair.status() : "CI_REPAIR_RESUME_FAIL");
        return ok ? 1 : 0;
    }

    private static int status(ServerCommandSource source, BoryaEntity borya, HomeRepair repair) {
        say(source, "CI_REPAIR_STATUS " + repair.status());
        return 1;
    }

    private static int give(ServerCommandSource source, String itemId, int count) {
        BoryaEntity borya = borya(source);
        if (borya == null) {
            fail(source, "CI_REPAIR_NO_BORYA");
            return 0;
        }
        Identifier key = Identifier.tryParse(itemId.contains(":") ? itemId : "minecraft:" + itemId);
        Item item = key == null ? Items.AIR : Registry.ITEM.get(key);
        if (item == Items.AIR) {
            fail(source, "CI_REPAIR_BAD_ITEM");
            return 0;
        }
        ItemStack stack = new ItemStack(item, count);
        if (borya.bag() instanceof BoryaSack) ((BoryaSack) borya.bag()).addStack(stack);
        say(source, "CI_REPAIR_GIVE " + itemId + " " + count);
        return 1;
    }

    private static void say(ServerCommandSource source, String text) {
        McFriend.LOGGER.info(text);
        source.sendFeedback(new LiteralText(text), false);
    }

    private static void fail(ServerCommandSource source, String text) {
        McFriend.LOGGER.info(text);
        source.sendError(new LiteralText(text));
    }

    private static BoryaEntity borya(ServerCommandSource source) {
        ServerWorld world = source.getWorld();
        return (BoryaEntity) world.getEntitiesByType(ModEntities.BORYA, entity -> entity.isAlive()).stream().findFirst().orElse(null);
    }

    @FunctionalInterface
    private interface Action {
        int run(ServerCommandSource source, BoryaEntity borya, HomeRepair repair);
    }
}
