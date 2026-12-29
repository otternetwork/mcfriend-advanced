package net.donila.friend.module;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Select optional targets before Mixin attempts to resolve their classes. */
public final class OptionalMixins implements IMixinConfigPlugin {
    @Override
    public List<String> getMixins() {
        List<String> mixins = new ArrayList<>();
        for (String handler : Arrays.asList("carry", "handler")) {
            if (present("tschipp.carryon.common." + handler + ".PickupHandler")) {
                mixins.add("CarryOnPickup");
                mixins.add("CarryOnCapture");
                break;
            }
        }
        if (present("tschipp.carryon.common.config.ListHandler")
                && present("net.donila.friend.mixin.CarryOnPermits")) {
            mixins.add("CarryOnPermits");
        }
        if (present("io.github.mortuusars.exposure.world.item.camera.Shutter")
                && present("net.donila.friend.mixin.ExposureShutter")) {
            mixins.add("ExposureShutter");
        }
        if (present("net.lopymine.patpat.server.packet.PatPatServerPacketManager")
                && present("net.donila.friend.mixin.PatPatReaction")) {
            mixins.add("PatPatReaction");
        }
        if (present("nx.pingwheel.common.core.ServerCore")
                && present("net.donila.friend.mixin.PingWheelReceiver")) {
            mixins.add("PingWheelReceiver");
        }
        if (wandFits("net.nicguzzo.wands.wand.Wand")
                && present("net.donila.friend.mixin.WandPlacing")) {
            mixins.add("WandPlacing");
        }
        if (present("de.maxhenkel.gravestone.tileentity.GraveStoneTileEntity")
                && present("net.donila.friend.mixin.RecoveryGravePlaced")) {
            mixins.add("RecoveryGravePlaced");
        }
        if (present("de.maxhenkel.corpse.entities.CorpseEntity")
                && present("net.donila.friend.mixin.RecoveryCorpseCreated")) {
            mixins.add("RecoveryCorpseCreated");
        }
        if (present("ovh.corail.tombstone.block.entity.BlockEntityPlayerGrave")
                && present("net.donila.friend.mixin.RecoveryTombstonePlaced")) {
            mixins.add("RecoveryTombstonePlaced");
        }
        return mixins;
    }

    /**
     * WandPlacing shadows the fields {@code player} and {@code level} (a missing shadow fails the game whatever
     * {@code require} says) and hooks a boolean {@code place_block}: another Building Wands build that renamed them
     * is skipped here, with a line in the log.
     */
    private static boolean wandFits(String type) {
        ClassNode node;
        try {
            node = MixinService.getService().getBytecodeProvider().getClassNode(type);
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot read " + type, failure);
        }

        boolean player = false;
        boolean level = false;
        for (FieldNode field : node.fields) {
            player |= "player".equals(field.name);
            level |= "level".equals(field.name);
        }
        boolean placeBlock = false;
        for (MethodNode method : node.methods) {
            placeBlock |= "place_block".equals(method.name) && method.desc.endsWith(")Z");
        }
        if (!(player && level && placeBlock)) {
            System.out.println("[mcfriend] Building Wands: " + type + " has no player/level/boolean place_block,"
                + " wand-placed blocks are not marked as placed by a player");
            return false;
        }
        return true;
    }

    private static boolean present(String type) {
        try {
            MixinService.getService().getBytecodeProvider().getClassNode(type);
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot read " + type, failure);
        }
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) { return true; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String name, IMixinInfo info) {}
}
