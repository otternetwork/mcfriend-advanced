package net.donila.friend.task;

import java.util.List;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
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

// Инструменты и броня других модов. Раньше кирка - это PickaxeItem или тег minecraft:pickaxes, а сила - ванильный
// Tiers: любой модовый уровень выходил «незеритовым», Боря такие инструменты брал и не пользовался, а модовую броню
// с защитой в атрибутах не надевал. Теперь вид инструмента - по тегу (minecraft:pickaxes и старые общие c:), потом по
// действию загрузчика (Forge ToolAction, NeoForge ItemAbility; у Fabric его нет - только теги), потом по ванильному
// классу; сила - по тому, что он на деле добывает (камень, железная и алмазная руда, обсидиан, блок под незерит) и
// по тегу «чем не добыть» его уровня (Tier.getIncorrectBlocksForDrops, getLevel в 1.21.1 нет); урон и защита - из
// атрибутов предмета. Молот кузнеца Forbidden & Arcanus - не кирка, это ритуальный молот. В 1.20.1 ещё читаются
// уровень добычи и флаг поломки Tinkers из NBT (tic_stats, tic_broken); у Tinkers нет официальной 1.21.1, ключей
// его компонентов не знаем, поэтому здесь этого нет: сломанным считается модовый предмет, износ которого дошёл до
// предела. Ванильные предметы считаются как раньше. Выключатель moddedTools.
public final class ToolKind {
    public static final String ID = "moddedTools";
    private static final TagKey<Item> GAVELS = item("forbidden_arcanus", "blacksmith_gavel");
    /** Блоки под незеритовую кирку: общий тег и теги загрузчиков, какие есть. */
    private static final List<TagKey<Block>> NEEDS_NETHERITE = List.of(
        block("c", "needs_netherite_tool"),
        block("neoforge", "needs_netherite_tool"),
        block("forge", "needs_netherite_tool")
    );

    public enum Kind {
        PICKAXE(ItemTags.PICKAXES, "pickaxes", "pickaxe_dig"),
        AXE(ItemTags.AXES, "axes", "axe_dig"),
        SHOVEL(ItemTags.SHOVELS, "shovels", "shovel_dig"),
        HOE(ItemTags.HOES, "hoes", "hoe_dig"),
        SWORD(ItemTags.SWORDS, "swords", "sword_sweep");

        private final TagKey<Item> tag;
        /** Общие теги модов, перенесённых с 1.20: c:pickaxes (Fabric) и c:tools/pickaxes. */
        private final TagKey<Item> commonTag;
        private final TagKey<Item> commonToolsTag;
        private final String action;

        Kind(TagKey<Item> tag, String common, String action) {
            this.tag = tag;
            this.commonTag = item("c", common);
            this.commonToolsTag = item("c", "tools/" + common);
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

    /** Вид инструмента или null. Инструмент с двумя тегами - по первому виду: кирка, топор, лопата, мотыга, меч. */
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
                if (s.is(kind.commonTag) || s.is(kind.commonToolsTag)) {
                    return kind;
                }
            }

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
     * Сломан, но не пропал: модовый предмет, износ которого дошёл до предела (так ломаются инструменты, которые не
     * исчезают). Ванильный предмет на пределе ломается и исчезает, его этот вопрос не касается.
     */
    public static boolean broken(ItemStack s) {
        if (s.isEmpty() || !on()) {
            return false;
        }

        return s.isDamageableItem()
            && s.getMaxDamage() > 0
            && s.getDamageValue() >= s.getMaxDamage()
            && !vanilla(s);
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

        int strength = Math.max(harvests(s), materialLevel(s));
        return switch (strength) {
            case 0, 1 -> Tiers.WOOD;
            case 2 -> Tiers.STONE;
            case 3 -> Tiers.IRON;
            case 4 -> Tiers.DIAMOND;
            default -> Tiers.NETHERITE;
        };
    }

    // Что добывает на деле: камень - дерево, железную руду - камень, алмазную - железо, обсидиан - алмаз, блок под
    // незеритовую кирку - незерит. 0 - не кирка или сломан.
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
        for (TagKey<Block> tag : NEEDS_NETHERITE) {
            for (Holder<Block> block : BuiltInRegistries.BLOCK.getTagOrEmpty(tag)) {
                BlockState state = block.value().defaultBlockState();
                if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
                    return state;
                }
            }
        }

        return null;
    }

    // Уровень материала модового уровня - по его тегу «чем не добыть»: свой ванильный тег уровня или те же опорные
    // блоки, что в harvests(). Так считаются топор и меч, которыми камень не проверишь. 0 - не TieredItem.
    private static int materialLevel(ItemStack s) {
        if (!(s.getItem() instanceof TieredItem tiered)) {
            return 0;
        }

        TagKey<Block> incorrect = tiered.getTier().getIncorrectBlocksForDrops();
        if (incorrect.equals(BlockTags.INCORRECT_FOR_WOODEN_TOOL) || incorrect.equals(BlockTags.INCORRECT_FOR_GOLD_TOOL)) {
            return 1;
        } else if (incorrect.equals(BlockTags.INCORRECT_FOR_STONE_TOOL)) {
            return 2;
        } else if (incorrect.equals(BlockTags.INCORRECT_FOR_IRON_TOOL)) {
            return 3;
        } else if (incorrect.equals(BlockTags.INCORRECT_FOR_DIAMOND_TOOL)) {
            return 4;
        } else if (incorrect.equals(BlockTags.INCORRECT_FOR_NETHERITE_TOOL)) {
            return 5;
        } else if (Blocks.STONE.defaultBlockState().is(incorrect) || Blocks.IRON_ORE.defaultBlockState().is(incorrect)) {
            return 1;
        } else if (Blocks.DIAMOND_ORE.defaultBlockState().is(incorrect)) {
            return 2;
        } else if (Blocks.OBSIDIAN.defaultBlockState().is(incorrect)) {
            return 3;
        }

        BlockState netherite = netheriteReference();
        return netherite != null && !netherite.is(incorrect) ? 5 : 4;
    }

    /**
     * Урон модового оружия в руке: атрибут урона плюс 1 от кулака (у ванильного меча это ровно бонус уровня + 4).
     * 0 - ванильный предмет, нет атрибута урона или выключатель выключен: тогда считается по-старому.
     */
    public static float moddedAttack(ItemStack s) {
        if (s.isEmpty() || !on() || vanilla(s)) {
            return 0.0F;
        }

        double damage = added(s, EquipmentSlot.MAINHAND, Attributes.ATTACK_DAMAGE);
        return damage > 0.0 ? (float)damage + 1.0F : 0.0F;
    }

    /** Защита брони: у ванильного материала - его число, у модовой - атрибут для её слота. */
    public static double defense(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem armor)) {
            return 0.0;
        } else if (vanilla(armor.getMaterial()) || !on()) {
            return armor.getDefense();
        } else {
            return broken(s) ? 0.0 : added(s, armor.getEquipmentSlot(), Attributes.ARMOR);
        }
    }

    public static double toughness(ItemStack s) {
        if (!(s.getItem() instanceof ArmorItem armor)) {
            return 0.0;
        } else if (vanilla(armor.getMaterial()) || !on()) {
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
        if (!(s.getItem() instanceof ArmorItem armor) || vanilla(armor.getMaterial()) || !on()) {
            return 0;
        }

        double defense = defense(s);
        double toughness = toughness(s);
        ArmorItem.Type type = armor.getType();
        if (defense <= ArmorMaterials.CHAIN.value().getDefense(type)) {
            return 1;
        } else if (defense <= ArmorMaterials.IRON.value().getDefense(type)) {
            return 2;
        } else {
            return defense <= ArmorMaterials.DIAMOND.value().getDefense(type) && toughness <= ArmorMaterials.DIAMOND.value().toughness() ? 3 : 4;
        }
    }

    // Сумма прибавок атрибута в слоте: компонент attribute_modifiers предмета (у модового оружия и брони там их урон и
    // защита), как его видит игра, вместе с событием загрузчика, где оно есть.
    private static double added(ItemStack s, EquipmentSlot slot, Holder<Attribute> attribute) {
        double[] sum = {0.0};
        s.forEachModifier(slot, (which, modifier) -> {
            if (which.equals(attribute) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                sum[0] += modifier.amount();
            }
        });
        return sum[0];
    }

    private static boolean vanilla(ItemStack s) {
        return "minecraft".equals(BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace());
    }

    private static boolean vanilla(Holder<ArmorMaterial> material) {
        return material.unwrapKey().map(key -> "minecraft".equals(key.location().getNamespace())).orElse(false);
    }

    private static TagKey<Item> item(String namespace, String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    private static TagKey<Block> block(String namespace, String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }
}
