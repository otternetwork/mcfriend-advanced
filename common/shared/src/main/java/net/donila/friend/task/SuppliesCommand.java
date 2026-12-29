// По мотивам Borya Plus (https://github.com/andrermakov2013-ctrl/Borya-plus), с разрешения автора.
package net.donila.friend.task;

import static net.donila.friend.talk.PlayerLanguage.tr;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Locale;
import java.util.Map;
import net.donila.friend.debug.BoryaCommand;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.platform.Platform;
import net.donila.friend.skills.WorldSkills;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /borya supplies} - запасы Бори по категориям против минимумов ({@link Supplies}); {@code /borya supplies
 * <категория> <сколько>} - новый минимум, 0 - не следить. Боря один на всех, поэтому минимумы общие и менять их
 * может любой игрок.
 */
final class SuppliesCommand {
    static final int MOST = 9999;

    private SuppliesCommand() {
    }

    static void register() {
        Platform.get().events().registerCommands((dispatcher, registry, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> supplies = Commands.literal("supplies")
                .executes(c -> show(c.getSource()));
            for (Supplies.Category category : Supplies.CATEGORIES) {
                supplies.then(Commands.literal(category.id())
                    .then(Commands.argument("minimum", IntegerArgumentType.integer(0, MOST))
                        .executes(c -> set(c.getSource(), category, IntegerArgumentType.getInteger(c, "minimum")))));
            }
            dispatcher.register(Commands.literal("borya").requires(BoryaCommand::rootAllowed).then(supplies));
        });
    }

    private static int show(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        BoryaEntity who = null;
        ServerLevel where = null;
        for (ServerLevel level : source.getServer().getAllLevels()) {
            for (BoryaEntity borya : level.getEntities(ModEntities.BORYA, any -> any.isAlive() && !any.isRemoved())) {
                who = borya;
                where = level;
            }
        }

        if (who == null) {
            String nowhere = tr(player, "Боря сейчас не в загруженном мире - посчитать запасы не могу");
            source.sendFailure(Component.literal(nowhere));
            return 0;
        }

        Map<String, Integer> have = Supplies.count(who, where);
        String heading = who.home().home() != null && OtherWorld.top(where)
            ? tr(player, "Запасы Бори (мешок и сундуки дома):")
            : tr(player, "Запасы Бори (только мешок, без сундуков дома):");
        source.sendSuccess(() -> Component.literal(heading), false);
        for (Supplies.Category category : Supplies.CATEGORIES) {
            int amount = have.get(category.id());
            int minimum = category.minimum();
            String name = tr(player, category.name());
            String id = category.id();
            String line = minimum <= 0
                ? String.format(Locale.ROOT, tr(player, "%s (%s): %d, не слежу"), name, id, amount)
                : amount < minimum
                    ? String.format(Locale.ROOT, tr(player, "%s (%s): %d из %d - мало"), name, id, amount, minimum)
                    : String.format(Locale.ROOT, tr(player, "%s (%s): %d из %d"), name, id, amount, minimum);
            source.sendSuccess(() -> Component.literal(line), false);
        }
        String hint = tr(player,
            "Минимум: /borya supplies <категория> <сколько>, 0 - не следить. Рюкзаки тоже считаются.");
        source.sendSuccess(() -> Component.literal(hint), false);
        return 1;
    }

    private static int set(CommandSourceStack source, Supplies.Category category, int minimum) {
        ServerPlayer player = source.getPlayer();
        WorldSkills.get().setSupplyMinimum(category.id(), minimum);
        String name = tr(player, category.name());
        String done = minimum <= 0
            ? String.format(Locale.ROOT, tr(player, "За запасом «%s» Боря больше не следит"), name)
            : String.format(Locale.ROOT, tr(player, "Минимум «%s»: %d. Станет меньше - Боря скажет"), name, minimum);
        source.sendSuccess(() -> Component.literal(done), true);
        return 1;
    }
}
