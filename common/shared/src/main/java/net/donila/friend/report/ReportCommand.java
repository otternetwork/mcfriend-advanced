package net.donila.friend.report;

import static net.donila.friend.talk.PlayerLanguage.tr;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.donila.friend.debug.BoryaCommand;
import net.donila.friend.platform.Platform;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /borya report [text]} - for every player: a chat line with a link to our GitHub bug form, filled in with the
 * text and Borya's state. Nothing is published until the player opens the page and presses Submit there. Neither the
 * text nor the address goes into the log.
 */
public final class ReportCommand {
    private static final ReportPause PAUSE = new ReportPause();

    private ReportCommand() {
    }

    public static void register() {
        Platform.get().events().registerCommands((dispatcher, registry, environment) -> dispatcher.register(
            Commands.literal("borya").requires(BoryaCommand::rootAllowed).then(Commands.literal("report")
                .executes(c -> report(c.getSource(), ""))
                .then(Commands.argument("text", StringArgumentType.greedyString())
                    .executes(c -> report(c.getSource(), StringArgumentType.getString(c, "text")))))));
        Platform.get().events().playerDisconnect((player, server) -> PAUSE.forget(player.getUUID()));
    }

    private static int report(CommandSourceStack source, String text) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            // The address and the text would end up in the log of the server.
            source.sendFailure(Component.literal(tr(null, "Сообщить об ошибке так может только игрок в игре")));
            return 0;
        }
        if (!PAUSE.allows(player.getUUID(), System.nanoTime() / 1_000_000L)) {
            source.sendFailure(Component.literal(tr(player, "Подожди немного перед следующим отчётом")));
            return 0;
        }

        BugReportFacts facts = ReportState.onServer(source.getServer(), player);
        player.sendSystemMessage(Component.literal(tr(player, "Отчёт об ошибке готов:"))
            .append(" ")
            .append(button(tr(player, "[Открыть на GitHub]"), ClickEvent.Action.OPEN_URL,
                BugReportLink.toOpen(facts, text)))
            .append(" ")
            .append(button(tr(player, "[Скопировать адрес]"), ClickEvent.Action.COPY_TO_CLIPBOARD,
                BugReportLink.toCopy(facts, text))));
        player.sendSystemMessage(Component.literal(tr(player,
            "GitHub увидит заполненную форму, как только ты её откроешь. "
                + "Опубликуется она, только когда ты нажмёшь Submit."))
            .append(" ")
            .append(tr(player, "Нужен аккаунт GitHub: если вход не выполнен, GitHub сначала попросит войти, а текст сохранится."))
            .withStyle(ChatFormatting.GRAY));
        return 1;
    }

    private static Component button(String label, ClickEvent.Action action, String address) {
        return Component.literal(label).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(action, address)));
    }
}
