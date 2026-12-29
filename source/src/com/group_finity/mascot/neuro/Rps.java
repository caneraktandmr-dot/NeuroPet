package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Paper, scissors, stone: Neuro against Evil, or one of them against the user. The turtle is the referee: it lifts a flag in the colour of who has won, a white one for a draw,
 * and when Evil shows her sign too late it does not count. Pictures: tools_src/draw2/m_rps.py; the movement: Roles, action/Role.java.
 */
final class Rps {
    private Rps() {}
    private static final Logger log = Logger.getLogger(Rps.class.getName());
    static final int ROCK = 0, SCISSORS = 1, PAPER = 2;                          // the order of the pictures; each one beats the next
    static final String[] NAMES = {"石頭", "剪刀", "布"};
    private static final int IN = 6, SW = 12, RE = 6, HOLD = 12, UP = 8, WAVE = 12, BET = 37, LET = 29;            // BET: she takes a cookie out of her pocket (m_bet.py), from the picture LET on it is not in her hand any more
    static final long STEP = 40, SWING = 480, LATE = 520;
    /** For the tests: how likely Evil cheats, wants it again, and how likely in one second they begin by themselves. */
    static volatile double cheat = 0.18, again = 0.35, chance = 1 / 1500.0, wager = 0.4;
    static volatile long GAP_MS = 20 * 60000L, THINK_MS = 30000;
    static volatile int[] mock = null; private static int mocked = 0;            // what they show, one after the other
    static volatile boolean noCards = false;
    static volatile Consumer<String> told = null;
    private static void tell(String s) { log.fine(s); Consumer<String> c = told; if (c != null) c.accept(s); }
    private static volatile long last = System.currentTimeMillis();

    static boolean on() { return NeuroCfg.on("Rps"); }
    static boolean beats(int a, int b) { return (a + 1) % 3 == b; }
    private static int any() { int[] k = mock; synchronized (Rps.class) { return k != null ? k[mocked++ % k.length] : Brain.rnd.nextInt(3); } }
    static synchronized void mocked(int... k) { mock = k.length == 0 ? null : k; mocked = 0; }

    /** One of the girls. */
    private static final class Player extends Roles.Part {
        private static final int STAND = 0, RAISE = 1, READY = 2, SWINGS = 3, LOWER = 4, POCKET = 5;
        volatile int mode = STAND, kind = ROCK; volatile long t0, late;
        Player(int x, boolean right) { super(x); this.right = right; }
        void go(int mode) { t0 = System.currentTimeMillis(); this.mode = mode; }
        @Override public int picture(long now) {
            long t = now - t0; int k = (int) (t / STEP);
            if (mode == RAISE) return k < IN ? 1 + k : 1 + IN;
            if (mode == READY) return 1 + IN;
            if (mode == LOWER) return k < IN ? IN - k : 0;
            if (mode == POCKET) return k < BET ? 1 + IN + SW + 3 * (RE + HOLD) + k : 0;
            if (mode != SWINGS) return 0;
            if (t < 0) return 1 + IN;
            if (t < 3 * SWING) { int i = (int) ((t % SWING) * SW / SWING); if (!Frames.on()) i -= i % 3; return 1 + IN + i; }
            t -= 3 * SWING + late;
            if (t < 0) return 1 + IN + (int) ((t + late) * 5 / Math.max(1, late)) % SW;                       // she waits what the other one shows
            k = (int) (t / STEP);
            return 1 + IN + SW + kind * (RE + HOLD) + (k < RE ? k : RE + (Frames.on() ? (int) ((t - RE * STEP) / 110) % HOLD : 0));
        }
    }
    /** The turtle with its flags. */
    private static final class Judge extends Roles.Part {
        volatile int flag = -1; volatile long t0; volatile boolean down = true;
        Judge(int x) { super(x); }
        void up(int flag, boolean right) { this.right = right; t0 = System.currentTimeMillis(); this.flag = flag; down = false; }
        void down() { if (down) return; t0 = System.currentTimeMillis(); down = true; }
        @Override public int picture(long now) {
            if (flag < 0) return 0;
            int k = (int) ((now - t0) / STEP), first = 1 + flag * (UP + WAVE);
            if (down) return k < UP ? first + UP - 1 - k : 0;
            return first + (k < UP ? k : UP + (Frames.on() ? (int) ((now - t0) / 70) % WAVE : 0));
        }
    }
    private static final int NEURO = 0, EVIL = 1, NOBODY = 2, YOU = 3;           // the order of the flags
    private static int flag(Mascot m) { return "Eviling".equals(Brain.base(m.getImageSet())) ? EVIL : NEURO; }

    private static Mascot referee() { Mascot t = Brain.first("Tuteling"); return t == null || Brain.left(t) || t.isDragging() ? null : t; }
    private static int far() { return (int) (92 * Songs.scaling()); }

    // ------------------------------------------------------------ a cookie as the stake

    /** She takes one out of her pocket, shows it and tosses it to the place {@code to}. */
    private static void puts(final Mascot m, final Player a, final int to, final List<Cookie.Piece> pot) throws Roles.Over, InterruptedException {
        a.go(Player.POCKET);
        Roles.pause(LET * STEP);
        double s = Songs.scaling(); java.awt.Point p = m.getAnchor();
        synchronized (pot) { pot.add(Cookie.stake(p.x + (a.right ? 37 : -37) * s, p.y - 56 * s, to)); }
        tell("puts " + Brain.base(m.getImageSet()));
        Roles.pause((BET - LET) * STEP + 80);
        a.go(Player.STAND);
    }
    /** The game could not be finished: everybody has the own one back. */
    private static void back(List<Cookie.Piece> pot, Mascot... of) {
        for (int i = 0; i < pot.size(); i++) { List<Cookie.Piece> one = new ArrayList<Cookie.Piece>(pot.subList(i, i + 1)); if (!one.get(0).stake) continue; if (one.get(0).yours) Cookie.lose(one); else Cookie.toHer(one, of[Math.min(i, of.length - 1)]); }
    }

    // ------------------------------------------------------------ the two of them

    /** {@code who}: who has the idea (null: any). False: not now. */
    static boolean pair(Mascot who) { return pair(who, -1); }
    /** {@code asked}: about a cookie? 1 yes, 0 no, -1 perhaps. */
    static boolean pair(Mascot who, final int asked) {
        final Mascot n = Brain.first("Neuron"), e = Brain.first("Eviling");
        if (n == null || e == null || !Roles.possible()) return false;
        final Mascot first = who == e || who != n && Brain.rnd.nextBoolean() ? e : n, second = first == n ? e : n;
        return Roles.start("Rps", () -> {
            last = System.currentTimeMillis();
            final boolean bet = asked > 0 || asked < 0 && Cookie.on() && Brain.rnd.nextDouble() < wager; final List<Cookie.Piece> pot = new ArrayList<Cookie.Piece>();
            Mascot t = referee();
            int d = far(), mid = Roles.middle(Arrays.asList(n, e), d + (int) (70 * Songs.scaling()));
            boolean left = n.getAnchor().x <= e.getAnchor().x;                   // everybody stays on the own side
            final Player a = new Player(left ? mid - d : mid + d, left), b = new Player(left ? mid + d : mid - d, !left);
            final Judge j = t == null ? null : new Judge(mid);
            Map<Mascot, Roles.Part> all = new LinkedHashMap<Mascot, Roles.Part>();
            all.put(n, a); all.put(e, b); if (j != null) all.put(t, j);
            tell("pair" + (j == null ? "" : " referee"));
            Brain.sayCategory(first, bet ? "rps.wager" : "rps.start", true);
            try {
            Roles.gather(all, 20000);
            front(t, n, e);
            hush(first, bet ? 4200 : 2600);
            if (bet) {
                tell("bet");
                final Player pa = first == n ? a : b, pb = first == n ? b : a; int near = (int) (36 * Songs.scaling());
                puts(first, pa, mid + (pa.x < mid ? -near : near), pot);
                Brain.sayCategory(second, "rps.stake", true);
                puts(second, pb, mid + (pb.x < mid ? -near : near), pot);
                hush(second, 3600);
            }
            a.go(Player.RAISE); b.go(Player.RAISE);
            Roles.pause(500);
            int draws = 0, games = 0; boolean fouled = false;
            while (true) {
                call(games % 2 == 0 ? first : second);
                int x = any(), y = any(); boolean late = !fouled && Brain.rnd.nextDouble() < cheat;
                if (late) y = (x + 2) % 3;                                      // what beats hers
                if (!late && x == y && ++draws > 3) y = (x + 1 + Brain.rnd.nextInt(2)) % 3;
                a.kind = x; b.kind = y; a.late = 0; b.late = late ? LATE : 0;
                a.go(Player.SWINGS); b.go(Player.SWINGS);
                Roles.pause(3 * SWING + (late ? LATE : 0) + 520);
                tell("show " + NAMES[x] + " " + NAMES[y]);
                if (late) {                                                     // seen by the referee, or by Neuro herself
                    fouled = true;
                    if (j != null) j.up(NOBODY, b.x > j.x);
                    tell("foul");
                    Brain.sayCategory(t != null ? t : n, t != null ? "rps.foul" : "rps.unfair", true);
                    Roles.pause(1500);
                    Brain.sayCategory(e, "rps.caught", true);
                    hush(e, 3200);
                    if (j != null) j.down();
                    a.go(Player.READY); b.go(Player.READY);
                    Roles.pause(450);
                    continue;
                }
                if (x == y) {
                    if (j != null) j.up(NOBODY, j.right);
                    tell("draw");
                    Mascot m = Brain.rnd.nextBoolean() ? n : e;
                    Brain.sayCategory(m, "rps.draw", true);
                    hush(m, 2200);
                    if (j != null) j.down();
                    a.go(Player.READY); b.go(Player.READY);
                    Roles.pause(400);
                    continue;
                }
                boolean neuro = beats(x, y); final Mascot won = neuro ? n : e, lost = neuro ? e : n;
                if (j != null) j.up(neuro ? NEURO : EVIL, (neuro ? a.x : b.x) > j.x);
                tell("won " + Brain.base(won.getImageSet()));
                boolean more = games++ == 0 && Brain.rnd.nextDouble() < again;
                Brain.sayCategory(won, bet && !more ? "rps.prize" : "rps.win", true);
                hush(won, bet ? 4200 : 3000);
                if (more) {            // that does not count!
                    tell("again");
                    Brain.sayCategory(lost, "rps.again", true);
                    hush(lost, 3000);
                    if (j != null) j.down();
                    a.go(Player.READY); b.go(Player.READY);
                    Roles.pause(400);
                    continue;
                }
                Brain.sayCategory(lost, bet ? "rps.broke" : "rps.lose", true);
                hush(lost, bet ? 4200 : 2800);
                feel(won, 6, 0); feel(lost, -4, 0);
                a.go(Player.LOWER); b.go(Player.LOWER); if (j != null) j.down();
                Roles.pause(400);
                if (bet) { Bank.moves(lost, won, 1); Cookie.toHer(pot, won); Brain.later(150, () -> Brain.actSoon(lost, 4, "SitDown")); }
                else Brain.later(150, () -> { Brain.actSoon(won, 4, "HeartHeartHeart", "Wink", "Dance"); Brain.actSoon(lost, 4, "SitDown"); });
                last = System.currentTimeMillis();
                return;
            }
            } finally { back(pot, first, second); }
        });
    }
    private static String dot() { String l = Lang.menu(); return l.startsWith("zh") || l.startsWith("ja") ? "。" : ". "; }
    private static void feel(Mascot m, double mood, double affinity) { Brain.Life l = Brain.life(m); l.mood = Math.max(0, Math.min(100, l.mood + mood)); l.affinity = Math.max(0, Math.min(100, l.affinity + affinity)); l.boredom = 0; }
    /** Until she has finished talking, at least a moment. */
    private static void hush(Mascot m, long most) throws Roles.Over, InterruptedException {
        long end = System.currentTimeMillis() + most;
        Roles.pause(Math.min(most, 1300));
        while (Brain.midTalk(m) && System.currentTimeMillis() < end) Roles.pause(100);
        Roles.pause(150);
    }
    private static void call(Mascot girl) throws Roles.Over, InterruptedException { Brain.sayCategory(girl, "rps.call", true); Roles.pause(250); }
    private static void front(final Mascot t, final Mascot... l) { if (t != null) Brain.later(0, () -> { for (Mascot m : l) if (m != null) Songs.before(t, m); }); }

    // ------------------------------------------------------------ with the user

    private static volatile int choice = -1;
    private static volatile boolean waits = false;
    private static volatile Toast card = null;
    static boolean waiting() { return waits; }
    static void choose(int k) { if (waits) { choice = k; Toast c = card; card = null; if (c != null) c.shut(); } }
    private static final int[] BUTTONS = {SCISSORS, ROCK, PAPER};

    private static volatile int bets = -1; private static volatile boolean asksBet = false;
    static boolean askingBet() { return asksBet; }
    static void bet(boolean yes) { if (asksBet) { bets = yes ? 1 : 0; Toast c = card; card = null; if (c != null) c.shut(); } }
    static boolean user(Mascot m) { return user(m, -1); }
    /** {@code asked}: about a cookie? 1 yes, 0 no, -1 she asks. */
    static boolean user(final Mascot m, final int asked) {
        if (!Roles.girl(m) || !Roles.possible()) return false;
        return Roles.start("Rps", () -> {
            last = System.currentTimeMillis();
            final List<Cookie.Piece> pot = new ArrayList<Cookie.Piece>(); boolean bet = asked > 0 && Cookie.on();
            Mascot t = referee();
            int d = far(), x = Roles.middle(Arrays.asList(m), d + (int) (50 * Songs.scaling()));
            java.awt.Rectangle w = Cookie.area(m);
            boolean right = x < w.x + w.width / 2;                              // she looks to the middle of the screen
            final Player a = new Player(x, right); final Judge j = t == null ? null : new Judge(x + (t.getAnchor().x > x ? d : -d));
            Map<Mascot, Roles.Part> all = new LinkedHashMap<Mascot, Roles.Part>();
            all.put(m, a); if (j != null) { j.right = j.x < x; all.put(t, j); }
            tell("user" + (j == null ? "" : " referee"));
            Brain.sayCategory(m, "rps.you", true);
            Roles.gather(all, 20000);
            front(t, m);
            String name = NeuroUi.nice(Brain.base(m.getImageSet())); int draws = 0;
            try {
                if (asked < 0 && Cookie.on()) {
                    hush(m, 3600);
                    Brain.sayCategory(m, "rps.bet", true);
                    bets = -1; asksBet = true;
                    if (!noCards) card = Toast.card(NeuroUi.face(m), "猜拳", Lang.t("要賭一塊餅乾嗎？"), Lang.t("贏的人兩塊都拿走"), NeuroSettings.ACCENT, new String[]{"賭一塊餅乾", "不賭"}, k -> bet(k == 0));
                    tell("asks bet");
                    for (long end = System.currentTimeMillis() + THINK_MS / 2; bets < 0 && System.currentTimeMillis() < end; ) Roles.pause(80);
                    asksBet = false; shut(); bet = bets == 1;
                    if (!bet) { Brain.sayCategory(m, "rps.nobet", true); hush(m, 2600); }
                }
                if (bet) {
                    tell("bet");
                    Brain.sayCategory(m, "rps.stake", true);
                    puts(m, a, x + (int) ((a.right ? 52 : -52) * Songs.scaling()), pot);
                    synchronized (pot) { pot.add(Cookie.atMouse()); }
                    hush(m, 3600);
                }
                a.go(Player.RAISE);
                while (true) {
                    choice = -1; waits = true;
                    if (!noCards) card = Toast.card(NeuroUi.face(m), "猜拳", Lang.t("你要出什麼？"), Lang.t("也可以直接打字"), NeuroSettings.ACCENT, new String[]{NAMES[SCISSORS], NAMES[ROCK], NAMES[PAPER]}, k -> choose(BUTTONS[Math.max(0, Math.min(2, k))]));
                    tell("asks");
                    for (long end = System.currentTimeMillis() + THINK_MS; choice < 0 && System.currentTimeMillis() < end; ) Roles.pause(80);
                    waits = false; int you = choice; shut();
                    if (you < 0) { tell("bored"); a.go(Player.LOWER); Brain.sayCategory(m, "rps.bored", true); Roles.pause(400); return; }
                    call(m);
                    int she = any();
                    if (she == you && ++draws > 3) she = (you + 1 + Brain.rnd.nextInt(2)) % 3;
                    a.kind = she; a.late = 0; a.go(Player.SWINGS);
                    Roles.pause(3 * SWING + 480);
                    int r = she == you ? 0 : beats(you, she) ? 1 : -1;
                    if (j != null) j.up(r == 0 ? NOBODY : r > 0 ? YOU : flag(m), r < 0 ? a.x > j.x : r > 0 ? a.x < j.x : j.right);
                    tell("show " + NAMES[you] + " " + NAMES[she] + (r == 0 ? " draw" : r > 0 ? " you" : " she"));
                    if (r != 0) Diary.count(r > 0 ? "win" : "lose");
                    if (bet && r != 0) { if (r > 0) { Bank.moves(m, null, 1); Cookie.toUser(pot); } else { Bank.moves(null, m, 1); Cookie.toHer(pot, m); } }
                    if (!noCards) Toast.show(NeuroUi.face(m), r == 0 ? "平手，再來一次" : r > 0 ? "你贏了！" : "你輸了", Lang.t("你出{x}，{y} 出{z}").replace("{x}", Lang.t(NAMES[you])).replace("{y}", name).replace("{z}", Lang.t(NAMES[she])) + (bet && r > 0 ? dot() + Lang.t("兩塊餅乾都是你的。放到誰手上，誰才會吃") : bet && r < 0 ? dot() + Lang.t("兩塊餅乾都歸 {x}").replace("{x}", name) : ""), NeuroSettings.ACCENT);
                    Brain.sayCategory(m, r == 0 ? "rps.draw" : bet ? r > 0 ? "rps.yours" : "rps.pay" : r > 0 ? "rps.lost" : "rps.won", true);
                    hush(m, bet ? 4600 : 3200);
                    if (j != null) j.down();
                    if (r != 0) { feel(m, r > 0 ? 1 : 5, 0.6); a.go(Player.LOWER); Roles.pause(400); last = System.currentTimeMillis(); return; }
                    a.go(Player.READY); Roles.pause(300);
                }
            } finally { waits = asksBet = false; shut(); back(pot, m); }
        });
    }
    private static void shut() { Toast c = card; card = null; if (c != null) c.shut(); }

    // ------------------------------------------------------------ by themselves, by word, from the menu

    /** Once in a second. */
    static void tick(long now) {
        if (now - last < GAP_MS || !on() || Brain.rnd.nextDouble() >= chance || !Roles.possible() || Brain.quiet() || Brain.gameMode() || Brain.floorTaken() || Desktop.foregroundFullscreen()) return;
        Mascot n = Brain.first("Neuron"), e = Brain.first("Eviling");
        if (n == null || e == null || !free(n) || !free(e) || Math.abs(n.getAnchor().y - e.getAnchor().y) > 8 || Math.abs(n.getAnchor().x - e.getAnchor().x) > 900 * Songs.scaling()) return;
        pair(null);
    }
    private static boolean free(Mascot m) { return !Brain.left(m) && Brain.onFloor(m) && Brain.interruptible(m) && !Petting.isDown(m) && !Brain.life(m).sulking(); }

    private static final Pattern GAME = Pattern.compile("猜拳|划拳|(?:剪刀|石頭|布)[、，,\\s]*(?:剪刀|石頭|布)[、，,\\s]*(?:剪刀|石頭|布)|\\brock[ ,\\-]*paper[ ,\\-]*scissors?\\b|\\bpaper[ ,\\-]*scissors?[ ,\\-]*(?:stone|rock)\\b|\\brps\\b|じゃんけん|ジャンケン|가위[ ,]*바위[ ,]*보|(?:賭|押).{0,4}(?:餅乾|曲奇)|\\bbet\\b.{0,16}\\bcookies?\\b|クッキー.{0,3}賭け|쿠키.{0,3}(?:내기|걸)", Pattern.CASE_INSENSITIVE),
        TWO = Pattern.compile("你們|妳們|牠們|她們|兩個|兩隻|兩人|姊妹|互相|(?:跟|和|與|找)\\s*(?:neuro|evil|艾薇|妹妹|姊姊)|\\b(?:you two|you both|both of you|each other|you guys|with (?:neuro|evil|your sister))\\b|(?:ふたり|二人)(?!で)|(?:エヴィル|ニューロ|evil|neuro)と|둘이|서로", Pattern.CASE_INSENSITIVE),
        TALK = Pattern.compile("為什麼|什麼是|怎麼玩|不要|別|不想|規則|厲害嗎|\\b(?:don'?t|why|what is|how do|rules?)\\b|ルール|규칙", Pattern.CASE_INSENSITIVE);
    private static final Pattern[] SIGN = {Pattern.compile("^[\\s\"「]*(?:我?出)?\\s*(?:石頭|拳頭|✊|👊|rock|stone|グー|ぐー|바위|주먹)[\\s!！。.~～、,，吧啦喔」\"]*$", Pattern.CASE_INSENSITIVE), Pattern.compile("^[\\s\"「]*(?:我?出)?\\s*(?:剪刀|✌️?|scissors?|チョキ|ちょき|가위)[\\s!！。.~～、,，吧啦喔」\"]*$", Pattern.CASE_INSENSITIVE), Pattern.compile("^[\\s\"「]*(?:我?出)?\\s*(?:布|包|✋|🖐️?|paper|パー|ぱー|보|보자기)[\\s!！。.~～、,，吧啦喔」\"]*$", Pattern.CASE_INSENSITIVE)};
    static int sign(String text) { if (text == null || text.length() > 16) return -1; String s = S2T.convert(When.half(text)); for (int i = 0; i < 3; i++) if (s.trim().equals(i == 0 ? "✊" : i == 1 ? "✌" : "✋") || SIGN[i].matcher(s).find()) return i; return -1; }
    private static final Pattern STAKE = Pattern.compile("賭|下注|\\b(?:bet|wager|stakes?)\\b|내기|걸고|걸래", Pattern.CASE_INSENSITIVE),
        YES = Pattern.compile("^[\\s\"「]*(?:好|賭|可以|來|要|行|沒問題|敢|當然|ok|okay|yes|yeah|yep|sure|deal|bet|はい|うん|いいよ|賭け|응|어|좋아|그래|콜|걸)", Pattern.CASE_INSENSITIVE), NO = Pattern.compile("^[\\s\"「]*(?:不|別|先不|算了|沒有|no\\b|nope|nah|いや|やめ|だめ|아니|싫|안)", Pattern.CASE_INSENSITIVE);
    /** "sign", "bet", "nobet", "pair", "user" or null. */
    static String wish(String text) {
        if (text == null || text.length() > 40) return null;
        if (waits && sign(text) >= 0) return "sign";
        if (asksBet && text.length() <= 14) { String b = S2T.convert(When.half(text)); if (NO.matcher(b).find()) return "nobet"; if (YES.matcher(b).find()) return "bet"; }
        String s = S2T.convert(When.half(text));
        if (!GAME.matcher(s).find() || TALK.matcher(s).find()) return null;
        return TWO.matcher(s).find() ? "pair" : "user";
    }
    static void command(Intent in, Mascot m) {
        String w = wish(in.text);
        if ("sign".equals(w)) { choose(sign(in.text)); return; }
        if ("bet".equals(w) || "nobet".equals(w)) { bet("bet".equals(w)); return; }
        ask("pair".equals(w), m, STAKE.matcher(S2T.convert(When.half(in.text))).find() ? 1 : -1);
    }
    static void ask(boolean two, Mascot m) { ask(two, m, -1); }
    static void ask(boolean two, Mascot m, int bet) {
        if (bet > 0 && !Cookie.on()) bet = 0;
        if (!two && !Roles.girl(m)) { Mascot g = Brain.greeter(); m = Roles.girl(g) ? g : Brain.first("Neuron") != null ? Brain.first("Neuron") : Brain.first("Eviling"); }
        if (two ? !pair(m, bet) : !user(m, bet)) { List<Mascot> l = Brain.mascots(); Mascot s = m != null ? m : l.isEmpty() ? null : l.get(0); if (s != null) Brain.sayCategory(s, "reply.unknown", true); }
    }
    static boolean both() { return Brain.first("Neuron") != null && Brain.first("Eviling") != null; }
}
