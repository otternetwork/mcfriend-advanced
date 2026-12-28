package net.donila.friend.module;

import java.util.Map;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.task.IntegrationWorld;
import net.donila.friend.talk.Remark;
import net.donila.friend.platform.Platform;

/** Recognises SecurityCraft protection without linking its classes when absent. */
public final class SecurityCraftProtection implements FriendModule {
    private static final String ID = "securitycraft";
    private static final String API = "net.geforcemods.securitycraft.api.";
    private static final String LASER_FIELD = "net.geforcemods.securitycraft.blocks.LaserFieldBlock";
    private static final int PROTECTED = 1;
    private static final int TRAP = 2;
    private static final int MINE = 4;
    private static final String MINES = "net.geforcemods.securitycraft.blocks.mines.";
    private static final ClassValue<Integer> CLASSIFICATION = new ClassValue<Integer>() {
        @Override
        protected Integer computeValue(Class<?> type) {
            int flags = 0;
            switch (type.getName()) {
                case API + "IReinforcedBlock":
                case API + "IOwnable":
                case API + "IPasscodeProtected":
                    flags = PROTECTED;
                    break;
                case "net.geforcemods.securitycraft.util.IBlockMine":
                case LASER_FIELD:
                    flags = PROTECTED | TRAP;
                    break;
                case MINES + "MineBlock":
                case MINES + "BouncingBettyBlock":
                case MINES + "ClaymoreBlock":
                    flags = PROTECTED | MINE;
                    break;
                default:
                    break;
            }
            for (Class<?> contract : type.getInterfaces()) flags |= CLASSIFICATION.get(contract);
            return type.getSuperclass() == null ? flags : flags | CLASSIFICATION.get(type.getSuperclass());
        }
    };

    private final Map<BoryaEntity, Long> nextWarning = new WeakHashMap<>();
    private final Map<BoryaEntity, WarnedPlaces> warnedPlaces = new WeakHashMap<>();

    static void register() {
        if (!Platform.get().isModLoaded(ID)) return;
        FriendModules.define(ID + ".warnings", "true");
        FriendModules.register(ID, ID, SecurityCraftProtection::new);
    }

    public static boolean trap(Object block) {
        return active() && (CLASSIFICATION.get(block.getClass()) & TRAP) != 0;
    }

    /**
     * A mine that can be defused or set to spare mobs, so the block alone does not tell whether it is a trap for him.
     * The track mine and the I.M.S. are not here: the first goes off only under a minecart, the second aims only at
     * players and monsters.
     */
    public static boolean mine(Object block) {
        return active() && (CLASSIFICATION.get(block.getClass()) & MINE) != 0;
    }

    public static boolean protectedObject(Object value) {
        return value != null && active() && (CLASSIFICATION.get(value.getClass()) & PROTECTED) != 0;
    }

    public static boolean active() { return FriendModules.enabled(ID); }

    @Override public String id() { return ID; }

    @Override
    public void serverStarted() {
        this.nextWarning.clear();
        this.warnedPlaces.clear();
    }

    @Override
    public void tick(BoryaEntity borya) {
        if (!FriendModules.option(ID + ".warnings", true) || !IntegrationWorld.interval(borya, 20)
                || !borya.isAlive() || borya.perished() || borya.isSleeping() || borya.inFaint()
                || borya.bubble().say()) return;
        long now = IntegrationWorld.time(borya);
        WarnedPlaces warned = this.warnedPlaces.computeIfAbsent(borya, any -> new WarnedPlaces());
        if (now >= this.nextWarning.getOrDefault(borya, 0L)
                && !warned.known(borya.getX(), borya.getY(), borya.getZ(), now)
                && IntegrationWorld.nearSecurityTrap(borya)
                && Remark.say2(borya, McFriend.id("securitycraft_trap"), null)) {
            this.nextWarning.put(borya, now + 200);
            warned.remember(borya.getX(), borya.getY(), borya.getZ(), now);
        }
    }
}
