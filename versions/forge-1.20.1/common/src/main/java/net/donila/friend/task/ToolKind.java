package net.donila.friend.task;

import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// Инструменты и броня других модов (только Forge 1.20.1). Раньше кирка - это PickaxeItem или тег minecraft:pickaxes,
// а сила - ванильный Tiers: инструменты Tinkers (свой класс, TinkerTier) и любой модовый уровень выходили
// «незеритовыми», Боря их брал и не пользовался, а броню Tinkers (защита в атрибутах, у материала 0) не надевал.
// Теперь вид инструмента - по тегу, потом по действию Forge (pickaxe_dig...), потом по ванильному классу; сила - по
// тому, что он на деле добывает (камень, железная и алмазная руда, обсидиан, блок под незерит), по уровню Tinkers в
// его NBT и по уровню материала; урон и защита - из атрибутов. Сломанный инструмент Tinkers не пропадает, а лежит с
// флагом tic_broken: он ни на что не годен. Молот кузнеца Forbidden & Arcanus - не кирка, это ритуальный молот.
// Ванильные предметы считаются как раньше. Выключатель moddedTools.
public final class ToolKind {
    public static final String ID = "moddedTools";
    private static final TagKey<Item> GAVELS = TagKey.create(Registries.ITEM, new ResourceLocation("forbidden_arcanus", "blacksmith_gavel"));
    private static final TagKey<Block> NEEDS_NETHERITE = TagKey.create(Registries.BLOCK, new ResourceLocation("forge", "needs_netherite_tool"));
    /** Сломанный инструмент и броня Tinkers: флаг в NBT, сам предмет остаётся. */
    private static final String TINKERS_BROKEN = "tic_broken";
    private static final String TINKERS_STATS = "tic_stats";
    private static final String TINKERS_HARVEST_TIER = "tconstruct:harvest_tier";

    public enum Kind {
        PICKAXE(ItemTags.PICKAXES, "pickaxe_dig"),
        AXE(ItemTags.AXES, "axe_dig"),
        SHOVEL(ItemTags.SHOVELS, "shovel_dig"),
        HOE(ItemTags.HOES, "hoe_dig"),
        SWORD(ItemTags.SWORDS, "sword_sweep");

        private final TagKey<Item> tag;
        private final String action;

        Kind(TagKey<Item> tag, String action) {
            this.tag = tag;
            this.action = action;
        }

        private boolean vanillaClass(Item item) {
            return switch (this) {
                case PICKAXE -> item instanceof PickaxeItem;
                case AXE -> item instanceof AxeItem;
                case SHOVEL -> item instanceof ShovelItem;
                case HOE -> item instanceof HoeItem;
                case SWORD -> item instanceof SwordItem;
            };
        }
    }

    private ToolKind() {
    }

    public static void register() {
        FriendModules.define(ID, "true");
    }

    private static boolean on() {
        return FriendModules.option(ID, true);
    }

    /** Вид инструмента или null. Мотыга-кирка Tinkers (два тега) - по первому виду: кирка, топор, лопата, мотыга, меч. */
    public static Kind kind(ItemStack s) {
        if (s.isEmpty() || on() && s.is(GAVELS)) {
            return null;
        }

        for (Kind kind : Kind.values()) {
            if (s.is(kind.tag)) {
                return kind;
            }
        }

        if (on()) {
            for (Kind kind : Kind.values()) {
                if (Platform.get().canPerformAction(s, kind.action)) {
                    return kind;
                }
            }
        }

        for (Kind kind : Kind.values()) {
            if (kind.vanillaClass(s.getItem())) {
                return kind;
            }
        }

        return null;
    }

    public static boolean is(ItemStack s, Kind kind) {
        return kind(s) == kind;
    }

    public static boolean pickaxe(ItemStack s) {
        return is(s, Kind.PICKAXE);
    }

    public static boolean axe(ItemStack s) {
        return is(s, Kind.AXE);
    }

    public static boolean shovel(ItemStack s) {
        return is(s, Kind.SHOVEL);
    }

    public static boolean hoe(ItemStack s) {
        return is(s, Kind.HOE);
    }

    public static boolean sword(ItemStack s) {
        return is(s, Kind.SWORD);
    }

    /** Кирка, топор, лопата, мотыга или меч. */
    public static boolean tool(ItemStack s) {
        return kind(s) != null;
    }

    /** Молот кузнеца Forbidden & Arcanus: игрок им запускает ритуалы, Боря им не копает. */
    public static boolean gavel(ItemStack s) {
        return on() && s.is(GAVELS);
    }

    /**
     * Сломан, но не пропал: инструмент или броня Tinkers с флагом tic_broken, или модовый предмет, износ которого
     * дошёл до предела. Ванильный предмет на пределе ломается и исчезает, его этот вопрос не касается.
     */
    public static boolean broken(ItemStack s) {
        if (s.isEmpty() || !on()) {
            return false;
        }

        CompoundTag nbt = s.getTag();
        if (nbt != null && nbt.getBoolean(TINKERS_BROKEN)) {
            return true;
        }

        return s.isDamageableItem()
            && s.getMaxDamage() > 0
            && s.getDamageValue() >= s.getMaxDamage()
            && !"minecraft".equals(BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace());
    }

    /**
     * Ванильный уровень, на который инструмент похож: сам Tiers у ванильного, иначе по силе 1-5 (дерево, камень,
     * железо, алмаз, незерит). null - не инструмент. С выключателем - как раньше: любой не ванильный уровень незеритовый.
     */
    public static Tiers likeTiers(ItemStack s) {
        if (s.isEmpty()) {
            return null;
        }

        if (s.getItem() instanceof TieredItem tiered && tiered.getTier() instanceof Tiers vanilla) {
            return vanilla;
        }

        if (!on()) {
            return s.getItem() instanceof TieredItem ? Tiers.NETHERITE : null;
        }

        if (!(s.getItem() instanceof TieredItem) && !tool(s)) {
            return null;
        }

        int strength = Math.max(harvests(s), Math.max(tinkersTier(s), materialLevel(s)));
        return switch (strength) {
            case 0, 1 -> Tiers.WOOD;
            case 2 -> Tiers.STONE;
            case 3 -> Tiers.IRON;
            case 4 -> Tiers.DIAMOND;
            default -> Tiers.NETHERITE;
        };
    }

    // Что добывает на деле: камень - дерево, железную руду - камень, алмазную - железо, обсидиан - алмаз, блок под
    // незеритовую кирку (forge:needs_netherite_tool, есть у Tinkers) - незерит. 0 - не кирка или сломан.
    private static int harvests(ItemStack s) {
        if (!s.isCorrectToolForDrops(Blocks.STONE.defaultBlockState())) {
            return 0;
        } else if (!s.isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState())) {
            return 1;
        } else if (!s.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState())) {
            return 2;
        } else if (!s.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState())) {
            return 3;
        }

        BlockState netherite = netheriteReference();
        return netherite != null && s.isCorrectToolForDrops(netherite) ? 5 : 4;
    }

    private static BlockState netheriteReference() {
        for (Holder<Block> block : BuiltInRegistries.BLOCK.getTagOrEmpty(NEEDS_NETHERITE)) {
            BlockState state = block.value().defaultBlockState();
            if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
                return state;
            }
        }

        return null;
    }

    // Уровень добычи Tinkers из его статов в NBT (только чтение): у топора и меча Tinkers руду не проверишь.
    private static int tinkersTier(ItemStack s) {
        CompoundTag nbt = s.getTag();
        if (nbt == null || !nbt.contains(TINKERS_STATS, 10)) {
            return 0;
        }

        return switch (nbt.getCompound(TINKERS_STATS).getString(TINKERS_HARVEST_TIER)) {
            case "minecraft:wood" -> 1;
            case "minecraft:stone", "minecraft:gold" -> 2;
            case "minecraft:iron" -> 3;
            case "minecraft:diamond" -> 4;
            case "minecraft:netherite" -> 5;
            default -> 0;
        };
    }

    // Уровень материала модового уровня (драконий Forbidden & Arcanus - 4, как незерит). У TinkerTier всегда 0.
    private static int materialLevel(ItemStack s) {
        return s.getItem() instanceof TieredItem tiered ? Math.min(5, Math.max(0, tiered.getTier().getLevel()) + 1) : 0;
    }

    /**
     * Урон модового оружия в руке: атрибут урона плюс 1 от кулака (у ванильного меча это ровно бонус уровня + 4).
     * 0 - ванильный предмет, нет атрибута урона или выключатель выключен: тогда считается по-старому.
     */
    public static float moddedAttack(ItemStack s) {
        if (s.isEmpty() || !on() || "minecraft".equals(BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace())) {
            return 0.0F;
        }

        double damage = added(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE);
        return damage > 0.0 ? (float)damage + 1.0F : 0.0F;
    }

    /** Защита брони: у ванильного материала - его число, у модовой (Tinkers: у материала 0) - атрибут для её слота. */
    public static double defense(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem armor)) {
            return 0.0;
        } else if (armor.getMaterial() instanceof ArmorMaterials || !on()) {
            return armor.getDefense();
        } else {
            return broken(s) ? 0.0 : added(s, armor.getEquipmentSlot(), Attributes.ARMOR);
        }
    }

    public static double toughness(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem armor)) {
            return 0.0;
        } else if (armor.getMaterial() instanceof ArmorMaterials || !on()) {
            return armor.getToughness();
        } else {
            return broken(s) ? 0.0 : added(s, armor.getEquipmentSlot(), Attributes.ARMOR_TOUGHNESS);
        }
    }

    /**
     * Модовая броня похожа на: 1 кожа/кольчуга, 2 железо, 3 алмаз, 4 незерит - по защите для того же слота.
     * 0 - не броня, ванильный материал или выключатель выключен.
     */
    public static int likeArmor(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem armor) || armor.getMaterial() instanceof ArmorMaterials || !on()) {
            return 0;
        }

        double defense = defense(s);
        double toughness = toughness(s);
        ArmorItem.Type type = armor.getType();
        if (defense <= ArmorMaterials.CHAIN.getDefenseForType(type)) {
            return 1;
        } else if (defense <= ArmorMaterials.IRON.getDefenseForType(type)) {
            return 2;
        } else {
            return defense <= ArmorMaterials.DIAMOND.getDefenseForType(type) && toughness <= ArmorMaterials.DIAMOND.getToughness() ? 3 : 4;
        }
    }

    private static double added(ItemStack s, EquipmentSlot slot, Attribute attribute) {
        double sum = 0.0;
        for (AttributeModifier modifier : s.getAttributeModifiers(slot).get(attribute)) {
            if (modifier.getOperation() == AttributeModifier.Operation.ADDITION) {
                sum += modifier.getAmount();
            }
        }

        return sum;
    }
}
