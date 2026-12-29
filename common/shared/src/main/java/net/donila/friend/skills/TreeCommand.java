// По мотивам Borya Plus (https://github.com/andrermakov2013-ctrl/Borya-plus), с разрешения автора.
package net.donila.friend.skills;

import static net.donila.friend.talk.PlayerLanguage.tr;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import java.util.Locale;
import net.donila.friend.McFriend;
import net.donila.friend.debug.BoryaCommand;
import net.donila.friend.platform.Platform;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /borya tree add <очки>} - оператор (уровень 2) даёт очки ветки Бори ({@link BoryaProgress#addPoints}).
 * Ветка одна на мир, поэтому чья она - не спрашиваем. Очки объявляются и расходятся по клиентам так же, как
 * заработанные временем.
 */
public final class TreeCommand {
    static final int MOST = 1000;

    private TreeCommand() {
    }

    public static void register() {
        Platform.get().events().registerCommands((dispatcher, registry, environment) -> dispatcher.register(
            Commands.literal("borya")
                .requires(BoryaCommand::rootAllowed)
                .then(Commands.literal("tree").requires(source -> source.hasPermission(2))
                    .then(Commands.literal("add")
                        .then(Commands.argument("points", IntegerArgumentType.integer(1, MOST))
                            .executes(c -> add(c.getSource(), IntegerArgumentType.getInteger(c, "points"))))))
        ));
    }

    private static int add(CommandSourceStack source, int howMany) {
        BoryaProgress.boryaExists(source.getServer().overworld());
        int before = BoryaProgress.points();
        int free = BoryaProgress.addPoints(howMany);
        int added = free - before;
        McFriend.LOGGER.info("Боря: {} добавил {} очков ветки Бори, свободно {}", source.getTextName(), added, free);
        String done = String.format(Locale.ROOT, tr(source.getPlayer(), "Боре добавлено очков ветки: %d. Свободно: %d"),
            added, free);
        source.sendSuccess(() -> Component.literal(done), true);
        return added;
    }
}
