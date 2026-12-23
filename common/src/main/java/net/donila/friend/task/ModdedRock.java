package net.donila.friend.task;

import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.FriendModules;
import net.donila.friend.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// Порода и руда других модов в своей шахте. Раньше любой не ванильный блок был стеной: ход кончался на первой жиле
// минералов tomCraft или серебра Occultism. Теперь такой блок копается как камень, если он под кирку, его не ставил
// игрок, у него нет блок-сущности, он не твёрже камня-руды, а кирка Бори (и навык) его добывает - мифрил под
// незеритовую кирку так и остаётся стеной, «бьёт вечно» не бывает. Руду нарочно не ищет: только не упирается в неё и
// подбирает, что выпало. Ванильные блоки не трогает. Общие теги - c: (на 1.20.1 forge:), пространство имён берётся у
// Registry.conventionalOres().
public final class ModdedRock {
    public static final String ID = "moddedOres";
    private static final String MCFRIEND = "mcfriend";
    /** Не копать никогда: взрывается, проклинает или ловушка. Датапак может дополнить. */
    private static final TagKey<Block> NEVER_DIG = block(MCFRIEND, "mine_never_dig");
    /** Модовая руда без общего тега c:ores (минералы tomCraft). */
    private static final TagKey<Block> MODDED_ORE_BLOCKS = block(MCFRIEND, "modded_ores");
    /** Что выпадает из модовой руды без общих тегов: осколки и янтарь tomCraft, руны Forbidden & Arcanus. */
    private static final TagKey<Item> MODDED_ORE_DROPS = item(MCFRIEND, "modded_ore_drops");
    /** Твёрже - уже не порода: глубинносланцевая руда 4.5, обсидиан 50. */
    private static final float HARDEST = 10.0F;
    private static TagKey<Item> conventionalOreItems;
    private static TagKey<Item> conventionalRawMaterials;
    private static TagKey<Item> conventionalGems;

    private ModdedRock() {
    }

    public static void register() {
        FriendModules.define(ID, "true");
    }

    private static boolean on() {
        return FriendModules.option(ID, true);
    }

    /** Модовая порода или руда, которую Боря копает в своём ходу как камень. Placed и разметку проверяет Route.breaks. */
    static boolean digs(ServerLevel world3, BoryaEntity who, BlockPos p, BlockState s) {
        return s.is(BlockTags.MINEABLE_WITH_PICKAXE)
            && !vanilla(s.getBlock())
            && !s.is(NEVER_DIG)
            && !s.hasBlockEntity()
            && s.isCollisionShapeFullBlock(world3, p)
            && s.getDestroySpeed(world3, p) <= HARDEST
            && on()
            && Pickaxe.reference().isCorrectToolForDrops(s)
            && Pickaxe.existsThan(who, s);
    }

    /** Модовая руда: выпавшее из неё Боря подбирает, а факел на неё не вешает - её выкопают. */
    static boolean ore(BlockState s) {
        return (s.is(Platform.get().registry().conventionalOres()) || s.is(MODDED_ORE_BLOCKS))
            && !vanilla(s.getBlock())
            && !s.is(NEVER_DIG)
            && on();
    }

    /** Модовая руда, сырьё или самоцвет - несёт домой в сундук с рудой, как ванильную. */
    static boolean ore(ItemStack s) {
        if (conventionalOreItems == null) {
            String common = Platform.get().registry().conventionalOres().location().getNamespace();
            conventionalOreItems = item(common, "ores");
            conventionalRawMaterials = item(common, "raw_materials");
            conventionalGems = item(common, "gems");
        }

        return (s.is(conventionalOreItems) || s.is(conventionalRawMaterials) || s.is(conventionalGems) || s.is(MODDED_ORE_DROPS))
            && !"minecraft".equals(BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace())
            && on();
    }

    private static boolean vanilla(Block what) {
        return "minecraft".equals(BuiltInRegistries.BLOCK.getKey(what).getNamespace());
    }

    private static TagKey<Block> block(String namespace, String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }

    private static TagKey<Item> item(String namespace, String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(namespace, path));
    }
}
