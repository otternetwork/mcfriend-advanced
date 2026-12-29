package net.donila.friend.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.donila.friend.entity.BoryaEntity;
import org.junit.jupiter.api.Test;

/**
 * Every kind of task has a decision whose rights count for it on colony land. A new task that a player can ask for
 * (the wheel, an order, a hand-over) overrides {@link Task#doneFor}; one Borya does on his own goes into OWN_WORK.
 */
class TaskGiverTest {
    private static final Set<String> OWN_WORK = new TreeSet<>(List.of(
        "nodes.TreeTask",
        "task.Afar",
        "task.AfterSleep",
        "task.Ashore",
        "task.AsksByDay",
        "task.AsksByNight",
        "task.AsksForPiece",
        "task.AsksIntoMine",
        "task.AtEntrance",
        "task.BedCarry",
        "task.Berries",
        "task.Blocks",
        "task.Boom",
        "task.BringBack",
        "task.Cooking",
        "task.CraftOrderTask",
        "task.DigsStone",
        "task.Dismantle",
        "task.Faint",
        "task.Fallen",
        "task.Fear",
        "task.Fight",
        "task.Fishing",
        "task.Flower",
        "task.Foe",
        "task.FogRetreat",
        "task.ForGift",
        "task.ForSaplings",
        "task.GivesOre",
        "task.GivesWay",
        "task.GoesOut",
        "task.Grumble",
        "task.Hide",
        "task.HoldsFish",
        "task.HoldsValuable",
        "task.HomeIdle",
        "task.HomeRepair",
        "task.IntoPortal",
        "task.LearnsToDig",
        "task.LeavesCoil",
        "task.Listens",
        "task.LooksOver",
        "task.MakesThings",
        "task.Mines",
        "task.NewPickaxe",
        "task.NothingToDo",
        "task.OreForYou",
        "task.OreIntoChest",
        "task.PickaxeGrief",
        "task.PicksUpOre",
        "task.Pickup",
        "task.PlantsGrove",
        "task.PlaysWithCrystals",
        "task.Received",
        "task.SaplingsIntoChest",
        "task.SavesThings",
        "task.ShowsOre",
        "task.Sleep",
        "task.SleepGuard",
        "task.Tell",
        "task.Tool",
        "task.Unload",
        "task.Unloading",
        "task.WalkHome",
        "task.WalledIn"
    ));

    @Test
    void everyTaskSaysWhoItIsForOrIsHisOwnWork() throws Exception {
        Set<String> withoutGiver = new TreeSet<>();
        int tasks = 0;
        for (Class<?> kind : modClasses()) {
            if (!Task.class.isAssignableFrom(kind) || Modifier.isAbstract(kind.getModifiers())) {
                continue;
            }
            tasks++;
            if (kind.getMethod("doneFor", BoryaEntity.class).getDeclaringClass() == Task.class) {
                withoutGiver.add(kind.getName().substring("net.donila.friend.".length()));
            }
        }
        assertTrue(tasks > OWN_WORK.size(), "only " + tasks + " tasks found");
        assertEquals(OWN_WORK, withoutGiver, "decide whose rights count on colony land: Task.doneFor or OWN_WORK");
    }

    private static List<Class<?>> modClasses() throws Exception {
        Path root = Path.of(Task.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (Stream<Path> files = Files.walk(root)) {
            return files.map(file -> root.relativize(file).toString().replace('\\', '/').replace('/', '.'))
                .filter(name -> name.startsWith("net.donila.friend.") && name.endsWith(".class"))
                .<Class<?>>map(name -> load(name.substring(0, name.length() - ".class".length())))
                .filter(kind -> kind != null)
                .toList();
        } catch (IOException error) {
            throw new AssertionError("classes of the mod not found in " + root, error);
        }
    }

    /** Null for a class of an adapter whose mod is not on the test class path. */
    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, TaskGiverTest.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError missing) {
            return null;
        }
    }
}
