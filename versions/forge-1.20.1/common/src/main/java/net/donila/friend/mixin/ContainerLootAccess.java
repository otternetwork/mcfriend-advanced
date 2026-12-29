package net.donila.friend.mixin;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The loot table of a chest nobody has opened yet; 1.21.1 has getLootTable for it. */
@Mixin(RandomizableContainerBlockEntity.class)
public interface ContainerLootAccess {
    @Accessor("lootTable")
    ResourceLocation mcfriend$lootTable();
}
