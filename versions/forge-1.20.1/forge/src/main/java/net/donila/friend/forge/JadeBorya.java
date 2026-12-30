package net.donila.friend.forge;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Consumer;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.meter.Meter;
import net.donila.friend.meter.Meters;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.okno.TaskLine;
import net.donila.friend.talk.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Jade tooltip for Borya: what he is doing (the same line as «Что делает:» in his window), how sated he is and his
 * mood. Jade can switch it off in its plugin settings («Borya: task, satiety, mood»). Mood is one of the words the
 * wheel already says when it refuses: angry, exhausted, tired, otherwise calm. Above them, when he is down or asleep,
 * a state line (unconscious, fainted, sleeping) for everyone who looks at him.
 *
 * <p>Jade looks for plugins by its {@code @WailaPlugin} annotation, which needs Jade at compile time. Here both
 * providers are {@link Proxy} objects for Jade's interfaces, handed straight to Jade's registries during mod setup:
 * Jade loads annotated plugins into the same registries only later, in {@code FMLLoadCompleteEvent}, and then sorts
 * and freezes them, so ours are taken in like any plugin's. The text is made on the server and comes to the client
 * as Jade server data, so a dedicated server shows the same; the client only translates it. Without Jade on the
 * server the tooltip shows nothing of ours.
 */
final class JadeBorya {
    private static final Logger LOGGER = LoggerFactory.getLogger("mcfriend");
    private static final String MOD_ID = "jade";
    private static final ResourceLocation UID = McFriend.id("borya");
    private static final String TASK = "mcfriendTask";
    private static final String SATIETY = "mcfriendSatiety";
    private static final String SATIETY_MAX = "mcfriendSatietyMax";
    private static final String MOOD = "mcfriendMood";
    private static final String STATE = "mcfriendState";
    /** As Sollarix CompanionTooltip cuts its task line (#287). */
    private static final int TASK_LIMIT = 120;

    private static Method entityOfAccessor;
    private static Method serverDataOfAccessor;
    private static Method addToTooltip;

    private JadeBorya() {
    }

    static void register(IEventBus modBus) {
        if (!ModList.get().isLoaded(MOD_ID)) return;
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(JadeBorya::registerServerData));
        if (FMLEnvironment.dist == Dist.CLIENT) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(JadeBorya::registerTooltip));
        }
    }

    private static void registerServerData() {
        try {
            Class<?> serverDataProvider = jade("snownee.jade.api.IServerDataProvider");
            entityOfAccessor = jade("snownee.jade.api.EntityAccessor").getMethod("getEntity");
            Object registration = jade("snownee.jade.impl.WailaCommonRegistration").getField("INSTANCE").get(null);
            jade("snownee.jade.api.IWailaCommonRegistration")
                .getMethod("registerEntityDataProvider", serverDataProvider, Class.class)
                .invoke(registration, provider(serverDataProvider, "appendServerData", JadeBorya::serverData), BoryaEntity.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Jade without the expected API: no Borya data for Jade tooltips", failure);
        }
    }

    private static void registerTooltip() {
        try {
            Class<?> componentProvider = jade("snownee.jade.api.IEntityComponentProvider");
            serverDataOfAccessor = jade("snownee.jade.api.Accessor").getMethod("getServerData");
            addToTooltip = jade("snownee.jade.api.ITooltip").getMethod("add", Component.class);
            Object registration = jade("snownee.jade.impl.WailaClientRegistration").getField("INSTANCE").get(null);
            jade("snownee.jade.api.IWailaClientRegistration")
                .getMethod("registerEntityComponent", componentProvider, Class.class)
                .invoke(registration, provider(componentProvider, "appendTooltip", JadeBorya::tooltip), BoryaEntity.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            LOGGER.warn("Jade without the expected API: no Borya lines in Jade tooltips", failure);
        }
    }

    /** Server: {@code appendServerData(CompoundTag data, EntityAccessor accessor)}. */
    private static void serverData(Object[] arguments) {
        CompoundTag data = (CompoundTag) arguments[0];
        if (!(invoke(entityOfAccessor, arguments[1]) instanceof BoryaEntity borya)) return;
        data.putString(TASK, capped(TaskLine.from(borya).lines()));
        Meter sated = borya.meters().get(Meters.SATIETY);
        if (sated != null) {
            data.putInt(SATIETY, (int) Math.round(sated.value()));
            data.putInt(SATIETY_MAX, (int) Math.round(sated.max()));
        }
        data.putString(MOOD, mood(borya));
        String state = state(borya);
        if (!state.isEmpty()) data.putString(STATE, state);
    }

    /**
     * Down or asleep, so whoever looks at him knows to come and help or to let him sleep; empty while he is up.
     * Same order as Sollarix CompanionTooltip.stateKey: unconscious, fainted, sleeping.
     */
    private static String state(BoryaEntity borya) {
        if (borya.perished()) return "Без сознания";
        if (borya.inFaint()) return "В обмороке";
        if (borya.isSleeping()) return "Спит";
        return "";
    }

    /**
     * The task line at most {@link #TASK_LIMIT} characters, the last one an ellipsis when cut: a task named by another
     * mod or a long item name must not stretch the tooltip across the screen. Cut on the server to keep the data
     * small and again on the client, since a translation can be longer than the Russian.
     */
    private static String capped(String task) {
        if (task.length() <= TASK_LIMIT) return task;
        int end = TASK_LIMIT - 1;
        if (Character.isHighSurrogate(task.charAt(end - 1))) end--;
        return task.substring(0, end) + "…";
    }

    /** Angry, exhausted and tired are the words the wheel says when it refuses for these reasons. */
    private static String mood(BoryaEntity borya) {
        if (borya.angry()) return "Боря злится";
        if (Tiredness.withoutStrength(borya)) return "Боря без сил";
        if (Tiredness.tired(borya)) return "Боря устал";
        return "Боря спокоен";
    }

    /** Client: {@code appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config)}. */
    private static void tooltip(Object[] arguments) {
        Object tooltip = arguments[0];
        CompoundTag data = (CompoundTag) invoke(serverDataOfAccessor, arguments[1]);
        if (data == null || !data.contains(TASK)) return;
        String state = data.getString(STATE);
        if (!state.isEmpty()) invoke(addToTooltip, tooltip, Component.literal(Language.tr(state)));
        // In a faint or asleep in bed the task line often says the same words as the state: one line is enough.
        if (!data.getString(TASK).equals(state)) {
            invoke(addToTooltip, tooltip, Component.literal(capped(Language.tr(data.getString(TASK)))));
        }
        if (data.contains(SATIETY)) {
            invoke(addToTooltip, tooltip, Component.literal(Language.tr("Сытость") + ": " + data.getInt(SATIETY) + "/" + data.getInt(SATIETY_MAX)));
        }
        invoke(addToTooltip, tooltip, Component.literal(Language.tr(data.getString(MOOD))));
    }

    private static Class<?> jade(String name) throws ClassNotFoundException {
        return Class.forName(name, true, JadeBorya.class.getClassLoader());
    }

    private static Object invoke(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Jade call " + method.getName() + " failed", failure);
        }
    }

    private static Object provider(Class<?> type, String action, Consumer<Object[]> body) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new Provider(action, body));
    }

    /**
     * One Jade provider: {@code action} is its only abstract method besides {@code getUid}; Jade's default methods
     * (priority, «on by default», icon) keep their own behaviour.
     */
    private record Provider(String action, Consumer<Object[]> body) implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
            String name = method.getName();
            if (name.equals(this.action)) {
                this.body.accept(arguments);
                return null;
            }
            if (name.equals("getUid")) return UID;
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, arguments);
            return switch (name) {
                case "equals" -> proxy == arguments[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "mcfriend Jade " + this.action;
                default -> throw new UnsupportedOperationException(method.toString());
            };
        }
    }
}
