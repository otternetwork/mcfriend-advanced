package net.donila.friend.move;

import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.donila.friend.McFriend;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public final class Thinker {
    // Очередь ждущих поисков ограничена (AUDIT 0057): брошенный поиск снимается из неё в drop(), а при переполнении
    // самый старый ждущий поиск отвечает "дороги нет" и не держит свой снимок мира.
    private static final int QUEUE_LIMIT = 32;
    private static final int THREADS = Math.max(1, Integer.getInteger("mcfriend.thinkers", 1));
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(
        THREADS, THREADS, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(QUEUE_LIMIT), job -> {
            Thread thread = new Thread(job, "Ходок: поиск пути");
            thread.setDaemon(true);
            thread.setPriority(1);
            return thread;
        }, Thinker::overflow);
    private static final int SNAPSHOT_RADIUS = 160;
    private static final double SLICE_MS = 20.0;
    private static final double HARD_MS = 8000.0;
    private static final int AIM_NODES = 300000;
    private static final int EDGE_ASKS = 20000;
    public static volatile boolean ALONG_WORK = false;
    private static final int WORK_AT_ONCE_NOW = 1000;
    private static final int WORK_FAR = 12000;
    private static final int WORK_TO_SUPPORT_N = 60000;
    private static final int WORK_PIECE = 250;
    private final Router.Search search;
    private final Snapshot world;
    private final BlockPos from;
    private final int chunks;
    private final double cap;
    private final boolean aiming;
    private volatile Route answer;
    private volatile boolean ready;
    // Через столько мс он идёт по уже найденному куску дороги; 0 - годится только вся дорога.
    private double patience;
    private Route part = Route.NONE;
    private final BlockPos goal;
    private static final double PATIENCE_MORE = 500.0;
    private static final double PART_GAINS = 8.0;
    private volatile boolean dropped;
    private volatile double spent;
    private volatile boolean edged;
    private volatile String chose = "";
    private static final double STICKY = 0.5;
    private final Thinker.Job job = new Thinker.Job();

    private Thinker(Router.Search search, Snapshot world, BlockPos from, BlockPos goal, int chunks, double cap, boolean aiming, double patience) {
        this.search = search;
        this.world = world;
        this.from = from;
        this.goal = goal;
        this.patience = patience;
        this.chunks = chunks;
        this.cap = cap;
        this.aiming = aiming;
    }

    public static Thinker start(Level level, BlockPos from, BlockPos goal, Moves.Body body, double cap, boolean aiming) {
        return start(level, from, goal, body, cap, aiming, Set.of());
    }

    public static Thinker start(Level level, BlockPos from, BlockPos goal, Moves.Body body, double cap, boolean aiming, Set<BlockPos> sticky) {
        return start(level, from, goal, body, cap, aiming, sticky, Set.of());
    }

    public static Thinker start(
        Level level, BlockPos from, BlockPos goal, Moves.Body body, double cap, boolean aiming, Set<BlockPos> sticky, Set<Router.Leap> banned
    ) {
        return start(level, from, goal, body, cap, aiming, sticky, banned, Set.of(), Set.of());
    }

    public static Thinker start(
        Level level,
        BlockPos from,
        BlockPos goal,
        Moves.Body body,
        double cap,
        boolean aiming,
        Set<BlockPos> sticky,
        Set<Router.Leap> banned,
        Set<BlockPos> gone,
        Set<BlockPos> put
    ) {
        return start(level, from, goal, body, cap, aiming, sticky, banned, gone, put, Set.of());
    }

    public static Thinker start(
        Level level,
        BlockPos from,
        BlockPos goal,
        Moves.Body body,
        double cap,
        boolean aiming,
        Set<BlockPos> sticky,
        Set<Router.Leap> banned,
        Set<BlockPos> gone,
        Set<BlockPos> put,
        Set<BlockPos> dry
    ) {
        return start(level, from, goal, body, cap, aiming, sticky, banned, gone, put, dry, 0.0);
    }

    public static Thinker start(
        Level level,
        BlockPos from,
        BlockPos goal,
        Moves.Body body,
        double cap,
        boolean aiming,
        Set<BlockPos> sticky,
        Set<Router.Leap> banned,
        Set<BlockPos> gone,
        Set<BlockPos> put,
        Set<BlockPos> dry,
        double patience
    ) {
        Snapshot world = Snapshot.around(level, from, 160);
        Router.Search search = Router.begin(world, from, goal, body);
        if (!gone.isEmpty() || !put.isEmpty() || !dry.isEmpty()) {
            search.pending(gone, put, dry);
        }

        if (!sticky.isEmpty()) {
            search.sticky(sticky, 0.5);
        }

        if (!banned.isEmpty()) {
            search.avoid(banned);
        }

        if (aiming) {
            search.cap(300000);
        }

        Thinker thinker = new Thinker(search, world, from, goal, world.size(), cap, aiming, patience);
        POOL.execute(thinker.job);
        return thinker;
    }

    // Очередь полна: самый старый ждущий поиск отвечает "дороги нет" (его ходок поищет снова), новый встаёт в очередь.
    private static void overflow(Runnable job, ThreadPoolExecutor pool) {
        if (pool.isShutdown()) {
            if (job instanceof Thinker.Job late) {
                late.thinker().giveUp();
            }

            return;
        }

        Runnable oldest = pool.getQueue().poll();
        if (oldest instanceof Thinker.Job evicted) {
            Thinker thinker = evicted.thinker();
            McFriend.LOGGER.warn("Ходок: очередь поиска пути полна ({}), снят старый поиск {} -> {}",
                QUEUE_LIMIT, thinker.from.toShortString(), thinker.goal == null ? "-" : thinker.goal.toShortString());
            thinker.giveUp();
        }

        pool.execute(job);
    }

    private void giveUp() {
        this.answer = Route.NONE;
        this.ready = true;
    }

    private void chew() {
        try {
            this.grind();
        } catch (Throwable trouble) {
            McFriend.LOGGER.error("Ходок: ПОИСК УПАЛ В СВОЁМ ПОТОКЕ (снимок мира, {} кусков)", this.chunks, trouble);
            this.answer = Route.NONE;
            this.ready = true;
        }
    }

    private void grind() {
        if (ALONG_WORK) {
            this.grindByWork();
        } else {
            long began = System.nanoTime();

            while (!this.dropped) {
                boolean over = this.search.think(20.0);
                this.spent = (System.nanoTime() - began) / 1000000.0;
                if (over) {
                    break;
                }

                if (this.aiming && this.world.unknown() >= 20000) {
                    this.edged = true;
                    break;
                }

                if (this.patience > 0.0 && this.spent >= this.patience) {
                    Route found = this.search.aiming();
                    if (!found.isEmpty()
                        && Math.sqrt(found.target(found.size() - 1).distSqr(this.goal)) <= Math.sqrt(this.from.distSqr(this.goal)) - PART_GAINS) {
                        this.part = found;
                        break;
                    }

                    this.patience = this.spent + PATIENCE_MORE;
                }

                if (this.aiming && this.spent >= 8000.0 || !(this.cap <= 0.0) && !(this.spent < this.cap) && !this.search.aiming().isEmpty()) {
                    break;
                }
            }

            if (!this.dropped) {
                this.answer = this.pick();
                this.chose = this.search.candidates();
                this.ready = true;
            }
        }
    }

    private void grindByWork() {
        long began = System.nanoTime();
        int soft = this.cap <= 0.0 ? Integer.MAX_VALUE : (this.cap < 1000.0 ? 1000 : 12000);

        while (!this.dropped) {
            boolean over = this.search.thinkUpTo(this.search.visited() + 250);
            this.spent = (System.nanoTime() - began) / 1000000.0;
            if (over) {
                break;
            }

            if (this.aiming && this.world.unknown() >= 20000) {
                this.edged = true;
                break;
            }

            if (this.aiming && this.search.visited() >= 60000 || this.search.visited() >= soft && !this.search.aiming().isEmpty()) {
                break;
            }
        }

        if (!this.dropped) {
            this.answer = this.pick();
            this.chose = this.search.candidates();
            this.ready = true;
        }
    }

    private Route pick() {
        if (this.search.reached()) {
            return this.search.route();
        }

        if (!this.part.isEmpty()) {
            return this.part;
        }

        if (this.aiming) {
            Route aimed = this.search.aiming();
            if (!aimed.isEmpty()) {
                return aimed;
            }
        }

        return this.search.route();
    }

    public boolean ready() {
        return this.ready;
    }

    public Route answer() {
        return this.answer == null ? Route.NONE : this.answer;
    }

    public BlockPos from() {
        return this.from;
    }

    public double spent() {
        return this.spent;
    }

    public int chunks() {
        return this.chunks;
    }

    public boolean edged() {
        return this.edged;
    }

    public String chose() {
        return this.chose;
    }

    public void drop() {
        this.dropped = true;
        // Ещё не начатый поиск уходит из очереди сразу, вместе со своим снимком мира.
        POOL.remove(this.job);
    }

    private final class Job implements Runnable {
        @Override
        public void run() {
            Thinker.this.chew();
        }

        Thinker thinker() {
            return Thinker.this;
        }
    }
}
