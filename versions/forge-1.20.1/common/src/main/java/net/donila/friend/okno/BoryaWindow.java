package net.donila.friend.okno;


import net.donila.friend.platform.Platform;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.entity.BoryaSack;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.List;
import net.donila.friend.task.Jewellery;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;

public final class BoryaWindow extends AbstractContainerMenu {
    public static final MenuType<BoryaWindow> TYPE = (MenuType<BoryaWindow>)Platform.get().registry().register(
        BuiltInRegistries.MENU, McFriend.id("borya_window"), new MenuType(BoryaWindow::new, FeatureFlags.VANILLA_SET)
    );
    public static final int BORYA = 12;
    public static final int FIRST_ARMOR = 8;
    public static final EquipmentSlot[] ARMOR = new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** Надетые украшения Curios (только 1.20.1): после брони, подряд, без пустых мест. */
    public static final int FIRST_CURIO = 12;
    public static final int CURIOS = 7;
    private final BoryaEntity whose;
    public final WorldAroundBorya.Sent world3 = new WorldAroundBorya.Sent();

    public BoryaWindow(int id, Inventory your) {
        this(id, new BoryaSack(), new BoryaWindow.Armor(null), new SimpleContainer(CURIOS), null);
    }

    public BoryaWindow(int id, Inventory your, BoryaEntity borya) {
        this(id, borya.bag(), new BoryaWindow.Armor(borya), new BoryaWindow.Worn(borya), borya);
    }

    private BoryaWindow(int id, Container sack, Container armor, Container worn, BoryaEntity borya) {
        super(TYPE, id);
        this.whose = borya;

        for (int i = 0; i < BoryaSack.IN_WINDOW.length; i++) {
            this.addSlot(new BoryaWindow.Look(sack, BoryaSack.IN_WINDOW[i]));
        }

        for (int i = 0; i < ARMOR.length; i++) {
            this.addSlot(new BoryaWindow.Look(armor, i));
        }

        for (int i = 0; i < CURIOS; i++) {
            this.addSlot(new BoryaWindow.Look(worn, i));
        }
    }

    public BoryaEntity whose() {
        return this.whose;
    }

    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    public void clicked(int slotIndex, int button, ClickType actionType, Player player) {
    }

    public boolean stillValid(Player player) {
        return this.whose == null || this.whose.isAlive() && !this.whose.isRemoved();
    }

    public static final class Armor implements Container {
        private final BoryaEntity borya;
        private final NonNullList<ItemStack> byClient = NonNullList.withSize(4, ItemStack.EMPTY);

        public Armor(BoryaEntity borya) {
            this.borya = borya;
        }

        public int getContainerSize() {
            return 4;
        }

        public boolean isEmpty() {
            for (int i = 0; i < 4; i++) {
                if (!this.getItem(i).isEmpty()) {
                    return false;
                }
            }

            return true;
        }

        public ItemStack getItem(int slot) {
            return this.borya == null ? (ItemStack)this.byClient.get(slot) : this.borya.getItemBySlot(BoryaWindow.ARMOR[slot]);
        }

        public ItemStack removeItem(int slot, int amount) {
            ItemStack there2 = this.getItem(slot);
            if (!there2.isEmpty() && amount > 0) {
                ItemStack take = there2.split(amount);
                if (there2.isEmpty()) {
                    this.setItem(slot, ItemStack.EMPTY);
                }

                return take;
            } else {
                return ItemStack.EMPTY;
            }
        }

        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack there2 = this.getItem(slot);
            this.setItem(slot, ItemStack.EMPTY);
            return there2;
        }

        public void setItem(int slot, ItemStack stack) {
            if (this.borya == null) {
                this.byClient.set(slot, stack);
            } else {
                this.borya.setItemSlot(BoryaWindow.ARMOR[slot], stack);
            }
        }

        public boolean canPlaceItem(int slot, ItemStack stack) {
            Equipable in = Equipable.get(stack);
            return in != null && in.getEquipmentSlot() == BoryaWindow.ARMOR[slot];
        }

        public int getMaxStackSize() {
            return 1;
        }

        public void setChanged() {
        }

        public boolean stillValid(Player player) {
            return true;
        }

        public void clearContent() {
            for (int i = 0; i < 4; i++) {
                this.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    /** Только показать: что надето в слотах Curios, подряд. Снимает он сам (колесо), окно ничего не меняет. */
    private static final class Worn implements Container {
        private final BoryaEntity borya;
        private List<ItemStack> worn = List.of();
        private long readIn = Long.MIN_VALUE;

        Worn(BoryaEntity borya) {
            this.borya = borya;
        }

        private List<ItemStack> worn() {
            long now = this.borya.level().getGameTime();
            if (now != this.readIn) {
                this.readIn = now;
                this.worn = Jewellery.worn(this.borya);
            }

            return this.worn;
        }

        public int getContainerSize() {
            return CURIOS;
        }

        public boolean isEmpty() {
            return this.worn().isEmpty();
        }

        public ItemStack getItem(int slot) {
            return slot < this.worn().size() ? this.worn().get(slot) : ItemStack.EMPTY;
        }

        public ItemStack removeItem(int slot, int amount) {
            return ItemStack.EMPTY;
        }

        public ItemStack removeItemNoUpdate(int slot) {
            return ItemStack.EMPTY;
        }

        public void setItem(int slot, ItemStack stack) {
        }

        public void setChanged() {
        }

        public boolean stillValid(Player player) {
            return true;
        }

        public void clearContent() {
        }
    }

    private static final class Look extends Slot {
        Look(Container boxN, int place3) {
            super(boxN, place3, 0, 0);
        }

        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        public boolean mayPickup(Player playerEntity) {
            return false;
        }
    }
}
