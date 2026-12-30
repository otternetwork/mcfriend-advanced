package net.donila.friend.wheel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.donila.friend.platform.Platform;
import net.donila.friend.McFriend;
import net.donila.friend.entity.BoryaEntity;
import net.donila.friend.module.recovery.RecoveryModule;
import net.donila.friend.entity.ModEntities;
import net.donila.friend.entity.WalkerEntity;
import net.donila.friend.entity.Appearance;
import net.donila.friend.glow.ActiveSearch;
import net.donila.friend.glow.TrackPayload;
import net.donila.friend.home.BoryaBed;
import net.donila.friend.home.HomeGuess;
import net.donila.friend.home.HomeMemory;
import net.donila.friend.home.XaeroWaypoint;
import net.donila.friend.meter.Tiredness;
import net.donila.friend.okno.BoryaWindowServer;
import net.donila.friend.skills.BoryaProgress;
import net.donila.friend.skills.BranchPoints;
import net.donila.friend.skills.BuildingProgress;
import net.donila.friend.skills.FightProgress;
import net.donila.friend.skills.MineProgress;
import net.donila.friend.skills.OpenSkills;
import net.donila.friend.skills.SkillTiers;
import net.donila.friend.talk.Lines;
import net.donila.friend.talk.Remark;
import net.donila.friend.talk.PlayerLanguage;
import net.donila.friend.task.Colonies;
import net.donila.friend.task.DungeonLoot;
import net.donila.friend.task.Foe;
import net.donila.friend.task.HomeRepair;
import net.donila.friend.task.HouseWalk;
import net.donila.friend.task.Jewellery;
import net.donila.friend.task.MineOrderTask;
import net.donila.friend.task.GoToBlock;
import net.donila.friend.diary.DiaryBook;
import net.donila.friend.task.PitFill;
import net.donila.friend.task.Orders;
import net.donila.friend.task.Sleep;
import net.donila.friend.task.Wood;
import net.donila.friend.task.LeadHome;
import net.donila.friend.task.Pickaxe;
import net.donila.friend.task.OreForYou;
import net.donila.friend.task.OwnMine;
import net.donila.friend.wood.Axes;
import net.donila.friend.wood.Chops;
import net.donila.friend.wood.Request;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;

public final class Wheel {
    public static final String GO = "иди";
    public static final String NOT_MOVE = "не_ходи";
    public static final String HOME2 = "домой";
    public static final String LEAD_HOME = "вести_домой";
    public static final String STOP_GUIDING = "хватит_вести";
    public static final String OUR_HOME = "наш_дом";
    public static final String BED = "кровать";
    private static final int CRAFTING_TABLE_RADIUS = 20;
    private static final float HOME_HALF_WIDTH = 10.0F;
    private static final String[] HOME_RECOGNIZED = new String[]{
        "Ага, понял. Значит, тут наш дом.",
        "Запомнил. Теперь буду знать, куда всё таскать.",
        "О, наконец-то. Тут наш дом, ясно.",
        "Хорошо, запомнил. Дом тут.",
        "Ладно, понял. Буду считать это нашим домом."
    };
    private static final String[] WALLLESS_HOME = new String[]{
        "Как так? Вообще что это значит? Тут же даже стен нет...",
        "Дом? А стены где? Ну... ладно, запомнил.",
        "Вообще что это значит... Верстак в поле — и это дом? Ладно, пусть будет.",
        "Как так-то, ни стен, ни крыши... Но раз ты сказал дом — значит дом.",
        "Серьёзно? Вот это — наш дом? Ну ок, буду носить сюда.",
        "Я стен не вижу, если честно. Но ладно, запомнил где верстак."
    };
    public static final String WOKE_HIM = "разбудить";
    public static final String TREE = "дерево";
    public static final String FOOD = "еды";
    public static final String HELP_BED = "грядки";
    public static final String HELP_BEAST = "звери";
    public static final String CONDUCT = "провожу";
    public static final String NOT_CONDUCT = "не_провожу";
    public static final String MINE_I_WILL_GO = "шахта_пошли";
    public static final String MINE_NO = "шахта_нет";
    public static final String MINE_STATUS = "шахта_статус";
    public static final String MINE_FINISH = "шахта_хватит";
    public static final String GIVING_ORE = "отдай_руду";
    public static final String IN_MINE = "в_шахту";
    public static final String INTERACTION = "Действие…";
    public static final String ASKED = "Поручения…";
    public static final String HOME_FOLDER = "Дом…";
    public static final double WOKE_HIM_NEARBY = 4.0;
    public static final double BORYA_FAR = 128.0;
    public static final double HAND = 6.0;
    static final String SHOW_PLACE = "Сначала покажи место";
    public static final String CRAFTING_TABLE_SHOW = "верстак_покажу";
    public static final String CRAFTING_TABLE_WHERE_WANTED = "верстак_где_хочешь";
    public static final String FOR_NOW_SO = "снаряжение_пока";
    public static final String FOOD_NO = "еда_нет";
    public static final String THIS_YOU_DAT = "это_тебе";
    public static final String GRIP = "дрова_хватит";
    public static final String HAND2 = "дрова_руками";
    public static final String MAY = "дрова_можно";
    public static final String CANNOT = "дрова_нельзя";
    public static final String GIVING = "дрова_отдай";
    public static final String LET = "дрова_пусть";
    public static final String NOT_MUST = "дрова_не_надо";
    static final String IN_MINE_ALREADY = "Боря и так уже это делает";
    static final String IN_MINE_AFTER_RAIN = "Пойдёт после дождя";
    static final String IN_MINE_WOUNDED = "Боря ранен";
    static final String FOOD_ALREADY = "Боря и так уже это делает";
    private static final String CONDUCT_ANSWER = "Сначала ответь Боре";
    static final String MINE_LOCKED = "Сначала выйдите из шахты";
    static final String FAR_OFF_FROM_HOME = "Сначала вернитесь к дому";
    static final long REQUEST_WORD_AFTER = 3600L;
    static final String[] REQUEST_WORD_EARLY = new String[]{
        "Сначала сам хоть что-нибудь сделай",
        "Только пришёл, а уже просишь?",
        "Пару минут поиграй сам",
        "Начни сам, просьбы подождут",
        "Боря пока посмотрит, как ты сам",
        "Ты тут главный, вот и начни",
        "Руки есть? Вот и начни",
        "Сначала покажи, как ты умеешь",
        "Сначала докажи, что ты не лентяй",
        "Хоть пару минут без просьб",
        "Сначала ты, потом Боря"
    };
    public static boolean firstMinuteOnPrepWall;
    private static final boolean ON_PREP_WALL = System.getProperty("fabric-api.gametest") != null;
    static final String DEEPER_IN_MINE = "Мы глубоко в шахте";

    private Wheel() {
    }

    public static BoryaEntity nearest2(ServerPlayer player) {
        return player.serverLevel()
            .getEntities(ModEntities.BORYA, b -> b.isAlive() && b.distanceToSqr(player) <= 16384.0)
            .stream()
            .min(Comparator.comparingDouble(player::distanceToSqr))
            .orElse(null);
    }

    public static BlockPos bed(ServerPlayer player, long look) {
        if (look == Long.MIN_VALUE) {
            return null;
        }

        BlockPos where = BlockPos.of(look);
        ServerLevel world3 = player.serverLevel();
        if (world3.isLoaded(where) && !(player.getEyePosition().distanceTo(where.getCenter()) > 6.0)) {
            BlockState s = world3.getBlockState(where);
            if (!(s.getBlock() instanceof BedBlock)) {
                return null;
            } else {
                return s.getValue(BedBlock.PART) == BedPart.HEAD ? where : where.relative((Direction)s.getValue(BedBlock.FACING));
            }
        } else {
            return null;
        }
    }

    public static List<WheelShow.Answer> answer(ServerPlayer player, BoryaEntity borya, BlockPos bed) {
        List<WheelShow.Answer> answer = new ArrayList<>();
        if (borya.perished()) {
            String unavailable = borya.revivalUnavailable(player);
            answer.add(new WheelShow.Answer("оживить", "Воскресить", unavailable.isEmpty(), unavailable));
            return answer;
        }
        String wait = wait(borya);
        // Идёт за другим, кто его позвал: тебе - «Иди за мной», позовёшь - пойдёт за тобой (звать может любой)
        if (borya.switched("ходить за мной") && !borya.followsOther(player)) {
            boolean locked = borya.mine().locked();
            boolean far = borya.behindMeFar();
            if (far) {
                boolean sleep = borya.isSleeping();
                boolean FAINT = borya.inFaint();
                boolean WALLED = borya.walled() != null;
                answer.add(
                    new WheelShow.Answer(
                        "домой",
                        "Иди домой",
                        !locked && !sleep && !FAINT && !WALLED && wait.isEmpty(),
                        locked ? "Сначала выйдите из шахты" : (WALLED ? "Боря замурован" : (FAINT ? "Боря в обмороке" : (sleep ? "Боря спит" : wait))),
                        INTERACTION
                    )
                );
            } else {
                answer.add(
                    new WheelShow.Answer("не_ходи", "Можешь не ходить за мной", !locked && wait.isEmpty(), locked ? "Сначала выйдите из шахты" : wait, INTERACTION)
                );
            }
        } else if (!Appearance.firstBottom(borya.level())) {
            boolean sleep = borya.isSleeping();
            boolean FAINT = borya.inFaint();
            boolean refused = Tiredness.rested(borya) && borya.tired().refusalBehindMe() && Sleep.existsWhereLieDown(borya);
            boolean angry = borya.angry() && borya.angryRefusal();
            boolean conduct = borya.conduct() == BoryaEntity.SeeOff.CONDUCT;
            boolean asked3 = !wait.isEmpty();
            boolean WALLED = borya.walled() != null;
            // Он в шахте вместе с позвавшим: кнопка заперта и для других, пока оба не выйдут
            boolean lockedOther = borya.switched("ходить за мной") && borya.mine().locked();
            answer.add(
                new WheelShow.Answer(
                    "иди",
                    "Иди за мной",
                    !sleep && !FAINT && !refused && !angry && !conduct && !asked3 && !WALLED && !lockedOther,
                    WALLED
                        ? "Боря замурован"
                        : (
                            FAINT
                                ? "Боря в обмороке"
                                : (sleep ? "Боря спит" : (angry ? "Боря злится" : (refused ? "Боря без сил" : (conduct ? "Боря и так рядом" : (lockedOther ? "Сначала выйдите из шахты" : wait)))))
                        ),
                    INTERACTION
                )
            );
        }

        if (borya.guidingHome()) {
            answer.add(new WheelShow.Answer(STOP_GUIDING, "Хватит вести", true, ""));
        } else {
            HomeMemory.Home homeTarget = LeadHome.homeTarget(borya);
            if (homeTarget != null) {
                boolean farOffFromHome = Math.hypot(player.getX() - homeTarget.x(), player.getZ() - homeTarget.z()) > 16.0
                    || !WalkerEntity.choice(player.level(), player.blockPosition());
                if (farOffFromHome) {
                    boolean sleep = borya.isSleeping();
                    boolean FAINT = borya.inFaint();
                    boolean WALLED = borya.walled() != null;
                    answer.add(
                        new WheelShow.Answer(
                            LEAD_HOME,
                            "Выведи нас домой",
                            !sleep && !FAINT && !WALLED && wait.isEmpty(),
                            WALLED ? "Боря замурован" : (FAINT ? "Боря в обмороке" : (sleep ? "Боря спит" : wait)),
                            INTERACTION
                        )
                    );
                }
            }
        }

        // Что с походом в шахту: строка без действия
        String mineStatus = borya.ownMine().status();
        if (!mineStatus.isEmpty()) {
            answer.add(new WheelShow.Answer(MINE_STATUS, mineStatus, false, ""));
        }

        // Закончить поход может любой игрок: и подготовку (дождь, кирка, факелы), и сам поход, пока он не идёт назад
        if (borya.ownMine().canFinish()) {
            answer.add(new WheelShow.Answer(MINE_FINISH, "Закончить вылазку", true, ""));
        }

        if (borya.ownMine().requestingTorches()) {
            boolean hasTorches = player.getInventory().countItem(net.minecraft.world.item.Items.TORCH) > 0;
            answer.add(new WheelShow.Answer("шахта_факелы_дам", "Держи факелы", hasTorches, hasTorches ? "" : "У тебя нет факелов"));
            answer.add(new WheelShow.Answer("шахта_факелы_нет", "Нет факелов", true, ""));
        }

        if (Pickaxe.can() && borya.mine().locked()) {
            boolean exists = !borya.pickaxe().own2(borya).isEmpty();
            boolean sleep = borya.isSleeping();
            boolean FAINT = borya.inFaint();
            answer.add(
                new WheelShow.Answer(
                    "отдай_руду",
                    "Отдай мне руду",
                    exists && !sleep && !FAINT && wait.isEmpty(),
                    FAINT ? "Боря в обмороке" : (sleep ? "Боря спит" : (!exists ? "У Бори нет руды" : wait)),
                    INTERACTION
                )
            );
        }

        Jewellery.wheel(player, borya, answer, wait);
        DungeonLoot.wheel(player, borya, answer, wait);
        DiaryBook.wheel(player, borya, answer, wait);
        PitFill.wheel(player, borya, answer, wait);

        if (borya.isSleeping()) {
            String cannot = player.distanceTo(borya) > 4.0 ? "Подойди к нему" : wait;
            answer.add(new WheelShow.Answer("разбудить", "Разбудить Борю", cannot.isEmpty(), cannot, INTERACTION));
        }

        if (bed != null) {
            HomeMemory.Home home = borya.home().home();
            String cannot = "";
            boolean nearHome = home != null
                && Math.hypot(bed.getX() + 0.5 - home.x(), bed.getZ() + 0.5 - home.z()) <= 28.0;
            if (home == null) {
                cannot = "Дома нет";
            } else if (!BoryaBed.inHome(home, bed) && !nearHome) {
                cannot = "Кровать не в доме";
            } else if (BoryaBed.campBed(player.serverLevel().getBlockState(bed))) {
                cannot = "Это спальник или гамак";
            } else if (bed.equals(borya.bed().where())) {
                cannot = "Она и так его";
            } else {
                cannot = wait;
            }

            answer.add(new WheelShow.Answer("кровать", "Это твоя кровать", cannot.isEmpty(), cannot, HOME_FOLDER));
        }

        GoToBlock.wheel(player, borya, answer, wait);
        HouseWalk.wheel(borya, answer);
        borya.homeRepair().wheel(borya, player, answer);

        HomeMemory.Question homeQuestion = borya.home().question(player.serverLevel().getGameTime());
        if (homeQuestion != HomeMemory.Question.NO) {
            boolean relocation = homeQuestion == HomeMemory.Question.MOVE_HOUSE;
            answer.add(new WheelShow.Answer("дом_да", relocation ? "Да, теперь живём тут" : "Насовсем, это наш дом", true, ""));
            answer.add(new WheelShow.Answer("дом_времянка", relocation ? "Нет, это времянка" : "Просто времянка", true, ""));
        } else {
            BlockPos craftingTable = craftingTableNearby(player);
            if (craftingTable != null) {
                HomeMemory.Home currentHome = borya.home().primaryHome();
                boolean alreadyHome = currentHome != null
                    && BoryaBed.inHome(currentHome, craftingTable)
                    && BoryaBed.inHome(currentHome, player.blockPosition())
                    && (bed == null || BoryaBed.inHome(currentHome, bed));
                if (!alreadyHome) {
                    answer.add(new WheelShow.Answer("наш_дом", "Это наш дом", wait.isEmpty(), wait, HOME_FOLDER));
                }
            }
        }

        XaeroWaypoint.wheel(borya, answer);

        int skillPoints = (BoryaProgress.existsOnPrepWhatSpend() ? BoryaProgress.points() : 0)
            + (FightProgress.existsOnPrepWhatSpend() ? FightProgress.points() : 0)
            + (MineProgress.existsOnPrepWhatSpend() ? MineProgress.points() : 0)
            + (BranchPoints.existsOnPrepWhatSpend(OpenSkills.GARDEN) ? BranchPoints.points(OpenSkills.GARDEN) : 0)
            + (BranchPoints.existsOnPrepWhatSpend(OpenSkills.HERD) ? BranchPoints.points(OpenSkills.HERD) : 0)
            + (BuildingProgress.existsOnPrepWhatSpend() ? BuildingProgress.points() : 0);
        answer.add(new WheelShow.Answer("навыки", skillText(player, skillPoints), true, ""));

        String iWillGo = borya.home().home() != null ? "Провожу" : "Пошли";
        if (net.donila.friend.module.pingwheel.PingWheelModule.hasOreOffer(borya, player)) {
            answer.add(new WheelShow.Answer("pingwheel_ore_yes", net.donila.friend.talk.PlayerLanguage.tr(player, "Пойдём к руде"), true, ""));
            answer.add(new WheelShow.Answer("pingwheel_ore_no", net.donila.friend.talk.PlayerLanguage.tr(player, "Пропустим руду"), true, ""));
        }
        if (borya.mine().waitAnswer()) {
            answer.add(new WheelShow.Answer("шахта_пошли", "Пошли", true, ""));
            answer.add(new WheelShow.Answer("шахта_нет", "Нет", true, ""));
        }

        if (borya.conduct() == BoryaEntity.SeeOff.ASKED) {
            answer.add(new WheelShow.Answer("провожу", iWillGo, true, ""));
            answer.add(new WheelShow.Answer("не_провожу", "Нет", true, ""));
        } else if (Foe.inBurrow(borya) && player.level().isNight() && player.distanceTo(borya) <= 6.0) {
            answer.add(new WheelShow.Answer("провожу", iWillGo, wait.isEmpty(), wait));
        }

        if (borya.gear().wait2()) {
            answer.add(new WheelShow.Answer("снаряжение_пока", borya.gear().waitArmor() ? "Пока так" : "Пока кулаками", true, ""));
        }

        if (borya.hunger().waitAnswer()) {
            answer.add(new WheelShow.Answer("еда_нет", "Нет", true, ""));
        }

        if (borya.stockTree().waitYourAnswer()) {
            answer.add(new WheelShow.Answer("верстак_покажу", "Сейчас покажу", true, ""));
            answer.add(new WheelShow.Answer("верстак_где_хочешь", "Ставь где хочешь", true, ""));
        }

        if (borya.throwName2().trashNearby(player, borya)) {
            answer.add(new WheelShow.Answer("это_тебе", "Это тебе", wait.isEmpty(), wait, INTERACTION));
        }

        firewood(player, borya, answer, wait);
        MineOrderTask.wheel(player, borya, answer, wait);
        Orders.wheel(player, borya, answer);
        RecoveryModule.answers(player, borya, answer);
        return answer;
    }

    static String wait(BoryaEntity borya) {
        return waitAnswer(borya) ? "Сначала ответь Боре" : (borya.stockTree().showWait() ? "Сначала покажи место" : "");
    }

    public static boolean waitAnswer(BoryaEntity borya) {
        Request r2 = borya.firewood();
        if (r2 != null && !r2.question.isEmpty() && r2.answer.isEmpty() && r2.waitTo > 0L && borya.level().getGameTime() >= r2.waitTo) {
            r2.question = "";
            r2.waitTo = -1L;
        }
        return borya.conduct() == BoryaEntity.SeeOff.ASKED
            || r2 != null && !r2.question.isEmpty() && r2.answer.isEmpty()
            || borya.gear().wait2()
            || borya.hunger().waitAnswer()
            || borya.mine().waitAnswer()
            || borya.stockTree().waitYourAnswer();
    }

    private static void firewood(ServerPlayer player, BoryaEntity borya, List<WheelShow.Answer> answer, String wait) {
        Request r2 = borya.firewood();
        if (r2 != null && r2.go2() && !r2.oneself) {
            answer.add(
                new WheelShow.Answer(
                    "дерево",
                    "Добудь дерева",
                    !r2.alreadySay && wait.isEmpty(),
                    r2.alreadySay ? "Отстань от Бори, он и так уже это делает" : wait,
                    "Поручения…"
                )
            );
            answer.add(r2.help ? new WheelShow.Answer("дрова_не_надо", "Не надо", true, "") : new WheelShow.Answer("дрова_хватит", "Хватит", true, ""));
            if ("топор".equals(r2.question)) {
                answer.add(new WheelShow.Answer("дрова_руками", "Руби руками", true, ""));
            }

            if ("твоё".equals(r2.question)) {
                answer.add(new WheelShow.Answer("дрова_можно", "Можно рубить", true, ""));
                answer.add(new WheelShow.Answer("дрова_нельзя", "Не трогай", true, ""));
            }

            inMine(borya, answer, conduct(borya), wait);
            household(borya, answer, conduct(borya), wait);
        } else {
            String refusal = borya.firewoodRefusal();
            String conduct = conduct(borya);
            String cannot = !early(borya, 0).isEmpty()
                ? early(borya, 0)
                : (
                    !conduct.isEmpty()
                        ? conduct
                        : (
                            borya.mine().deeper(borya)
                                ? "Мы глубоко в шахте"
                                : (
                                    borya.mine().locked()
                                        ? "Сначала выйдите из шахты"
                                        : (
                                            borya.walled() != null
                                                ? "Боря замурован"
                                                : (
                                                    borya.inFaint()
                                                        ? "Боря в обмороке"
                                                        : (
                                                            borya.isSleeping()
                                                                ? "Боря спит"
                                                                : (
                                                                    borya.angry() && borya.angryRefusal()
                                                                        ? "Боря злится"
                                                                        : (
                                                                            "дождь".equals(refusal)
                                                                                ? "Идёт дождь"
                                                                                : ("устал".equals(refusal) ? "Боря устал" : wait)
                                                                        )
                                                                )
                                                        )
                                                )
                                        )
                                )
                        )
                );
            int tier = Axes.tierBy(borya);
            if (cannot.isEmpty() && tier >= 4) {
                for (int howMany : tier >= 5 ? new int[]{16, 32, 64, 128} : new int[]{16, 32, 64}) {
                    answer.add(new WheelShow.Answer("дерево:" + howMany, String.valueOf(howMany), true, "", "Поручения…/Добудь дерева"));
                }

                answer.add(food2(borya, conduct, wait));
                inMine(borya, answer, conduct, wait);
                household(borya, answer, conduct, wait);
            } else {
                answer.add(new WheelShow.Answer("дерево", "Добудь дерева", cannot.isEmpty(), cannot, "Поручения…"));
                answer.add(food2(borya, conduct, wait));
                inMine(borya, answer, conduct, wait);
                household(borya, answer, conduct, wait);
            }

            if (cannot.isEmpty()) {
                ChopHere.answers(player, answer);
            }
        }
    }

    // «Поработай на грядках» / «Покорми зверей»: идти за игроком (дело старше рангом) он перестаёт, как при заказе.
    private static void stopFollowingForAsk(BoryaEntity borya) {
        if (borya.switched("ходить за мной")) {
            borya.flip("ходить за мной", false);
            McFriend.LOGGER.info("Боря: колесо — просьба поработать: «Иди за мной» снято");
        }
    }

    private static void household(BoryaEntity borya, List<WheelShow.Answer> answer, String conduct, String wait) {
        String occupied = !conduct.isEmpty()
            ? conduct
            : (borya.walled() != null
                ? "Боря замурован"
                : (borya.inFaint()
                    ? "Боря в обмороке"
                    : (borya.isSleeping()
                        ? "Боря спит"
                        : (borya.angry() && borya.angryRefusal() ? "Боря злится" : wait))));
        String cannotGardenBeds = !OpenSkills.garden() ? "Открой навык «Грядки»" : occupied;
        String cannotBeast = !OpenSkills.husbandry() ? "Открой навык «Звери»" : occupied;
        answer.add(new WheelShow.Answer(HELP_BED, "Поработай на грядках", cannotGardenBeds.isEmpty(), cannotGardenBeds, ASKED));
        answer.add(new WheelShow.Answer(HELP_BEAST, "Покорми зверей", cannotBeast.isEmpty(), cannotBeast, ASKED));
    }

    private static void inMine(BoryaEntity borya, List<WheelShow.Answer> answer, String conduct, String wait) {
        if (MineProgress.take("сам")) {
            String cannot = !conduct.isEmpty() ? conduct : inMineCannot(borya);
            if (cannot.isEmpty()) {
                cannot = borya.ownMine().waitRain() ? "Пойдёт после дождя" : (borya.ownMine().preparing() ? "Готовится к шахте" : wait);
            }

            if (cannot.isEmpty()) {
                String folder = "Поручения…/Сходи в шахту";
                answer.add(new WheelShow.Answer("в_шахту:все", "За разной рудой", true, "", folder));
                String cannotMineIron = !OwnMine.hasIronMiningPick(borya) ? "Нужна каменная кирка или лучше" : "";
                answer.add(new WheelShow.Answer("в_шахту:верх", "За углём и железом", cannotMineIron.isEmpty(), cannotMineIron, folder));
                String cannotMineDiamonds = "";
                if (Pickaxe.tierPickaxe() < 3) {
                    cannotMineDiamonds = "Нужен навык железной кирки";
                } else if (!OwnMine.hasDiamondMiningPick(borya) && !OwnMine.canCraftIronPickaxe(borya)) {
                    cannotMineDiamonds = "Нужна железная кирка или 3 слитка дома";
                }
                answer.add(new WheelShow.Answer("в_шахту:алмазы", "За алмазами", cannotMineDiamonds.isEmpty(), cannotMineDiamonds, folder));
            } else {
                answer.add(new WheelShow.Answer("в_шахту", "Сходи в шахту", false, cannot, "Поручения…"));
            }
        }
    }

    public static String inMineCannot(BoryaEntity borya) {
        String conduct = conduct(borya);
        return !conduct.isEmpty()
            ? conduct
            : (
                borya.mine().locked()
                    ? "Сначала выйдите из шахты"
                    : (
                        borya.walled() != null
                            ? "Боря замурован"
                            : (
                                borya.inFaint()
                                    ? "Боря в обмороке"
                                    : (
                                        borya.isSleeping()
                                            ? "Боря спит"
                                            : (
                                                borya.angry()
                                                    ? "Боря злится"
                                                    : (
                                                        borya.ownMine().inTrip()
                                                            ? "Боря и так уже это делает"
                                                            : (
                                                                !borya.existsPickaxe()
                                                                    ? "У Бори нет кирки"
                                                                    : (
                                                                        Tiredness.tired(borya)
                                                                            ? "Боря устал"
                                                                            : (borya.getHealth() <= borya.getMaxHealth() / 2.0F ? "Боря ранен" : "")
                                                                    )
                                                            )
                                                    )
                                            )
                                    )
                            )
                    )
            );
    }

    private static boolean inMineBegan(ServerPlayer player, BoryaEntity borya, OwnMine.Goal goals2) {
        setOff(borya, player.getUUID(), player, goals2);
        return true;
    }

    // Кирка, дождь и факелы, потом дорога - одинаково после колеса, после дождя и после новой кирки.
    // player - с кем говорить, null, если того, кто просил, рядом нет.
    // По мотивам Velcheor137/borya_ai 1177f1a (Wheel.setOff, код DoNila).
    public static void setOff(BoryaEntity borya, UUID whose, ServerPlayer player, OwnMine.Goal goals2) {
        ServerLevel world3 = (ServerLevel)borya.level();
        if (Colonies.mineClosedTo(borya, whose)) {
            borya.said().forgets(Lines.COLONY_CLOSED);
            if (player != null) {
                borya.answer2(Lines.COLONY_CLOSED, player);
            } else {
                Remark.say2(borya, Lines.COLONY_CLOSED, null);
            }
            McFriend.LOGGER.info("Боря: в шахту — земля колонии закрыта тому, кто просит: не иду");
            return;
        }
        if (goals2 == OwnMine.Goal.DIAMOND && !OwnMine.hasDiamondMiningPick(borya)) {
            if (OwnMine.canCraftIronPickaxe(borya)) {
                // Шёл за игроком - если поход так и не начнётся, снова пойдёт (OwnMine.followAgain)
                boolean following = borya.switched("ходить за мной");
                borya.flip("ходить за мной", false);
                borya.ownMine().waitForPickaxe(whose, world3.getGameTime(), goals2, following);
                borya.bubble().say2("Сейчас сделаю железную кирку и пойду за алмазами!");
                McFriend.LOGGER.info("Боря: в шахту — «За алмазами» без железной кирки, но дома/в сумке есть слитки: скрафчу и пойду");
                return;
            }
            borya.bubble().say2("Для алмазов нужна железная кирка или хотя бы 3 слитка железа дома.");
            return;
        }
        // Без каменной кирки кнопка в колесе серая; здесь - если кирку потеряли до выхода (после дождя, у сундука с факелами)
        if (goals2 == OwnMine.Goal.TOP && !OwnMine.hasIronMiningPick(borya)) {
            borya.bubble().say2("Без каменной кирки железо не добыть, так не пойду.");
            McFriend.LOGGER.info("Боря: в шахту — «За углём и железом» без каменной кирки или лучше: не иду");
            return;
        }
        if (Wood.rain(world3, borya)) {
            borya.ownMine().afterRain(whose, world3.getGameTime(), goals2);
            if (player != null) {
                borya.answer2(Lines.SELF_IN_MINE_AFTER_RAIN, player);
            }
            McFriend.LOGGER.info("Боря: в шахту в дождь не иду: подожду и пойду сам, когда кончится");
            return;
        }
        if (!OwnMine.prepareTorchesFromBag(borya)) {
            BlockPos chest = OwnMine.findTorchChest(borya);
            if (chest != null) {
                borya.ownMine().fetchTorches(whose, world3.getGameTime(), chest, goals2);
                borya.bubble().say2("Сейчас возьму факелы из сундука и пойду в шахту!");
                McFriend.LOGGER.info("Боря: в шахту — иду к сундуку {} за факелами", chest.toShortString());
                return;
            }
            // Немного факелов при нём есть (меньше половины от OwnMine.TORCHES) - идёт с ними, не выпрашивает
            if (OwnMine.carriedTorchCount(borya) < OwnMine.TORCHES_FEW && player != null && player.distanceTo(borya) <= 24.0) {
                borya.ownMine().requestTorches(borya, player, goals2);
                return;
            }
        }
        inMineIWillGo(borya, whose, world3.getGameTime(), goals2);
        if (player != null) {
            borya.answer2(Lines.SELF_IN_MINE_GO, player);
        }
    }

    public static void inMineIWillGo(BoryaEntity borya, UUID whose, long now2) {
        inMineIWillGo(borya, whose, now2, OwnMine.Goal.ALL);
    }

    public static void inMineIWillGo(BoryaEntity borya, UUID whose, long now2, OwnMine.Goal goals2) {
        boolean behindMe = borya.switched("ходить за мной");
        if (behindMe) {
            borya.flip("ходить за мной", false);
        }

        OwnMine sh = borya.ownMine();
        if (sh.exists()) {
            double to = Math.hypot(sh.entrance().getX() + 0.5 - borya.getX(), sh.entrance().getZ() + 0.5 - borya.getZ());
            if (to > 200.0) {
                McFriend.LOGGER.info("Боря: своя шахта осталась далеко ({} бл, вход {}): выкопаю новую", (int)to, sh.entrance().toShortString());
                sh.forgets();
            }
        }

        int norm = OwnMine.norm(MineProgress.levelN(), MineProgress.LAST);
        sh.began2(whose, now2, norm, behindMe, goals2);
        McFriend.LOGGER.info("Боря: колесо — «Сходи в шахту» ({}): норма {} блоков руды, своя шахта {}", goals2, norm, sh.exists() ? "есть" : "ещё не выкопана");
    }

    private static WheelShow.Answer food2(BoryaEntity borya, String conduct, String wait) {
        String cannot = !early(borya, 1).isEmpty()
            ? early(borya, 1)
            : (
                !conduct.isEmpty()
                    ? conduct
                    : (
                        borya.mine().deeper(borya)
                            ? "Мы глубоко в шахте"
                            : (
                                borya.mine().locked()
                                    ? "Сначала выйдите из шахты"
                                    : (
                                        borya.walled() != null
                                            ? "Боря замурован"
                                            : (
                                                borya.inFaint()
                                                    ? "Боря в обмороке"
                                                    : (
                                                        borya.isSleeping()
                                                            ? "Боря спит"
                                                            : (
                                                                borya.angry() && borya.angryRefusal()
                                                                    ? "Боря злится"
                                                                    : (
                                                                        "дождь".equals(borya.foodRefusal())
                                                                            ? "Идёт дождь"
                                                                            : (
                                                                                "устал".equals(borya.foodRefusal())
                                                                                    ? "Боря устал"
                                                                                    : (borya.foundFood() != null ? "Боря и так уже это делает" : wait)
                                                                            )
                                                                    )
                                                            )
                                                    )
                                            )
                                    )
                            )
                    )
            );
        return new WheelShow.Answer("еды", "Найди еды", cannot.isEmpty(), cannot, "Поручения…");
    }

    private static String conduct(BoryaEntity borya) {
        return borya.conduct() != BoryaEntity.SeeOff.ASKED && !borya.mine().waitAnswer()
            ? (borya.conduct() == BoryaEntity.SeeOff.CONDUCT ? "Сначала проводи Борю" : "")
            : "Сначала ответь Боре";
    }

    static String early(BoryaEntity borya, int which) {
        return (!ON_PREP_WALL || firstMinuteOnPrepWall) && borya.level() instanceof ServerLevel world3 && world3.getGameTime() < 3600L ? signature(world3.getSeed(), which) : "";
    }

    public static String signature(long GRAIN, int which) {
        return REQUEST_WORD_EARLY[Math.floorMod(Long.hashCode(GRAIN) + which, REQUEST_WORD_EARLY.length)];
    }

    private static boolean firewoodBegan(ServerPlayer player, BoryaEntity borya, int choice) {
        return firewoodBegan(player, borya, choice, null);
    }

    // area - «Руби тут»: рубить только в этом месте (choice 0 - пока там есть деревья).
    private static boolean firewoodBegan(ServerPlayer player, BoryaEntity borya, int choice, BlockPos area) {
        if (borya.walled() != null) {
            return true;
        }

        Request r2 = borya.firewood();
        if (r2 != null && r2.go2() && !r2.oneself) {
            r2.alreadySay = true;
            borya.answer2(r2.help ? Lines.FIREWOOD_ALREADY_HELP : Lines.FIREWOOD_ALREADY, player);
            return true;
        }

        if (Foe.nearbyDangerous(borya)) {
            borya.answer2(Lines.FIGHT_DANGEROUS, player, Foe.toneRefusal(borya));
            McFriend.LOGGER.info("Боря: колесо — «Добудь дерева», а рядом злой: сейчас опасно");
            return true;
        }

        if (borya.angry()) {
            borya.angryRefusal(borya.hurtTo());
            borya.grumbling2(
                borya.angryBehindWall()
                    ? Lines.WALLED_FIREWOOD_ANGRY
                    : (
                        borya.angryBehindMines()
                            ? Lines.MINES_FIREWOOD_ANGRY
                            : (borya.angryBehindFurnace() ? Lines.FURNACE_FIREWOOD_ANGRY : (borya.angryBehindWater() ? Lines.WATER_FIREWOOD_ANGRY : Lines.FIREWOOD_ANGRY))
                    ),
                Set.of(),
                player
            );
            McFriend.LOGGER.info("Боря: колесо — «Добудь дерева», а он злится: не пойду");
            return true;
        }

        if (Tiredness.tired(borya)) {
            borya.answer2(Lines.FIREWOOD_WITHOUT_STRENGTH, player);
            borya.firewoodRefusal("устал");
            McFriend.LOGGER.info("Боря: колесо — «Добудь дерева», а сил нет: пока не отдохнёт, кнопка серая");
            return true;
        }

        ServerLevel world3 = player.serverLevel();
        if (Wood.rain(world3, borya)) {
            borya.answer2(Lines.FIREWOOD_RAIN, player);
            borya.firewoodRefusal("дождь");
            McFriend.LOGGER.info("Боря: колесо — «Добудь дерева», а на улице дождь: до конца дождя кнопка серая");
            return true;
        }

        boolean oldInChest = r2 != null && r2.step2 == Request.Step.REPORT && r2.inChest > 0;
        Request newName;
        if (r2 != null && r2.oneself) {
            newName = r2;
            Wood.oneselfIntoYours(borya, r2, player, choice);
        } else {
            newName = new Request(player.getUUID(), player.blockPosition());
            newName.choice = choice;
        }

        if (area != null) {
            newName.area(area, Request.AREA_RADIUS, choice == 0);
            if (choice == 0) {
                int tier = newName.hand ? 0 : Axes.tierBy(borya);
                newName.howMany = Math.max(Axes.howMany(tier, 64), Axes.howMany(tier, 128));
            }

            McFriend.LOGGER.info("Боря: колесо — «Руби тут» {} у {}, радиус {}", new Object[]{choice == 0 ? "всё" : choice, area.toShortString(), Request.AREA_RADIUS});
        }

        newName.behindMe = borya.switched("ходить за мной");
        if (newName.behindMe) {
            borya.flip("ходить за мной", false);
        }

        borya.firewood(newName);
        if (oldInChest) {
            borya.answer2(Lines.FIREWOOD_STILL_A_IN_CHEST, player);
        } else if (!Wood.willAskedAxe(borya) && (world3.isDay() || !borya.answer2(Lines.FIREWOOD_NIGHTS, player))) {
            borya.answer2(Lines.FIREWOOD_GO, player);
        }

        McFriend.LOGGER.info("Боря: колесо — «Добудь дерева»{}", choice > 0 ? " (" + choice + ")" : "");
        return true;
    }

    private static boolean foodBegan(ServerPlayer player, BoryaEntity borya) {
        if (borya.walled() != null) {
            return true;
        }

        if (borya.angry()) {
            borya.angryRefusal(borya.hurtTo());
            borya.grumbling2(
                borya.angryBehindWall()
                    ? Lines.FOUND_ANGRY_WALL
                    : (
                        borya.angryBehindMines()
                            ? Lines.FOUND_ANGRY_MINES
                            : (borya.angryBehindFurnace() ? Lines.FOUND_ANGRY_FURNACE : (borya.angryBehindWater() ? Lines.FOUND_ANGRY_WATER : Lines.FOUND_ANGRY_HIT))
                    ),
                Set.of(),
                player
            );
            McFriend.LOGGER.info("Боря: колесо — «Найди еды», а он злится: не пойду");
            return true;
        }

        ServerLevel world3 = player.serverLevel();
        if (Wood.rain(world3, borya)) {
            borya.answer2(Lines.FOUND_RAIN, player, Set.of("охота"));
            borya.foodRefusal("дождь");
            McFriend.LOGGER.info("Боря: колесо — «Найди еды», а на улице дождь: не пойду, до конца дождя кнопка серая");
            return true;
        }

        if (Tiredness.tired(borya)) {
            borya.answer2(Lines.FOUND_TIRED, player, Set.of("охота"));
            borya.foodRefusal("устал");
            McFriend.LOGGER.info("Боря: колесо — «Найди еды», а сил нет: пока не отдохнёт, кнопка серая");
            return true;
        }

        boolean behindMe = borya.switched("ходить за мной");
        if (behindMe) {
            borya.flip("ходить за мной", false);
        }

        borya.foundFood(player.getUUID(), world3.getGameTime(), behindMe);
        borya.answer2(Lines.FOUND_GO, player, Set.of("охота"));
        McFriend.LOGGER.info("Боря: колесо — «Найди еды»");
        return true;
    }

    /** Подпись пункта «Навыки» на языке игрока; если есть непотраченные очки, дописываются в скобках. */
    private static String skillText(ServerPlayer player, int points) {
        return points > 0 ? String.format(Locale.ROOT, PlayerLanguage.tr(player, "Навыки (+%d)"), points) : PlayerLanguage.tr(player, "Навыки");
    }

    /**
     * Для какого Бори игрок открыл колесо: выбор идёт ему, даже если к моменту клика ближе стал другой Боря
     * (только при 2+ Борях). Без открытия (проверки) или спустя OPENED_FOR_TICKS - снова ближайший.
     */
    private static final Map<UUID, Opened> OPENED_FOR = new HashMap<>();
    private static final long OPENED_FOR_TICKS = 2400L;

    private record Opened(UUID borya, long time) {
    }

    private static BoryaEntity openedFor(ServerPlayer player) {
        Opened opened = OPENED_FOR.get(player.getUUID());
        if (opened != null && player.serverLevel().getGameTime() - opened.time() <= OPENED_FOR_TICKS
            && player.serverLevel().getEntity(opened.borya()) instanceof BoryaEntity borya
            && borya.isAlive() && borya.distanceToSqr(player) <= 16384.0) {
            return borya;
        }
        return nearest2(player);
    }

    public static void opens2(ServerPlayer player, WheelAsk requestWord) {
        BoryaEntity borya = nearest2(player);
        if (borya == null) {
            OPENED_FOR.remove(player.getUUID());
            BoryaEntity far = BoryaWindowServer.whose(player);
            if (far == null) {
                player.displayClientMessage(Component.literal(PlayerLanguage.tr(player, "Бори в этом мире нет")), true);
            } else {
                List<WheelShow.Answer> answer = new ArrayList<>();
                int skillPoints = (BoryaProgress.existsOnPrepWhatSpend() ? BoryaProgress.points() : 0)
                    + (FightProgress.existsOnPrepWhatSpend() ? FightProgress.points() : 0)
                    + (MineProgress.existsOnPrepWhatSpend() ? MineProgress.points() : 0)
                    + (BranchPoints.existsOnPrepWhatSpend(OpenSkills.GARDEN) ? BranchPoints.points(OpenSkills.GARDEN) : 0)
                    + (BranchPoints.existsOnPrepWhatSpend(OpenSkills.HERD) ? BranchPoints.points(OpenSkills.HERD) : 0)
                    + (BuildingProgress.existsOnPrepWhatSpend() ? BuildingProgress.points() : 0);
                answer.add(new WheelShow.Answer("навыки", skillText(player, skillPoints), true, ""));
                net.donila.friend.task.BoryaTeleport.wheel(player, far, answer);
                Platform.get().sendToPlayer(player, new WheelShow(far.getName().getString(), answer, Long.MIN_VALUE));
            }
        } else {
            OPENED_FOR.put(player.getUUID(), new Opened(borya.getUUID(), player.serverLevel().getGameTime()));
            BlockPos bed = bed(player, requestWord.look());
            PitFill.opened(player, requestWord.look());
            // Не кровать, а хранилище под прицелом - его место едет в том же поле (PawWheel).
            BlockPos box = bed == null ? PawWheel.looked(player, requestWord.look()) : null;
            List<WheelShow.Answer> answer = answer(player, borya, bed);
            PawWheel.answers(player, borya, box, answer);
            BlockPos look = bed != null ? bed : box;
            Platform.get().sendToPlayer(
                player, new WheelShow(borya.getName().getString(), answer, look == null ? Long.MIN_VALUE : look.asLong())
            );
        }
    }

    public static boolean choice(ServerPlayer player, WheelPick choice) {
        String id = choice.id();
        if ("пассив".equals(id)) {
            ActiveSearch.togglePassive(player);
            return true;
        }
        if ("актив".equals(id)) {
            ActiveSearch.toggle(player);
            return true;
        }
        // Far-wheel items: Borya is not near, so before the lookup below.
        if (net.donila.friend.task.BoryaTeleport.wheelChoice(player, id)) {
            return true;
        }

        BoryaEntity borya = openedFor(player);
        if (borya == null) {
            return false;
        }

        if (PawWheel.isChoice(id)) {
            return PawWheel.choice(player, borya, PawWheel.looked(player, choice.bed()), id);
        }

        BlockPos bed = choice.bed() == Long.MIN_VALUE ? null : bed(player, choice.bed());
        WheelShow.Answer answer = answer(player, borya, bed).stream().filter(o -> o.id().equals(choice.id())).findFirst().orElse(null);
        if (answer != null && answer.may()) {
            if (GoToBlock.isChoice(answer.id())) return GoToBlock.choice(player, borya, answer.id());
            if (HouseWalk.isChoice(answer.id())) return HouseWalk.choice(player, borya, answer.id());
            if (HomeRepair.isChoice(answer.id())) return borya.homeRepair().choice(borya, player, answer.id());
            if (RecoveryModule.isChoice(answer.id())) return RecoveryModule.choice(player, borya, answer.id());
            if (Jewellery.TAKE_OFF.equals(answer.id())) return Jewellery.takeOff(borya, player);
            if (MineOrderTask.isChoice(answer.id())) return MineOrderTask.choice(player, borya, answer.id());
            if (DiaryBook.GIVE_BACK.equals(answer.id())) return DiaryBook.giveBack(borya, player);
            if (XaeroWaypoint.WHEEL.equals(answer.id())) return XaeroWaypoint.send(player, borya);
            if (PitFill.isChoice(answer.id())) return PitFill.choice(player, borya, answer.id());
            if (Orders.isChoice(answer.id())) return Orders.choice(player, borya, answer.id());
            if (ChopHere.isChoice(answer.id())) {
                BlockPos area = ChopHere.look(player);
                return area != null && firewoodBegan(player, borya, ChopHere.howMany(answer.id()), area);
            }
            if (DungeonLoot.LOOT.equals(answer.id())) return DungeonLoot.asked(borya, player);
            switch (answer.id()) {
                case "иди":
                    if (borya.mine().cannotBehindByYou() && !OpenSkills.mine()) {
                        borya.said().forgets(Lines.MINE_NOT_USEFUL);
                        borya.grumbling2(Lines.MINE_NOT_USEFUL, Set.of(), player);
                        McFriend.LOGGER.info("Боря: колесо — «Иди за мной», а ты в шахте и навыка шахты нет: не полезу");
                        return true;
                    }

                    if (borya.angry()) {
                        borya.angryRefusal(borya.hurtTo());
                        ResourceLocation ANGRY = borya.angryBehindWall()
                            ? Lines.WALLED_ANGRY
                            : (
                                borya.angryBehindMines()
                                    ? Lines.MINES_ANGRY
                                    : (borya.angryBehindFurnace() ? Lines.FURNACE_ANGRY : (borya.angryBehindWater() ? Lines.WATER_ANGRY : Lines.ANGRY))
                            );
                        borya.said().forgets(ANGRY);
                        borya.grumbling2(ANGRY, Set.of(), player);
                        McFriend.LOGGER.info("Боря: колесо — «Иди за мной», а он злится: не пойду");
                        return true;
                    }

                    if (Tiredness.rested(borya) && Sleep.existsWhereLieDown(borya)) {
                        borya.tired().refusalBehindMe(true);
                        borya.said().forgets(Lines.NOT_I_WILL_GO);
                        Remark.say2(borya, Lines.NOT_I_WILL_GO, null);
                        McFriend.LOGGER.info("Боря: колесо — «Иди за мной», а сил нет: не пойду, пока не отдохну");
                        return true;
                    }

                    if (borya.followsOther(player) && borya.mine().locked()) {
                        McFriend.LOGGER.info("Боря: колесо — «Иди за мной» от {}, а я в шахте с {}: пока оба не выйдем, не перейду",
                            player.getGameProfile().getName(), borya.caller().getGameProfile().getName());
                        return true;
                    }

                    // Дальше он идёт за тем, кто позвал (и после дров, еды и похода в шахту)
                    borya.calledBy(player);
                    if (borya.ownMine().inTrip()) {
                        OwnMine.Expedition trip = borya.ownMine().trip();
                        trip.behindMe = true;
                        if (trip.throwName.isEmpty()) {
                            trip.throwName = "за мной";
                        }

                        borya.answer2(Lines.GO_BEHIND_BY_YOU, player);
                        McFriend.LOGGER
                            .info(
                                "Боря: колесо — «Иди за мной» посреди похода в шахту: поднимусь, отдам, что накопал, и пойду ({} из {})",
                                trip.all2(),
                                trip.norm
                            );
                        return true;
                    }

                    Request r2 = borya.firewood();
                    if (r2 != null && r2.oneself) {
                        Wood.oneselfThrow(borya);
                    } else if (r2 != null && (r2.go2() || r2.step2 == Request.Step.AT_MET)) {
                        r2.behindMe = true;
                        r2.notEarly = -1L;
                        if (r2.step2 == Request.Step.AT_MET) {
                            r2.step2 = Request.Step.FROM_GIVE;
                        }

                        if (r2.throwName.isEmpty() || "топор".equals(r2.throwName)) {
                            r2.throwName = "за мной";
                        }

                        borya.mine().calledOver(borya);
                        borya.answer2(Lines.GO_BEHIND_BY_YOU, player);
                        McFriend.LOGGER.info("Боря: колесо — «Иди за мной» посреди дров: отдам, что успел, и пойду ({}/{})", r2.chopped, r2.howMany);
                        return true;
                    }

                    if (borya.foundFood() != null) {
                        borya.foundFoodCalledOver2();
                        borya.mine().calledOver(borya);
                        borya.answer2(Lines.GO_BEHIND_BY_YOU, player);
                        McFriend.LOGGER.info("Боря: колесо — «Иди за мной» посреди «Найди еды»: отдам, что добыл, и пойду");
                        return true;
                    }

                    borya.cancelGuideHome();
                    borya.flip("ходить за мной", true);
                    borya.mine().calledOver(borya);
                    Remark.say2(borya, borya.bed().carry2() ? Lines.CARRY_A_YOU_CALLED : Lines.GO_BEHIND_BY_YOU, null);
                    break;
                case "домой":
                    borya.cancelGuideHome();
                    borya.flip("ходить за мной", false);
                    borya.stockBlock().release();
                    borya.home2();
                    if (borya.angry()) {
                        borya.said().forgets(Lines.HOME_ANGRY);
                        borya.grumbling2(Lines.HOME_ANGRY, Set.of(), player);
                    } else if (Tiredness.rested(borya)) {
                        borya.answer2(Lines.HOME_WITHOUT_STRENGTH, player);
                    } else {
                        borya.answer2(Lines.HOME_GO, player);
                    }

                    McFriend.LOGGER.info("Боря: колесо — «Иди домой»");
                    break;
                case "не_ходи":
                    borya.cancelGuideHome();
                    borya.flip("ходить за мной", false);
                    borya.stockBlock().release();
                    break;
                case "вести_домой":
                    borya.flip("ходить за мной", false);
                    borya.leadHome(player);
                    McFriend.LOGGER.info("Боря: колесо — «Выведи нас домой»");
                    break;
                case "хватит_вести":
                    borya.cancelGuideHome();
                    borya.bubble().say2("Ладно, дальше сам!");
                    McFriend.LOGGER.info("Боря: колесо — «Хватит вести»");
                    break;
                case "кровать":
                    borya.home().enablePoint(bed);
                    boolean newName = !bed.equals(borya.bed().where());
                    borya.bed().assigned2(borya, bed);
                    if (newName) {
                        Remark.say2(borya, Lines.NEW_BED, null, Set.of("колесом"));
                    }
                    break;
                case "наш_дом":
                    if (!assignHome(player, borya)) {
                        return false;
                    }
                    XaeroWaypoint.send(player, borya);
                    break;
                case "дом_да":
                    borya.home().answerQuestion(borya, true, player.serverLevel().getGameTime());
                    XaeroWaypoint.send(player, borya);
                    break;
                case "дом_времянка":
                    borya.home().answerQuestion(borya, false, player.serverLevel().getGameTime());
                    break;
                case "разбудить":
                    Sleep.wokeHim(borya, player);
                    break;
                case "оживить":
                    borya.startRevival(player);
                    break;
                case "провожу":
                case "не_провожу":
                    borya.answerConduct(answer.id());
                    break;
                case "pingwheel_ore_yes":
                case "pingwheel_ore_no":
                    net.donila.friend.module.pingwheel.PingWheelModule.answerOre(borya, player, "pingwheel_ore_yes".equals(answer.id()));
                    break;
                case "шахта_пошли":
                    // «Пошли» включает «Иди за мной»: идёт за тем, кто ответил
                    borya.calledBy(player);
                    borya.mine().answer(borya, true);
                    break;
                case "шахта_нет":
                    borya.mine().answer(borya, false);
                    break;
                case "отдай_руду":
                    OreForYou.pressed(borya, player);
                    break;
                case HELP_BED:
                    // Как заказы: просьба поработать снимает «Иди за мной», иначе он идёт за тобой, а просьба пропадает.
                    stopFollowingForAsk(borya);
                    borya.askedBed(1200, player.getUUID());
                    McFriend.LOGGER.info("Боря: колесо — «Поработай на грядках»");
                    return true;
                case HELP_BEAST:
                    stopFollowingForAsk(borya);
                    borya.askedBeast(1200, player.getUUID());
                    McFriend.LOGGER.info("Боря: колесо — «Покорми зверей»");
                    return true;
                case "в_шахту":
                case "в_шахту:все":
                    return inMineBegan(player, borya, OwnMine.Goal.ALL);
                case "в_шахту:верх":
                    return inMineBegan(player, borya, OwnMine.Goal.TOP);
                case "в_шахту:алмазы":
                    return inMineBegan(player, borya, OwnMine.Goal.DIAMOND);
                case MINE_FINISH:
                    borya.ownMine().finish(borya, player.serverLevel());
                    return true;
                case "шахта_факелы_дам":
                    borya.ownMine().answerTorchRequest(borya, player, true);
                    return true;
                case "шахта_факелы_нет":
                    borya.ownMine().answerTorchRequest(borya, player, false);
                    return true;
                case "дерево":
                    return firewoodBegan(player, borya, 0);
                case "еды":
                    return foodBegan(player, borya);
                case "дрова_хватит":
                    borya.firewood().throwName = "хватит";
                    break;
                case "дрова_не_надо":
                    borya.firewood().throwName = "не надо";
                    borya.helpNotMust(Chops.series2(player.getUUID()));
                    break;
                case "снаряжение_пока":
                    borya.gear().forNowSo(borya, player);
                    break;
                case "еда_нет":
                    borya.hunger().answerNo(player);
                    break;
                case "верстак_покажу":
                    borya.stockTree().answer2("покажу");
                    break;
                case "верстак_где_хочешь":
                    borya.stockTree().answer2("где хочешь");
                    break;
                case "это_тебе":
                    borya.throwName2().thisYouDat(player, borya);
                    break;
                case "дрова_руками":
                    borya.firewood().answer = "руками";
                    break;
                case "дрова_можно":
                    borya.firewood().answer = "можно";
                    break;
                case "дрова_нельзя":
                    borya.firewood().answer = "нельзя";
                    break;
                case "дрова_отдай":
                    borya.firewood().answer = "отдай";
                    break;
                case "дрова_пусть":
                    borya.firewood().answer = "пусть";
                    break;
                default:
                    if (answer.id().startsWith("дерево:")) {
                        try {
                            return firewoodBegan(player, borya, Integer.parseInt(answer.id().substring("дерево".length() + 1)));
                        } catch (NumberFormatException wrong) {
                            McFriend.LOGGER.info("Боря: колесо — незнакомый пункт «{}»", answer.id());
                            return false;
                        }
                    }

                    return false;
            }

            McFriend.LOGGER.info("Боря: колесо — «{}»", answer.text());
            return true;
        } else {
            McFriend.LOGGER.info("Боря: колесо — «{}» уже нельзя", choice.id());
            return false;
        }
    }

    private static BlockPos craftingTableNearby(ServerPlayer player) {
        ServerLevel world3 = player.serverLevel();
        BlockPos center = player.blockPosition();
        BlockPos best2 = null;
        double nearest = Double.MAX_VALUE;

        for (BlockPos p : BlockPos.betweenClosed(
            center.getX() - CRAFTING_TABLE_RADIUS,
            center.getY() - 4,
            center.getZ() - CRAFTING_TABLE_RADIUS,
            center.getX() + CRAFTING_TABLE_RADIUS,
            center.getY() + 6,
            center.getZ() + CRAFTING_TABLE_RADIUS
        )) {
            if (world3.isLoaded(p) && world3.getBlockState(p).is(Blocks.CRAFTING_TABLE)) {
                double d = p.distSqr(center);
                if (d < nearest) {
                    nearest = d;
                    best2 = p.immutable();
                }
            }
        }

        return best2;
    }

    private static boolean assignHome(ServerPlayer player, BoryaEntity borya) {
        BlockPos craftingTable = craftingTableNearby(player);
        if (craftingTable == null) {
            return false;
        }

        ServerLevel world3 = player.serverLevel();
        long now2 = world3.getGameTime();
        double cx = craftingTable.getX() + 0.5;
        double cz = craftingTable.getZ() + 0.5;
        List<HomeGuess.Score> nearby = HomeGuess.rate(world3, craftingTable, 16, player);
        HomeGuess.Score withWalls = null;
        // Стены видны, хоть примет дома и мало (нет кровати, печки): «верстак в поле» тут неправда.
        boolean walls = false;

        for (HomeGuess.Score o : nearby) {
            if (o.exists(HomeGuess.Clue.BOX)
                && (HomeGuess.inside(o.zones(), cx, cz) || HomeGuess.inside(o.zones(), player.getX(), player.getZ()))) {
                walls = true;
                if (o.tier().ordinal() >= HomeGuess.Tier.ALMOST_HOME.ordinal()) {
                    withWalls = o;
                    break;
                }
            }
        }

        HomeMemory.Home newHome;
        if (withWalls != null) {
            newHome = new HomeMemory.Home(
                cx,
                cz,
                withWalls.zones().lower(),
                withWalls.zones().top(),
                HomeMemory.toFloats(withWalls.zones().x()),
                HomeMemory.toFloats(withWalls.zones().z()),
                HomeGuess.Tier.HOME,
                1.0,
                withWalls.exists(HomeGuess.Clue.SPENDS_NIGHT),
                now2,
                player.getUUID()
            );
        } else {
            newHome = HomeMemory.clusterArea(world3, craftingTable, player.getUUID(), now2, HomeGuess.Tier.HOME, 1.0);
        }

        HomeMemory.Home currentHome = borya.home().primaryHome();
        if (currentHome != null && Math.hypot(currentHome.x() - newHome.x(), currentHome.z() - newHome.z()) > 16.0) {
            borya.home().askToMove(newHome, now2);
            borya.bubble().say2("Ого, мы переезжаем? Или это просто времянка?");
            return true;
        }

        borya.home().assignManually(borya, newHome, now2);
        String[] remarks = walls || HomeGuess.room(world3, player.getEyePosition()) ? HOME_RECOGNIZED : WALLLESS_HOME;
        borya.bubble().say2(remarks[borya.getRandom().nextInt(remarks.length)]);
        return true;
    }
}
