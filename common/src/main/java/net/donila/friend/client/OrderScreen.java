package net.donila.friend.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.donila.friend.client.wheel.WheelScreen;
import net.donila.friend.platform.ClientOnly;
import net.donila.friend.platform.Platform;
import net.donila.friend.talk.Language;
import net.donila.friend.task.CraftOrder;
import net.donila.friend.task.CraftPlanner;
import net.donila.friend.task.OrderAsk;
import net.donila.friend.task.OrderState;
import net.donila.friend.task.Orders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Окно заказа: вкладки «Сделать» (вещи, у которых есть рецепт верстака или печи) и «Добыть» (природные блоки и
 * руда), поиск по имени и id, сетка вещей, число, «Поручить» (серая с причиной от сервера) и ход заказа, который
 * идёт, с «Отменить» для любого игрока. Состояние присылает сервер, пока окно открыто.
 *
 * <p>По мотивам MrGlany/myfriend-Borya-reborn {@code client/RequestScreen}, {@code RequestQuantity} (без проверки
 * владельца) и Velcheor137/borya_ai (серые причины с сервера); исходный код DoNila.
 */
@ClientOnly
public final class OrderScreen extends Screen {
    static final int WIDTH = 300;
    static final int HEIGHT = 224;
    static final int COLUMNS = 8;
    static final int ROWS = 5;
    static final int CELL = 18;
    private static OrderState last = new OrderState(false, 0, "", "", "", "", "", 0, 0, 0, "", "", 0, "");
    private int mode;
    private EditBox search;
    private EditBox count;
    private Button order;
    private Button cancel;
    private Button craftTab;
    private Button mineTab;
    private List<ItemStack> catalog = List.of();
    private List<ItemStack> shown = List.of();
    private int scroll;
    private ItemStack selected = ItemStack.EMPTY;
    private int left;
    private int top;

    private OrderScreen(int mode) {
        super(Component.literal(Language.tr("Заказ для Бори")));
        this.mode = mode;
    }

    public static void register() {
        Platform.get().network().onClient(OrderState.TYPE, (state, context) -> context.execute(() -> accepted(context.client(), state)));
    }

    private static void accepted(Minecraft client, OrderState state) {
        last = state;
        if (state.open() && (client.screen == null || client.screen instanceof WheelScreen)) {
            client.setScreen(new OrderScreen(state.mode()));
        } else if (client.screen instanceof OrderScreen screen) {
            screen.refresh();
        }
    }

    @Override
    protected void init() {
        this.left = (this.width - WIDTH) / 2;
        this.top = (this.height - HEIGHT) / 2;
        String searched = this.search == null ? "" : this.search.getValue();
        String counted = this.count == null ? "1" : this.count.getValue();
        this.craftTab = this.addRenderableWidget(
            Button.builder(Component.literal(Language.tr("Сделать")), button -> this.mode(0)).bounds(this.left + 8, this.top + 20, 70, 18).build()
        );
        this.mineTab = this.addRenderableWidget(
            Button.builder(Component.literal(Language.tr("Добыть")), button -> this.mode(1)).bounds(this.left + 80, this.top + 20, 70, 18).build()
        );
        this.search = new EditBox(this.font, this.left + 8, this.top + 42, COLUMNS * CELL, 16, Component.literal(Language.tr("Поиск")));
        this.search.setValue(searched);
        this.search.setHint(Component.literal(Language.tr("Поиск")));
        this.search.setResponder(text -> this.filter());
        this.addRenderableWidget(this.search);
        int right = this.left + 8 + COLUMNS * CELL + 10;
        // Поле - сразу за подписью «Сколько» (в переводах она длиннее: «How many», «Wie viele»), но в ширине
        // колонки кнопок (102): раньше стояло на +40 и закрывало конец подписи.
        int countLeft = Math.min(Math.max(40, this.font.width(Language.tr("Сколько")) + 4), 102 - 36);
        this.count = new EditBox(this.font, right + countLeft, this.top + 86, 36, 16, Component.literal(Language.tr("Сколько")));
        this.count.setValue(counted);
        this.count.setFilter(text -> text.isEmpty() || text.matches("\\d{1,2}"));
        this.count.setResponder(text -> this.refresh());
        this.addRenderableWidget(this.count);
        int[] steps = new int[]{-8, -1, 1, 8};
        for (int i = 0; i < steps.length; i++) {
            int by = steps[i];
            this.addRenderableWidget(
                Button.builder(Component.literal(by > 0 ? "+" + by : String.valueOf(by)), button -> this.add(by))
                    .bounds(right + i * 26, this.top + 106, 24, 16)
                    .build()
            );
        }

        this.addRenderableWidget(
            Button.builder(Component.literal(Language.tr("Стак")), button -> this.setCount(CraftOrder.MOST)).bounds(right, this.top + 124, 102, 16).build()
        );
        this.order = this.addRenderableWidget(
            Button.builder(Component.literal(Language.tr("Поручить")), button -> this.send()).bounds(right, this.top + 144, 102, 20).build()
        );
        this.cancel = this.addRenderableWidget(
            Button.builder(Component.literal(Language.tr("Отменить")), button -> this.ask(OrderAsk.CANCEL, "", 0))
                .bounds(this.left + WIDTH - 88, this.top + HEIGHT - 26, 80, 18)
                .build()
        );
        this.catalog = this.catalogFor(this.mode);
        this.filter();
        this.ask(OrderAsk.WATCH, "", 0);
    }

    private void mode(int mode) {
        if (this.mode != mode) {
            this.mode = mode;
            this.selected = ItemStack.EMPTY;
            this.scroll = 0;
            this.catalog = this.catalogFor(mode);
            this.filter();
        }
    }

    private List<ItemStack> catalogFor(int mode) {
        Minecraft client = Minecraft.getInstance();
        List<ItemStack> items = new ArrayList<>();
        if (mode == 0) {
            if (client.level != null) {
                for (Item item : CraftPlanner.index(client.level.getRecipeManager(), client.level.registryAccess()).keySet()) {
                    items.add(new ItemStack(item));
                }
            }
        } else {
            for (Item item : BuiltInRegistries.ITEM) {
                if (Orders.mineable(item)) {
                    items.add(new ItemStack(item));
                }
            }
        }

        items.sort(Comparator.comparing(stack -> stack.getHoverName().getString().toLowerCase(Locale.ROOT)));
        return items;
    }

    private void filter() {
        String text = this.search == null ? "" : this.search.getValue().trim().toLowerCase(Locale.ROOT);
        List<ItemStack> fit = new ArrayList<>();
        for (ItemStack stack : this.catalog) {
            if (text.isEmpty()
                || stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(text)
                || BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().contains(text)) {
                fit.add(stack);
            }
        }

        this.shown = fit;
        this.scroll = Math.max(0, Math.min(this.scroll, this.maxScroll()));
        this.refresh();
    }

    private int maxScroll() {
        return Math.max(0, (this.shown.size() + COLUMNS - 1) / COLUMNS - ROWS);
    }

    private int countValue() {
        try {
            return Math.max(1, Math.min(CraftOrder.MOST, Integer.parseInt(this.count.getValue())));
        } catch (NumberFormatException wrong) {
            return 1;
        }
    }

    private void add(int by) {
        this.setCount(this.countValue() + by);
    }

    private void setCount(int howMany) {
        this.count.setValue(String.valueOf(Math.max(1, Math.min(CraftOrder.MOST, howMany))));
    }

    // Кнопки по состоянию с сервера: «Поручить» серая с причиной, «Отменить» - пока что-то идёт.
    private void refresh() {
        if (this.order == null) {
            return;
        }

        String why = this.mode == 0 ? last.why() : last.mineWhy();
        if (why.isEmpty() && this.selected.isEmpty()) {
            why = "Выбери вещь";
        }

        this.order.active = why.isEmpty();
        this.order.setTooltip(why.isEmpty() ? null : Tooltip.create(Component.literal(Language.tr(why))));
        this.cancel.active = !last.kind().isEmpty();
        this.craftTab.active = this.mode != 0;
        this.mineTab.active = this.mode != 1;
    }

    private void send() {
        if (!this.selected.isEmpty()) {
            this.ask(this.mode == 0 ? OrderAsk.CRAFT : OrderAsk.MINE, BuiltInRegistries.ITEM.getKey(this.selected.getItem()).toString(), this.countValue());
        }
    }

    private void ask(int action, String id, int howMany) {
        if (Platform.get().canSendToServer(OrderAsk.TYPE)) {
            Platform.get().sendToServer(new OrderAsk(action, id, howMany));
        }
    }

    @Override
    public void removed() {
        this.ask(OrderAsk.CLOSE, "", 0);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        ItemStack under = this.under(mouseX, mouseY);
        if (!under.isEmpty()) {
            this.selected = under;
            this.refresh();
            return true;
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        this.scroll = Math.max(0, Math.min(this.maxScroll(), this.scroll - (int)Math.signum(vertical)));
        return true;
    }

    private ItemStack under(double mouseX, double mouseY) {
        int gridLeft = this.left + 8;
        int gridTop = this.top + 62;
        if (mouseX < gridLeft || mouseY < gridTop || mouseX >= gridLeft + COLUMNS * CELL || mouseY >= gridTop + ROWS * CELL) {
            return ItemStack.EMPTY;
        }

        int index = (this.scroll + ((int)mouseY - gridTop) / CELL) * COLUMNS + ((int)mouseX - gridLeft) / CELL;
        return index >= 0 && index < this.shown.size() ? this.shown.get(index) : ItemStack.EMPTY;
    }

    // В 1.21.1 Screen.render сам рисует фон перед кнопками: фон окна и сетки - здесь, вещи и текст - после кнопок.
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0x80000000);
        graphics.fill(this.left, this.top, this.left + WIDTH, this.top + HEIGHT, 0xE0101010);
        graphics.renderOutline(this.left, this.top, WIDTH, HEIGHT, 0xFF808080);
        int gridLeft = this.left + 8;
        int gridTop = this.top + 62;
        graphics.fill(gridLeft - 1, gridTop - 1, gridLeft + COLUMNS * CELL + 1, gridTop + ROWS * CELL + 1, 0xFF303030);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        graphics.drawString(this.font, this.title, this.left + 8, this.top + 7, 0xFFFFFF);
        int gridLeft = this.left + 8;
        int gridTop = this.top + 62;
        for (int row = 0; row < ROWS; row++) {
            for (int column = 0; column < COLUMNS; column++) {
                int index = (this.scroll + row) * COLUMNS + column;
                if (index >= this.shown.size()) {
                    break;
                }

                ItemStack stack = this.shown.get(index);
                int x = gridLeft + column * CELL;
                int y = gridTop + row * CELL;
                if (ItemStack.isSameItem(stack, this.selected)) {
                    graphics.fill(x, y, x + CELL, y + CELL, 0xFF5A7F3A);
                }

                graphics.renderItem(stack, x + 1, y + 1);
            }
        }

        if (this.shown.isEmpty()) {
            graphics.drawString(this.font, Language.tr("Ничего не нашлось"), gridLeft + 4, gridTop + 4, 0xA0A0A0);
        }

        int right = this.left + 8 + COLUMNS * CELL + 10;
        if (!this.selected.isEmpty()) {
            graphics.renderItem(this.selected, right, this.top + 42);
            List<net.minecraft.util.FormattedCharSequence> name = this.font.split(this.selected.getHoverName(), WIDTH - (right - this.left) - 26);
            for (int i = 0; i < Math.min(2, name.size()); i++) {
                graphics.drawString(this.font, name.get(i), right + 20, this.top + 42 + i * 10, 0xFFFFFF);
            }
        }

        graphics.drawString(this.font, Language.tr("Сколько"), right, this.top + 90, 0xC0C0C0);
        this.status(graphics);
        ItemStack under = this.under(mouseX, mouseY);
        if (!under.isEmpty()) {
            graphics.renderTooltip(this.font, under, mouseX, mouseY);
        }
    }

    // Ход заказа, который идёт сейчас: что, сколько, чем занят, чего ждёт, кто попросил; и ответ сервера.
    private void status(GuiGraphics graphics) {
        int x = this.left + 8;
        int y = this.top + 62 + ROWS * CELL + 8;
        OrderState state = last;
        if (state.kind().isEmpty()) {
            graphics.drawString(this.font, Language.tr("Заказов нет"), x, y, 0xA0A0A0);
        } else {
            Item item = CraftOrder.item(state.item());
            String head = Language.tr(OrderState.CRAFT.equals(state.kind()) ? "Заказ:" : "Добывает:");
            graphics.drawString(
                this.font, Component.literal(head + " ").append(new ItemStack(item).getHoverName()).append(" " + state.made() + "/" + state.count()), x, y, 0xFFFFFF
            );
            String doing = Language.tr(state.phase());
            if (!state.waitItem().isEmpty()) {
                Item waited = CraftOrder.item(state.waitItem());
                graphics.drawString(
                    this.font,
                    Component.literal(Language.tr("Ждёт:") + " ").append(new ItemStack(waited).getHoverName()).append(" ×" + state.waitCount()),
                    x,
                    y + 11,
                    0xFFD070
                );
            } else {
                graphics.drawString(this.font, doing, x, y + 11, 0xC0C0C0);
            }

            if (!state.asker().isEmpty()) {
                graphics.drawString(this.font, Language.tr("Попросил:") + " " + state.asker(), x, y + 22, 0xA0A0A0);
            }
        }

        if (!state.refusal().isEmpty()) {
            String refusal = this.font.plainSubstrByWidth(Language.tr(state.refusal()), WIDTH - 104);
            graphics.drawString(this.font, refusal, x, this.top + HEIGHT - 21, 0xFF8080);
        }
    }
}
