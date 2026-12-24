package net.donila.friend.module;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.util.Map;
import java.util.WeakHashMap;
import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reads the installed Fabric Seasons mod (id {@code seasons}, 1.21.1 Fabric) without linking it into McFriend.
 * Its seasons are reported in Serene Seasons terms: FALL becomes AUTUMN, there are no tropical seasons.
 * Seasonal snow needs nothing here: Fabric Seasons changes the biome temperature behind {@code Level.getBiome}.
 */
public final class FabricSeasonsAccess {
    private static final String PREFIX = "io.github.lucaargolo.seasons.";
    private static final Map<Level, Sample> samples = new WeakHashMap<>();
    private static Api api;
    private static boolean unavailable;

    private FabricSeasonsAccess() {}

    public static void reset() {
        samples.clear();
    }

    public static SeasonAccess.Calendar calendar(Level level) {
        if (unavailable) return null;
        long gameTime = level.getGameTime();
        Sample sample = samples.get(level);
        if (sample != null && gameTime >= sample.time && gameTime - sample.time < 100) return sample.calendar;
        try {
            Api a = api();
            Object config = a.config.get(null);
            SeasonAccess.Calendar calendar = null;
            if (config != null && Boolean.TRUE.equals(a.dimension.invoke(config, level.dimension()))) {
                String season = sereneName(((Enum<?>)a.season.invoke(null, level)).name());
                calendar = new SeasonAccess.Calendar(clock(a, config, level), season, subSeason(a, config, level, season), "WET");
            }
            samples.put(level, new Sample(gameTime, calendar));
            return calendar;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            fail(e);
            return null;
        }
    }

    /** False only when Fabric Seasons stops this crop from growing here now (greenhouses and caves included). */
    public static boolean fertile(BlockState state, ServerLevel level, BlockPos pos) {
        if (unavailable) return true;
        try {
            Api a = api();
            Object config = a.config.get(null);
            if (config == null || !a.seasonal.isInstance(state.getBlock())
                    || !Boolean.TRUE.equals(a.messingCrops.invoke(config))) return true;
            return (Float)a.multiplier.invoke(null, level, pos, state) > 0F;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            fail(e);
            return true;
        }
    }

    private static int clock(Api a, Object config, Level level) throws ReflectiveOperationException {
        if (Boolean.TRUE.equals(a.locked.invoke(config))) return 0;
        if (Boolean.TRUE.equals(a.systemTime.invoke(config))) return LocalDate.now().getDayOfYear();
        int yearLength = (Integer)a.yearLength.invoke(config);
        return yearLength > 0 ? (int)Math.floorMod(level.getDayTime(), (long)yearLength) : 0;
    }

    private static String subSeason(Api a, Object config, Level level, String season) throws ReflectiveOperationException {
        if (!"AUTUMN".equals(season)) return season;
        long left = (Long)a.timeToNext.invoke(null, level);
        int fallLength = (Integer)a.fallLength.invoke(config);
        return left != Long.MAX_VALUE && left <= fallLength / 3 ? "LATE_AUTUMN" : season;
    }

    private static String sereneName(String season) {
        return "FALL".equals(season) ? "AUTUMN" : season;
    }

    private static Api api() throws ReflectiveOperationException {
        if (api == null) api = new Api();
        return api;
    }

    private static void fail(Throwable error) {
        if (unavailable) return;
        unavailable = true;
        samples.clear();
        McFriend.LOGGER.warn("Fabric Seasons API unavailable; using ordinary Borya behavior", error);
    }

    private static Method method(Class<?> type, String name, int params, boolean isStatic) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == params
                    && Modifier.isStatic(method.getModifiers()) == isStatic) return method;
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static final class Api {
        final Field config;
        final Method season, timeToNext, dimension, locked, systemTime, yearLength, fallLength, messingCrops, multiplier;
        final Class<?> seasonal;

        Api() throws ReflectiveOperationException {
            Class<?> mod = Class.forName(PREFIX + "FabricSeasons");
            Class<?> settings = Class.forName(PREFIX + "utils.ModConfig");
            config = mod.getField("CONFIG");
            season = method(mod, "getCurrentSeason", 1, true);
            timeToNext = method(mod, "getTimeToNextSeason", 1, true);
            dimension = method(settings, "isValidInDimension", 1, false);
            locked = settings.getMethod("isSeasonLocked");
            systemTime = settings.getMethod("isSeasonTiedWithSystemTime");
            yearLength = settings.getMethod("getYearLength");
            fallLength = settings.getMethod("getFallLength");
            messingCrops = settings.getMethod("isSeasonMessingCrops");
            seasonal = Class.forName(PREFIX + "utils.SeasonalFertilizable");
            multiplier = method(Class.forName(PREFIX + "utils.FertilizableUtil"), "getMultiplier", 3, true);
        }
    }

    private static final class Sample {
        final long time;
        final SeasonAccess.Calendar calendar;

        Sample(long time, SeasonAccess.Calendar calendar) {
            this.time = time;
            this.calendar = calendar;
        }
    }
}
