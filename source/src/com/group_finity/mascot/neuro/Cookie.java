package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.environment.Area;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;

/**
 * Cookies. One falls down when the user gives it; it can be taken with the mouse, put into somebody's hands, and stolen from them again. Whoever is free runs to one that lies there and eats it (action/Snack.java);
 * Evil likes the one that Neuro has best, and what nobody picks up is for the turtle.
 */
public final class Cookie {
    private Cookie() {}
    private static final Logger log = Logger.getLogger(Cookie.class.getName());
    static final int SIZE = 22, MANY = 6, BITES = 4, FULL = 4;
    static final long FULL_MS = 8 * 60000L, STALE_MS = 6 * 60000L;
    /** For the tests: how long until somebody / the turtle goes there, how likely Evil robs. */
    static volatile long NOTICE_MS = 700, TURTLE_MS = 5000, ROB_GAP_MS = 120000, BREAK_MS = 25000;
    static volatile double rob = 0.4;
    /** Test hook: what happened. */
    static volatile java.util.function.Consumer<String> told = null;
    private static void tell(String s) { log.fine(s); java.util.function.Consumer<String> c = told; if (c != null) c.accept(s); }

    static final class Piece {
        double fast;                                                        // the quickest move of the mouse just now: the hand slows down before it lets go
        double x, y, vx, vy, sx, sy;                                       // its middle, and how fast; where the mouse was
        int bites;
        boolean held, lies;
        long since = System.currentTimeMillis(), claimed;                  // since: lies there
        Mascot victim; long taken, near;                                   // out of whose hands the user took it, and when; since when she can reach it
        Mascot owner, comes, wanted;                                       // who has it, who is on the way, whom it is for
        boolean mine;                                                      // the mouse has had it
        boolean stake, yours;                                              // it lies there for a game (Rps); it belongs to the user, nobody eats it unasked
        Mascot only;                                                       // who has won it
        int way, snap;                                                     // how the mouse let go of it: 1 thrown, 2 laid down; may somebody else have it before the one it belongs to: 1 yes, 2 no
        boolean follows, envied; int beside; long glide; double gx, gy;     // it keeps at the mouse (the so many-th); since when it flies there, and from where
        long back;                                                         // when she goes to take it out of the hands of who has found it
        boolean heap; int row, half;                                       // it belongs to the pile (CookieHeap), and its place there
        double angle, spin; final double front = Brain.rnd.nextDouble() * 9;
        boolean snapped, shared, eyed, far;                                // this bite is off already (she chews); half of it has been given away; somebody has looked at it in the hand; it has rolled far away
        Mascot to; boolean hop; long flies;                                // it goes into her hands: out of the air, or (hop) out of the hand of the user
        Mascot aim;                                                        // thrown to her
        JWindow w; Face face;
    }
    static final List<Piece> all = new ArrayList<Piece>();                    // lock: all
    private static final Map<Mascot, java.util.ArrayDeque<Long>> eaten = new WeakHashMap<Mascot, java.util.ArrayDeque<Long>>();       // lock: all
    private static Thread thread;
    private static long robbed = 0, guarded = 0;
    private static final BufferedImage[] pics = new BufferedImage[BITES];

    static boolean on() { return NeuroCfg.on("Cookies"); }
    static double width(Piece p) { return SIZE * Songs.scaling(); }
    static int count() { synchronized (all) { return all.size(); } }
    static List<Piece> pieces() { synchronized (all) { return new ArrayList<Piece>(all); } }

    // ------------------------------------------------------------ from the user

    /** One for this one (null: for whoever comes first). It falls down near her. */
    static Piece give(Mascot m) {
        if (!on()) return null;
        Rectangle a = area(m);
        double big = Songs.scaling(), x = m == null ? a.x + a.width * (0.25 + 0.5 * Brain.rnd.nextDouble()) : m.getAnchor().x + (m.isLookRight() ? 1 : -1) * (90 + 50 * Brain.rnd.nextDouble()) * big, top = m == null ? a.y + a.height * 0.6 : m.getBounds().y - 20 * big;
        if (x < a.x + 60 || x > a.x + a.width - 60) x = m == null ? a.x + a.width / 2 : 2.0 * m.getAnchor().x - x;
        return drop(x, Math.max(a.y + 20, top), m);
    }
    static Piece drop(double x, double y, Mascot wanted) {
        Piece p = new Piece();
        p.x = x; p.y = y; p.wanted = wanted;
        synchronized (all) {
            int n = 0; for (Piece q : all) if (!q.heap && !q.stake && !q.yours && q.only == null) n++;
            if (n >= MANY) return null;
            all.add(p);
            run();
        }
        if (wanted != null) Brain.touch(Brain.life(wanted));
        tell("give");
        return p;
    }
    static void clear() { synchronized (all) { for (Piece p : all) { p.owner = p.comes = null; hide(p, true); } all.clear(); CookieHeap.forget(); } CookieHeap.show(area(null)); }
    /** A whole pile out of nowhere. False: there is no room for more. */
    static boolean pour(Mascot m, int n) {
        if (!on() || CookieHeap.pour(m, n, area(m)) == 0) return false;
        tell("pour");
        if (m != null) { Brain.touch(Brain.life(m)); Brain.life(m).cooldownUntil = 0; }
        return true;
    }
    /** From the menu or by word: the pile, and what they say about it. */
    static void pile(final Mascot m, int n) {
        if (!pour(m, n)) { Brain.sayCategory(m, "cookie.pile", true); return; }
        Brain.later(900, () -> Brain.sayCategory(m, "cookie.pile", true));
        for (final Mascot x : Brain.mascots()) if (x != m && !Brain.quiet() && Brain.rnd.nextDouble() < 0.7) { Brain.later(1500, () -> Brain.inTurn(x, 14, () -> Brain.aside(x, "cookie.pile"))); break; }
    }
    static void away(final Mascot m) {
        boolean was = CookieHeap.any();
        CookieHeap.sweep();
        synchronized (all) { for (Piece p : new ArrayList<Piece>(all)) if (!p.heap && !p.held && !p.stake && !p.yours && p.owner == null) { all.remove(p); hide(p, true); } }
        tell("away");
        if (was) Brain.later(500, () -> Brain.sayCategory(m, "cookie.gone", true));
    }
    /** The thread that moves them, when it does not run already. */
    static void run() { synchronized (all) { if (thread == null || !thread.isAlive()) { thread = new Thread(Cookie::loop, "NeuroCookie"); thread.setDaemon(true); thread.start(); } } }

    static Rectangle area(Mascot m) {
        try {
            if (m == null) { List<Mascot> l = Brain.mascots(); if (!l.isEmpty()) m = l.get(0); }
            if (m != null) { Area w = m.getEnvironment().getWorkArea(); return new Rectangle(w.getLeft(), w.getTop(), w.getRight() - w.getLeft(), w.getBottom() - w.getTop()); }
        } catch (Throwable t) { }
        return java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    }

    // ------------------------------------------------------------ the cookie by itself

    private static void loop() {
        long think = 0;
        try {
            while (true) {
                long now = System.currentTimeMillis();
                List<Piece> l;
                synchronized (all) { if (all.isEmpty() && !CookieHeap.raining() || !on()) { thread = null; break; } }
                Rectangle a = area(null);
                boolean busy = CookieHeap.step(a, now);
                synchronized (all) { l = new ArrayList<Piece>(all); }                               // (after the step: what has just been swept away must not come down again)
                for (Piece p : l) try { if (CookieHeap.placed(p)) { if (p.w != null) show(p); continue; } busy = true; move(p, a, now); show(p); } catch (Throwable t) { log.log(Level.FINE, "cookie", t); }
                if (now - think > 200) { think = now; try { think(l, now); } catch (Throwable t) { log.log(Level.FINE, "cookie", t); } }
                CookieHeap.show(a); Replay.crumbs(l);
                Thread.sleep(busy ? 25 : 60);
            }
        } catch (InterruptedException e) { }
        Replay.crumbs(new ArrayList<Piece>());
        if (!on()) clear(); else CookieHeap.show(area(null));                                  // (somebody may have got a new one just now)
    }
    /** Test hook: the other button. */
    static volatile Boolean mockSecond = null;
    private static boolean button() { Boolean b = Petting.mockButton; return b != null ? b : NeuroMenus.button(false); }
    private static boolean second() { Boolean b = mockSecond; return b != null ? b : NeuroMenus.button(true); }
    /** Does the mouse hold one? Then the other button is not for the menus. */
    public static boolean inHand() { synchronized (all) { for (Piece p : all) if (p.held) return true; return System.currentTimeMillis() - held < 250; } }
    private static volatile long held = 0;
    private static long again = 0;
    private static final java.util.concurrent.atomic.AtomicInteger clicks = new java.util.concurrent.atomic.AtomicInteger();
    private static Thread watch;
    /** Looks at the other button much more often than the cookies are moved, so that no quick click is missed. */
    private static synchronized void watch() {
        clicks.set(0); again = Long.MAX_VALUE;
        if (watch != null && watch.isAlive()) return;
        watch = new Thread(() -> {
            boolean was = second();
            try { while (inHand()) { boolean b = second(); if (b && !was) { again = System.currentTimeMillis() + 380; clicks.incrementAndGet(); } was = b; Thread.sleep(8); } } catch (InterruptedException e) { }
        }, "NeuroCookieButton");
        watch.setDaemon(true); watch.start();
    }
    /** One in the hand, and the other button makes one more fall from there; held down: one after the other. */
    private static void more(Piece p, long now) {
        held = now; Thread w = watch; if (w == null || !w.isAlive()) watch();
        int k = clicks.getAndSet(0);
        if (k == 0 && now >= again && second()) { again = now + 85; k = 1; }
        for (; k > 0; k--) if (CookieHeap.one(p.x, p.y + 2)) tell("more");
    }

    private static void move(Piece p, Rectangle a, long now) {
        double big = Songs.scaling(), r = SIZE * big / 2;
        if (p.owner != null) {
            if (turtle(p.owner)) { Point q = p.owner.getAnchor(); p.x = q.x + (p.owner.isLookRight() ? 30 : -30) * big; p.y = q.y - r + 2 * big; }
            else { Rectangle q = mouth(p.owner); p.x = q.getCenterX(); p.y = q.getCenterY(); }
            return;
        }
        if (p.to != null) {                                                // into her hands: the pictures of Snack show her jump
            Mascot m = p.to; double t = Math.min(1, (now - p.flies) / (p.hop ? 230.0 : 150.0)), e = p.hop ? t * t : t, up = (p.hop ? 92 : 84) * big;
            p.x = p.gx + (m.getAnchor().x - p.gx) * e; p.y = p.gy + (m.getAnchor().y - up - p.gy) * e; p.angle += p.hop ? 0 : 8;
            if (Brain.left(m) || now - p.flies > 900) { p.to = null; p.vx = p.vy = 0; }                       // she has something else to do now
            return;
        }
        if (p.held) {
            Point c = Brain.cursorNow();
            if (c != null) { p.fast = Math.min(60, Math.max(p.fast * 0.8, Math.hypot(c.x - p.x, c.y - p.y))); p.vx += ((c.x - p.x) - p.vx) * 0.5; p.vy += ((c.y - p.y) - p.vy) * 0.5; p.x = c.x; p.y = c.y; }
            if (!button()) let(p, now); else more(p, now);
            return;
        }
        if (p.follows || p.glide > 0) {
            Point c = Brain.cursorNow(); if (c == null) c = new Point(a.x + a.width / 2, a.y + a.height / 2);
            double tx = c.x + (17 + 19 * p.beside) * big, ty = c.y + 19 * big; p.vx = p.vy = 0;
            if (p.glide > 0) {                                             // from where it lies to the mouse
                double t = Math.min(1, (now - p.glide) / 620.0), e = t * t * (3 - 2 * t);
                p.x = p.gx + (tx - p.gx) * e; p.y = p.gy + (ty - p.gy) * e - Math.sin(Math.PI * t) * 60 * big; p.angle += 9;
                if (t >= 1) { p.glide = 0; p.follows = true; }
            } else { p.x = tx; p.y = ty; }
            return;
        }
        if (p.lies && p.y >= a.y + a.height - r - 1) return;
        p.lies = false;
        p.vy = Math.min(p.vy + 1.5 * big, 34 * big);
        p.x += p.vx; p.y += p.vy; p.angle += p.spin;
        if (p.way == 1 && !p.stake && !p.yours && !p.heap && caught(p, now)) return;
        if (p.vy > 0 && CookieHeap.land(p, a)) return;
        if (p.x < a.x + r) { p.x = a.x + r; p.vx = Math.abs(p.vx) * 0.5; }
        if (p.x > a.x + a.width - r) { p.x = a.x + a.width - r; p.vx = -Math.abs(p.vx) * 0.5; }
        double floor = a.y + a.height - r + big;
        if (p.y >= floor) {
            p.y = floor;
            if (p.vy > 6 * big) { p.vy *= -0.34; p.vx *= 0.6; }
            else { p.vy = 0; p.vx *= 0.8; if (Math.abs(p.vx) < 0.6) { p.vx = 0; p.lies = true; p.since = now; tell("lies"); } }
        }
    }

    /** The mouse lets go of it: into somebody's hands, or it falls. */
    private static void let(Piece p, long now) {
        p.held = false; p.mine = true; p.since = now; p.snap = 0; p.back = 0;
        double lim = 40 * Songs.scaling() / 1.0, n = Math.hypot(p.vx, p.vy);
        if (n > lim) { p.vx *= lim / n; p.vy *= lim / n; }
        double few = Math.max(7, 4 * Songs.scaling()); boolean thrown = n > few || p.fast > few * 1.5; tell("let " + (int) n + " " + (int) p.fast + " of " + (int) few); p.fast = 0; p.way = thrown ? 1 : 2; p.aim = null; p.far = false;
        Mascot best = null; double near = 62 * Songs.scaling();
        if (n < (p.victim != null ? 24 : 14)) for (Mascot m : Brain.mascots()) {
            Rectangle b = m.getBounds();
            double d = turtle(m) ? Math.hypot(p.x - m.getAnchor().x, p.y - m.getAnchor().y + 20) : Math.hypot(p.x - b.getCenterX(), (p.y - b.getCenterY() - b.height * 0.05) * 0.8);
            if (m == p.victim) d *= 0.6;                                      // she reaches out for hers
            if (d < near) { near = d; best = m; }
        }
        if (best == null) { tell("dropped"); lets(p, thrown, now); if (thrown && !p.yours) aim(p); return; }
        p.vx = p.vy = 0;
        Brain.touch(Brain.life(best));
        Brain.life(best).cooldownUntil = 0;
        final Mascot victim = p.victim;
        if (full(best) && best != victim) { Brain.sayCategory(best, "cookie.full", true); tell("full"); return; }
        p.wanted = best;
        if (!Brain.onFloor(best) || !free(best, true, best == p.victim)) { later(p, best); tell("dropped"); return; }
        p.comes = best; p.claimed = now;
        p.x = best.getAnchor().x; 
        if (!Brain.actNow(best, "Snack")) { p.comes = null; later(p, best); return; }
        Brain.Life li = Brain.life(best);
        if (victim != best) Diary.count("cookie");
        li.mood = Math.min(100, li.mood + 5); li.affinity = Math.min(100, li.affinity + (victim == best ? 0.3 : 0.8));
        boolean won = p.yours; p.yours = false; p.way = 0;
        if (victim == best) Bank.theft(best, -1); else if (victim != null || won) Bank.moves(null, best, 1);
        p.victim = null;
        final Mascot who = best; boolean robbed = victim != null && victim != best && !Brain.left(victim);
        if (robbed) Brain.later(1600, () -> Brain.inTurn(who, 16, () -> Brain.sayCategory(who, "cookie.gift", true)));      // first the other one complains
        else Brain.sayCategory(best, won && !turtle(best) ? "cookie.prize" : victim == null ? "cookie.fed" : victim == best ? "cookie.back" : "cookie.gift", true);
        if (robbed) {                              // hers, and somebody else gets it
            Brain.Life l = Brain.life(victim); l.mood = Math.max(0, l.mood - 7); l.affinity = Math.max(0, l.affinity - 0.4);
            Brain.sayCategory(victim, "cookie.given", true);
            Brain.later(450, () -> { if (Brain.onFloor(victim) && Brain.actNow(victim, "SitDown")) victim.setLookRight(who.getAnchor().x > victim.getAnchor().x); });      // sits there and has to look on
            tell("given away");
        } else if (victim == best) tell("given back");
        tell("fed " + Brain.base(best.getImageSet()));
    }

    /** Given to her while she was in the middle of something: nobody else takes it, she comes for it as soon as she can. */
    private static void later(Piece p, Mascot m) { if (p.victim == null) { p.yours = false; p.only = m; } }

    static volatile long LET_GAP_MS = 6000;
    private static long letAt = 0;
    /** Thrown away, or laid down on the floor: what is said at that moment. By the one it belongs to, or by who is nearest. */
    private static void lets(final Piece p, boolean thrown, long now) {
        if (p.victim != null && !Brain.left(p.victim)) { final Mascot v = p.victim; letAt = now; tell(thrown ? "tossed hers" : "laid hers"); Brain.later(120, () -> { if (p.aim != v && !snacks(v)) Brain.sayCategory(v, thrown ? "cookie.mytoss" : "cookie.mylay", true); }); return; }      // thrown to her: her catch has its own words
        if (now - letAt < LET_GAP_MS || Brain.quiet() || CookieHeap.any() && !p.yours) return;
        Mascot best = null; double d = 1e9;
        for (Mascot m : Brain.mascots()) { if (Songs.sings(m) || p.yours && turtle(m)) continue; double e = Math.abs(m.getAnchor().x - p.x) + (turtle(m) ? 600 : 0) + (full(m) ? 900 : 0); if (e < d) { d = e; best = m; } }
        if (best == null) return;
        letAt = now; tell(thrown ? "tossed" : "laid");
        final Mascot who = best; final String cat = p.yours ? "cookie.yours" : thrown ? "cookie.toss" : "cookie.lay";
        if (Brain.midTalk(who)) Brain.inTurn(who, 8, () -> Brain.sayCategory(who, cat, true)); else Brain.sayCategory(who, cat, true);
    }

    // ------------------------------------------------------------ who gets it

    private static boolean turtle(Mascot m) { return "Tuteling".equals(Brain.base(m.getImageSet())); }
    static boolean full(Mascot m) { synchronized (all) { java.util.ArrayDeque<Long> d = eaten.get(m); if (d == null) return false; while (!d.isEmpty() && System.currentTimeMillis() - d.peekFirst() > FULL_MS) d.pollFirst(); return d.size() >= FULL; } }
    /** Eats, or runs after a cookie of hers. */
    public static boolean dines(Mascot m) { String b = Brain.behaviorName(m); return b.equals("Snack") || b.equals("Want"); }
    private static boolean snacks(Mascot m) { return Brain.behaviorName(m).equals("Snack"); }
    /** Could she come now? {@code asked}: the user has given it to her. */
    private static boolean free(Mascot m, boolean asked) { return free(m, asked, false); }
    private static boolean free(Mascot m, boolean asked, boolean hungry) {
        if (Brain.left(m) || m.isDragging() || snacks(m) && !(hungry && of(m, true) == null) || Songs.sings(m) || Petting.isDown(m) || Roles.of(m) != null || full(m) && !hungry || Brain.life(m).sulking() && !asked) return false;
        return asked ? !Brain.contact(Brain.behaviorName(m)) : Brain.interruptible(m) && !Focus.on() && !Songs.on();
    }

    private static void think(List<Piece> l, long now) {
        Point c = Brain.cursorNow();
        for (final Piece p : l) {
            if (p.stake) continue;
            if (p.victim != null && Brain.left(p.victim)) p.victim = null;
            if (p.only != null && Brain.left(p.only)) p.only = null;
            if (p.owner != null) {
                if (Brain.left(p.owner) || !snacks(p.owner)) { fallsOut(p, now); continue; }
                guard(p, c, now);
                if (p.victim != null && p.victim != p.owner) { takesBack(p, l, now); continue; }
                if (p.only == null) robbery(p, l, now);
                envy(p, l, now);
                continue;
            }
            if (p.victim != null && p.comes != p.victim) chase(p, now);
            if (p.held && p.victim != null) continue;
            if (p.held) { eyes(p, now); continue; }
            if (p.victim != null && p.lies && p.way == 1 && !p.far) { p.far = true; final Mascot v = p.victim; if (Math.abs(v.getAnchor().x - p.x) > 380 * Songs.scaling() && now - farAt > 9000) { farAt = now; tell("far"); Brain.inTurn(v, 5, () -> { if (Brain.behaviorName(v).equals("Want")) Brain.sayCategory(v, "cookie.far", true); }); } }
            if (p.yours) { if (p.lies && !p.held) longing(p, now); continue; }
            if (p.comes != null && (Brain.left(p.comes) || !snacks(p.comes) && now - p.claimed > 900 || now - p.claimed > 25000)) p.comes = null;
            if (!p.lies || p.comes != null || p.heap || p.to != null) continue;
            long lies = now - p.since;
            if (lies > STALE_MS) { synchronized (all) { all.remove(p); } hide(p, true); tell("stale"); continue; }
            if (lies < NOTICE_MS) continue;
            if (p.victim != null) {                                                                              // hers: she is on the way; now and then somebody else is quicker
                if (p.snap == 0) p.snap = p.way == 1 && Brain.rnd.nextDouble() < snap ? 1 : 2;
                if (p.snap == 2 && lies < 20000) continue;
            }
            Mascot best = null; double d = 1e9; boolean nobody = true;
            for (Mascot m : Brain.mascots()) {
                boolean t = turtle(m), asked = m == p.wanted || m == p.only;
                if (!full(m) && !t) nobody = false;
                if (m == p.victim || p.only != null && m != p.only && lies < 90000) continue;
                if (!free(m, asked, m == p.only) || !asked && !Brain.onFloor(m) || taken(l, m)) continue;
                if (t && !asked && lies < (p.bites > 0 || p.mine ? TURTLE_MS / 2 : TURTLE_MS) && !nobody) continue;
                if (Math.abs(m.getAnchor().y - p.y) > 60 * Songs.scaling() && !asked) continue;                // on a window: too far down
                double e = asked ? 0 : Math.abs(m.getAnchor().x - p.x) + (t ? 500 : 0);
                if (e < d) { d = e; best = m; }
            }
            if (best == null) continue;
            final Mascot m = best;
            p.comes = m; p.claimed = now + (Brain.onFloor(m) ? 0 : 9000);
            if (Brain.onFloor(m) ? !Brain.actNow(m, "Snack") : !Brain.go(m, "Snack")) { p.comes = null; continue; }
            tell("comes " + Brain.base(m.getImageSet()));
            if (!Brain.quiet() && p.way == 0 && p.only == null && Brain.rnd.nextDouble() < 0.6) Brain.aside(m, "cookie.see");
        }
        if (CookieHeap.size() > 0) for (Mascot m : Brain.mascots()) {                                               // from the pile: everybody helps themselves, with a break in between
            if (!free(m, false) || !Brain.onFloor(m) || taken(l, m)) continue;
            Piece p = CookieHeap.nearest(m, now);
            if (p == null) continue;
            p.comes = m; p.claimed = now;
            if (!Brain.actNow(m, "Snack")) { p.comes = null; continue; }
            CookieHeap.rests(m, (long) (BREAK_MS * (0.6 + 1.2 * Brain.rnd.nextDouble())));
            tell("comes " + Brain.base(m.getImageSet()));
        }
    }
    // ------------------------------------------------------------ stolen: she wants it back (action/Want.java)

    /** How likely somebody else gets a cookie that was thrown away before the one it belongs to. */
    static volatile double snap = 0.4;
    /** She does not give up until she has eaten it: after the mouse as long as it holds it, after the cookie when it is thrown away, and to where it lies. */
    private static void chase(Piece p, long now) {
        Mascot v = p.victim;
        if (v == null || v.isDragging() || Petting.isDown(v) || Songs.sings(v) || Roles.of(v) != null) return;
        String b = Brain.behaviorName(v);
        if (b.equals("Want") || b.equals("Snack") || Brain.contact(b)) return;
        if (!Brain.onFloor(v) || Math.abs(v.getAnchor().y - floor(v)) > 60 * Songs.scaling()) {                 // up on a window or a wall: she has to come down first
            if (!p.held && p.lies && p.comes == null) { p.comes = v; p.claimed = now + 9000; if (!Brain.go(v, "Snack")) p.comes = null; }
            return;
        }
        if (Brain.actNow(v, "Want")) tell("chases " + Brain.base(v.getImageSet()));
    }
    private static int floor(Mascot m) { Rectangle a = area(m); return a.y + a.height; }
    private static Piece mine(Mascot m) { synchronized (all) { for (Piece p : all) if (p.victim == m && p.owner == null && !p.stake) return p; } return null; }
    /** Where her cookie is; null: it is gone, or somebody has it. */
    public static Point wanted(Mascot m) { Piece p = mine(m); return p == null ? null : new Point((int) p.x, (int) p.y); }
    /** It lies on the floor: she only has to get there. */
    public static boolean lies(Mascot m) { Piece p = mine(m); return p != null && !p.held && p.lies; }
    /** She has got there and picks it up. */
    public static boolean picks(final Mascot m) {
        final Piece p = mine(m);
        if (p == null || p.held || !p.lies) return false;
        p.comes = m; p.claimed = System.currentTimeMillis();
        Brain.later(0, () -> { if (!Brain.actNow(m, "Snack")) p.comes = null; });
        return true;
    }
    /** Somebody else has picked up her cookie: she complains, goes there and takes it back. */
    private static void takesBack(Piece p, List<Piece> l, long now) {
        final Mascot v = p.victim;
        if (now < p.back || p.comes == v || !free(v, true, true) || !Brain.onFloor(v)) return;
        p.comes = v; p.claimed = now;
        if (!Brain.actNow(v, "Snack")) { p.comes = null; p.back = now + 800; return; }
        tell("takes back " + Brain.base(v.getImageSet()));
    }

    // ------------------------------------------------------------ thrown to somebody: she jumps and catches it

    /** How likely one it does not belong to gets it out of the air. */
    static volatile double intercept = 0.35;
    private static long farAt = 0;
    private static void flyTo(Piece p, Mascot m, boolean hop) {
        p.held = false; p.lies = false; p.vx = p.vy = 0; p.victim = null; p.comes = m; p.claimed = System.currentTimeMillis();
        p.gx = p.x; p.gy = p.y; p.flies = p.claimed; p.hop = hop; p.to = m;
    }
    /** Is it thrown to somebody? Then it comes down right in her hands. The one it was taken from comes first; now and then another one is quicker. */
    private static void aim(Piece p) {
        double big = Songs.scaling(), g = 1.5 * big;
        Mascot best = null; double off = 1e9, vx = 0, vy = 0; boolean steal = p.victim != null && Brain.rnd.nextDouble() < intercept;
        for (Mascot m : Brain.mascots()) {
            boolean hers = m == p.victim;
            if (turtle(m) || !Brain.onFloor(m) || !free(m, true, hers) || p.only != null && p.only != m || !hers && p.victim != null && !steal) continue;
            double hands = m.getAnchor().y - 96 * big, up = p.vy, y = p.y, t = 0, dx = m.getAnchor().x - p.x;
            if (y - hands > -30 * big) up = Math.min(up, -Math.sqrt(2 * g * (y - hands + 40 * big)));                 // from below: over her head first
            for (double v = up; t < 200 && !(y >= hands && v > 0); t++) { v = Math.min(v + g, 34 * big); y += v; }
            double there = p.vx * t, miss = Math.abs(there - dx);
            if (t < 3 || Math.abs(dx) > 60 * big && (dx * p.vx <= 0 || dx / there < 0.12 || dx / there > 2.6) && miss > 170 * big) continue;
            if (!hers && p.victim != null) miss -= 1e5;                          // the thief's luck
            if (miss < off) { off = miss; best = m; vx = dx / t; vy = up; }
        }
        if (best == null) return;
        p.aim = best; p.vx = vx; p.vy = vy; p.spin = vx > 0 ? 10 : -10;
        tell("thrown to " + Brain.base(best.getImageSet()));
    }
    /** Hers has got into other hands: first she says so (when the other one has finished), then she goes and takes it back. */
    private static void protest(final Piece p, final Mascot hers, final Mascot thief, long in) {
        p.back = System.currentTimeMillis() + 5500;
        final boolean[] said = {false};
        final Runnable r = () -> { if (said[0] || p.owner != thief || p.victim != hers) return; said[0] = true; Brain.sayCategory(hers, "cookie.mine", true); p.back = Math.min(p.back, System.currentTimeMillis() + 1000); };
        Brain.later((int) in, () -> Brain.inTurn(hers, 5, r)); Brain.later((int) in + 3200, r);          // she does not wait for ever for the other one to finish
    }
    /** For the action: hers is in the air and comes down to her; she waits for it with both arms up. */
    public static boolean awaits(Mascot m) { Piece p = mine(m); return p != null && !p.held && !p.lies && p.aim == m; }
    /** On its way through the air: is it near enough now? */
    private static boolean caught(final Piece p, long now) {
        final Mascot m = p.aim;
        if (m == null) return false;
        double big = Songs.scaling(), dx = m.getAnchor().x - p.x, up = m.getAnchor().y - p.y;
        if (Brain.left(m) || p.comes != null && p.comes != p.victim) { p.aim = null; return false; }
        if (Math.abs(dx) > 90 * big || up > 175 * big || p.vy < 0) { if (up < 30 * big) p.aim = null; return false; }
        p.aim = null;
        final boolean hers = m == p.victim; final Mascot victim = p.victim;
        if (!Brain.onFloor(m) || !free(m, true, hers)) return false;
        flyTo(p, m, false);
        if (!hers) p.victim = victim;                                        // she wants it back
        if (!Brain.actNow(m, "Snack")) { p.to = p.comes = null; p.victim = victim; return false; }
        if (!hers) Diary.count("cookie");
        if (hers) Bank.theft(m, -1); else if (victim != null) Bank.moves(null, m, 1);
        Brain.Life l = Brain.life(m); l.mood = Math.min(100, l.mood + 5); if (victim == null || hers) l.affinity = Math.min(100, l.affinity + 0.5);
        tell("catches " + Brain.base(m.getImageSet()));
        Brain.later(260, () -> Brain.sayCategory(m, hers ? "cookie.catch" : victim != null ? "cookie.intercept" : "cookie.nice", true));
        if (!hers && victim != null) protest(p, victim, m, 1500);
        else if (Brain.rnd.nextDouble() < 0.6) gossip("Chat.cookie.catch", 9000);
        else for (final Mascot x : Brain.mascots()) if (x != m && !turtle(x) && !Brain.base(x.getImageSet()).equals(Brain.base(m.getImageSet())) && !Brain.quiet()) { Brain.later(1500, () -> Brain.inTurn(x, 10, () -> Brain.sayCategory(x, "cookie.wow", true))); break; }
        return true;
    }
    /** For the action: 2 it flies to her, 3 she takes it out of the hand, 0 neither. */
    public static int comesFlying(Mascot m) { Piece p = of(m, false); return p == null || p.to != m ? 0 : p.hop ? 3 : 2; }
    /** For the action: how much is gone of the one she is about to get. */
    public static int eaten(Mascot m) { Piece p = of(m, false); return p == null ? 0 : Math.max(0, Math.min(BITES - 1, p.bites)); }
    /** For the action: is it given to her by hand, or does she take it from somebody? Then she does not stoop for it. */
    public static boolean fromHand(Mascot m) { Piece p = of(m, false); return p != null && (p.owner != null || !p.lies); }

    // ------------------------------------------------------------ what they say when nothing happens

    static volatile double solo = 0.5, chatty = 0.5; static volatile long GOSSIP_GAP_MS = 90000;
    private static long gossipAt = 0;
    /** The two of them about what has just happened, when it is quiet again. */
    static void gossip(final String kind, long later) {
        long now = System.currentTimeMillis();
        if (now - gossipAt < GOSSIP_GAP_MS) return;
        gossipAt = now;
        Brain.later(later, () -> { if (Brain.chat(kind)) tell("chat " + kind); });
    }
    /** She has it in her hands (before the first bite, or the last one): a word to herself, or to the cookie. */
    public static void alone(final Mascot m, boolean first) {
        if (turtle(m) || Brain.quiet() || Brain.rnd.nextDouble() >= solo * (first ? 1 : 0.6)) return;
        Piece q = of(m, true); if (q == null || q.victim != null && q.victim != m) return;             // not hers: the other one is about to speak
        final String cat = first ? Brain.rnd.nextBoolean() ? "cookie.hold" : "cookie.chew" : "cookie.last";
        Brain.later(cat.equals("cookie.chew") ? 900 : 60, () -> { Brain.inTurn(m, 6, () -> { if (snacks(m) && Brain.sayCategory(m, cat, true)) tell("alone " + cat); }); });
    }
    /** The user holds one and gives it to nobody: whoever is near looks at it. */
    private static void eyes(final Piece p, long now) {
        if (p.eyed || p.taken == 0 || now - p.taken < 3500 || Brain.quiet() || CookieHeap.any()) return;
        Mascot best = null; double d = 420 * Songs.scaling();
        for (Mascot m : Brain.mascots()) { double e = Math.abs(m.getAnchor().x - p.x); if (!turtle(m) && e < d && free(m, false) && Brain.onFloor(m) && !Brain.midTalk(m)) { d = e; best = m; } }
        if (best == null) return;
        p.eyed = true;
        final Mascot m = best;
        tell("eyes " + Brain.base(m.getImageSet()));
        if (Brain.actNow(m, "SitAndFaceMouse")) Brain.sayCategory(m, "cookie.eye", true);
    }
    static volatile double share = 0.4;
    /** She breaks hers in two and tosses one half over. */
    private static boolean halves(final Piece p, final Mascot o, final Mascot v) {
        if (p.shared || p.bites != 1 || !free(v, true)) return false;
        p.shared = true;
        tell("shares " + Brain.base(o.getImageSet()));
        Brain.inTurn(o, 6, () -> {
            if (p.owner != o || !snacks(o) || p.bites > 2 || !Brain.sayCategory(o, "cookie.share", true)) return;
            Brain.later(1100, () -> {
                if (p.owner != o || !snacks(o) || Brain.left(v)) return;
                p.bites = Math.max(2, p.bites); p.snapped = false;
                Piece h = new Piece(); Point a = o.getAnchor(); double big = Songs.scaling();
                h.x = a.x; h.y = a.y - 60 * big; h.bites = 2; h.shared = true; h.only = h.wanted = v; toss(h, v.getAnchor().x + (a.x > v.getAnchor().x ? 1 : -1) * 34 * big);
                synchronized (all) { all.add(h); run(); }
                tell("half for " + Brain.base(v.getImageSet()));
                for (Mascot x : new Mascot[]{o, v}) { Brain.Life l = Brain.life(x); l.mood = Math.min(100, l.mood + 6); }
                Brain.later(2200, () -> Brain.inTurn(v, 14, () -> Brain.sayCategory(v, "cookie.thanks", true)));
            });
        });
        return true;
    }

    // ------------------------------------------------------------ the other one has a cookie, and she has none

    static volatile double envy = 0.65; static volatile long ENVY_GAP_MS = 45000;
    private static long envyAt = 0;
    private static void envy(final Piece p, List<Piece> l, long now) {
        if (p.envied || p.bites < 1 || p.comes != null) return;
        p.envied = true;
        if (now - envyAt < ENVY_GAP_MS || turtle(p.owner) || Brain.quiet() || Brain.rnd.nextDouble() >= envy) return;
        final Mascot o = p.owner; Mascot best = null; double d = 1000 * Songs.scaling();
        for (Mascot m : Brain.mascots()) {
            if (m == o || Brain.base(m.getImageSet()).equals(Brain.base(o.getImageSet())) || taken(l, m) || !Brain.onFloor(m) || !Brain.interruptible(m) || Songs.on() || Brain.life(m).sulking() || Math.abs(m.getAnchor().y - o.getAnchor().y) > 8) continue;
            double e = Math.abs(m.getAnchor().x - o.getAnchor().x) + (turtle(m) ? 600 * Songs.scaling() : 0);
            if (e < d) { d = e; best = m; }
        }
        if (best == null) return;
        envyAt = now;
        final Mascot v = best;
        if (!turtle(v) && Brain.rnd.nextDouble() < share * ("Eviling".equals(Brain.base(o.getImageSet())) ? 0.6 : 1) && p.victim == null && halves(p, o, v)) return;
        if (!turtle(v) && Brain.rnd.nextDouble() < chatty && Brain.chat("Chat.cookie." + ("Eviling".equals(Brain.base(o.getImageSet())) ? "evil" : "neuro"))) { tell("chat eating"); return; }
        tell("envies " + Brain.base(v.getImageSet()));
        Brain.inTurn(v, 6, () -> {
            if (Brain.actNow(v, turtle(v) ? "StandUp" : "SitDown")) v.setLookRight(o.getAnchor().x > v.getAnchor().x);
            if (!Brain.sayCategory(v, "cookie.jealous", true)) return;
            Brain.Life li = Brain.life(v); li.mood = Math.max(0, li.mood - 2);
            if (!turtle(v)) Brain.later(1500, () -> Brain.inTurn(o, 16, () -> { if (snacks(o)) { tell("teases " + Brain.base(o.getImageSet())); Brain.sayCategory(o, "cookie.tease", true); } }));
        });
    }

    // ------------------------------------------------------------ those of the user, and the stakes of a game (Rps)

    static volatile long LONG_MS = 9000;
    private static long longing = 0;
    /** It belongs to the user: they only look at it. */
    private static void longing(Piece p, long now) {
        if (now - p.since < LONG_MS || now < longing || Brain.quiet()) return;
        longing = now + 2500;
        Mascot best = null; double d = 700 * Songs.scaling();
        for (Mascot m : Brain.mascots()) { double e = Math.abs(m.getAnchor().x - p.x); if (!turtle(m) && e < d && free(m, false) && Brain.onFloor(m) && !Brain.midTalk(m)) { d = e; best = m; } }
        if (best == null) return;
        longing = now + (long) (70000 + 110000 * Brain.rnd.nextDouble());
        final Mascot m = best; final double x = p.x;
        tell("longs " + Brain.base(m.getImageSet()));
        Brain.inTurn(m, 4, () -> { if (Brain.actNow(m, "SitDown")) m.setLookRight(x > m.getAnchor().x); Brain.sayCategory(m, "cookie.yours", true); });
    }
    /** One of hers, tossed from there to the place x. */
    static Piece stake(double x, double y, double to) {
        Piece p = new Piece(); p.x = x; p.y = y; p.stake = true; toss(p, to);
        synchronized (all) { all.add(p); run(); }
        return p;
    }
    /** One at the mouse. */
    static Piece atMouse() {
        Piece p = new Piece(); p.stake = p.yours = p.follows = true; Point c = Brain.cursorNow(); if (c != null) { p.x = c.x; p.y = c.y; }
        synchronized (all) { all.add(p); run(); }
        tell("at the mouse");
        return p;
    }
    private static void toss(Piece p, double to) {
        double big = Songs.scaling(), floor = floor(null0()) - SIZE * big / 2, vy = -13 * big, g = 1.5 * big, h = Math.max(0, floor - p.y), t = (-vy + Math.sqrt(vy * vy + 2 * g * h)) / g;
        p.lies = false; p.vy = vy; p.vx = (to - p.x) / t * 0.84; p.spin = p.vx > 0 ? 9 : -9;
    }
    private static Mascot null0() { List<Mascot> l = Brain.mascots(); return l.isEmpty() ? null : l.get(0); }
    /** She has won them. */
    static void toHer(List<Piece> l, Mascot m) {
        int k = 0;
        for (Piece p : l) { p.stake = p.yours = false; p.only = p.wanted = m; p.since = System.currentTimeMillis(); if (p.follows || p.glide > 0) { p.follows = false; p.glide = 0; toss(p, m.getAnchor().x + (p.x > m.getAnchor().x ? 1 : -1) * (46 + 22 * k) * Songs.scaling()); } k++; }
        tell("stakes " + Brain.base(m.getImageSet()));
    }
    /** The user has won them: to the mouse, and a little later they fall down there. */
    static void toUser(final List<Piece> l) {
        int k = 1;
        for (Piece p : l) { p.stake = true; p.yours = true; if (!p.follows) { p.gx = p.x; p.gy = p.y; p.beside = k++; p.lies = false; p.glide = System.currentTimeMillis(); } }
        Cookie.run();
        tell("stakes user");
        Brain.later(2600, () -> lose(l));
    }
    /** From the mouse to the floor; from now on they are the user's. */
    static void lose(List<Piece> l) {
        int k = 0;
        for (Piece p : l) if (p.follows || p.glide > 0) { p.follows = false; p.glide = 0; p.vy = 0; p.vx = (k++ % 2 == 0 ? -1.3 : 1.3) * Songs.scaling(); p.spin = p.vx * 3; p.lies = false; }
        for (Piece p : l) { p.stake = false; p.since = System.currentTimeMillis(); }
        longing = System.currentTimeMillis() + LONG_MS;
        tell("yours " + l.size());
    }
    private static long hands = 0;
    /** Has it been low enough for a moment? */
    public static boolean reaches(Mascot m) {
        Piece p = mine(m); long now = System.currentTimeMillis();
        if (p == null || !p.held || now - p.taken < 1600) return false;                                       // (time enough to take it away from her mouth)
        boolean low = Math.abs(p.x - m.getAnchor().x) < 48 * Songs.scaling() && m.getAnchor().y - p.y < 118 * Songs.scaling();
        if (!low) { p.near = 0; return false; }
        if (p.near == 0) p.near = now;
        return now - p.near > 450;
    }
    /** She takes it out of the hand. */
    public static boolean regained(final Mascot m) {
        final Piece p = mine(m);
        if (p == null || !p.held) return false;
        flyTo(p, m, true);
        Brain.later(0, () -> { if (!Brain.actNow(m, "Snack")) { p.comes = p.to = null; return; } Brain.Life l = Brain.life(m); l.mood = Math.min(100, l.mood + 4); Brain.sayCategory(m, "cookie.regain", true); });
        tell("regained " + Brain.base(m.getImageSet()));
        gossip("Chat.cookie.thief", 11000);
        return true;
    }

    private static boolean taken(List<Piece> l, Mascot m) { for (Piece p : l) if (p.owner == m || p.comes == m || p.victim == m && !p.stake) return true; return false; }

    /** The hand comes near the cookie she eats. */
    private static void guard(Piece p, Point c, long now) {
        if (c == null || now - guarded < 90000 || Math.hypot(c.x - p.x, c.y - p.y) > 34 * Songs.scaling() || Brain.midTalk(p.owner)) return;
        guarded = now;
        if (Brain.rnd.nextDouble() < 0.5) Brain.sayCategory(p.owner, "cookie.guard", false);
    }
    private static void robbery(final Piece p, List<Piece> l, long now) {
        if (p.bites > 1 || p.comes != null || !"Neuron".equals(Brain.base(p.owner.getImageSet())) || now - robbed < ROB_GAP_MS) return;
        robbed = now - ROB_GAP_MS + 20000;                                 // asked once for every cookie
        if (Brain.rnd.nextDouble() >= rob) return;
        for (Mascot e : Brain.mascots()) {
            if (!"Eviling".equals(Brain.base(e.getImageSet())) || !free(e, false) || !Brain.onFloor(e) || taken(l, e) || Math.abs(e.getAnchor().y - p.owner.getAnchor().y) > 8 || Math.abs(e.getAnchor().x - p.owner.getAnchor().x) > 1100 * Songs.scaling()) continue;
            p.comes = e; p.claimed = now;
            if (!Brain.actNow(e, "Snack")) { p.comes = null; continue; }
            robbed = now;
            tell("robber");
            return;
        }
    }
    /** She lets it fall: picked up, thrown, something else to do. */
    private static void fallsOut(Piece p, long now) {
        if (p.victim == null && !Brain.left(p.owner)) p.wanted = p.owner;                              // it is still hers: she comes back for it
        if (!settle(p)) { synchronized (all) { all.remove(p); } hide(p, true); return; }                       // only the last crumbs were left
        p.owner = null; p.lies = false; p.vx = 0; p.vy = -4; p.since = now;
        tell("fell");
    }

    // ------------------------------------------------------------ for the action (with the lock of the engine)

    private static Piece of(Mascot m, boolean has) { synchronized (all) { for (Piece p : all) if ((has ? p.owner : p.comes) == m) return p; } return null; }
    /** Where she has to stand to take it; null: it is not there any more. */
    public static Point place(Mascot m) {
        Piece p = of(m, false);
        if (p == null || p.held) return null;
        double big = Songs.scaling();
        int y = m.getAnchor().y, x = m.getAnchor().x;
        if (p.owner != null) { int o = p.owner.getAnchor().x; return new Point(o + (int) ((x < o ? -58 : 58) * big), y); }
        if (turtle(m)) return new Point((int) (p.x + (x < p.x ? -30 : 30) * big), y);
        return new Point((int) p.x, y);
    }
    /** She is there and takes it. */
    public static boolean take(final Mascot m) {
        Piece p = of(m, false);
        if (p == null || p.held) return false;
        final Mascot was = p.owner;
        if (p.to == m) {                                                    // caught, or taken back out of the hand
            boolean hop = p.hop; if (hop) Bank.theft(m, -1); p.to = null; p.comes = p.wanted = null; p.owner = m; p.way = 0; p.lies = false; p.vx = p.vy = 0;
            tell((hop ? "snatched " : "caught ") + Brain.base(m.getImageSet())); tell("takes " + Brain.base(m.getImageSet()));
            return true;
        }
        if (turtle(m)) m.setLookRight(p.x > m.getAnchor().x);
        final int way = p.way; final Mascot hers = p.victim;
        CookieHeap.out(p); p.comes = null; p.wanted = null; p.owner = m; p.way = 0; p.lies = false; p.vx = p.vy = 0;
        if (hers == m) {
            p.victim = null;
            if (was == null) Bank.theft(m, -1); else { Bank.theft(m, -1); Bank.moves(was, null, 1); }         // (out of other hands: that one had it from the user)
            tell("picks up");
            Brain.later(200, () -> Brain.sayCategory(m, was != null && !turtle(m) ? "cookie.retake" : way == 1 ? "cookie.mypick" : "cookie.back", true));
            if (was != null) { Brain.Life l = Brain.life(was); l.mood = Math.max(0, l.mood - 3); if (!turtle(was) && !turtle(m)) Brain.later(1500, () -> Brain.inTurn(was, 14, () -> Brain.sayCategory(was, "cookie.jealous", true))); }
        } else if (hers != null) {                                         // somebody else has been quicker
            tell("finds " + Brain.base(m.getImageSet())); Bank.moves(null, m, 1);
            Brain.later(100, () -> Brain.sayCategory(m, "cookie.find", true));
            protest(p, hers, m, 900);
        } else if (was != null) {
            Brain.Life l = Brain.life(was); l.mood = Math.max(0, l.mood - 6);
            Brain.sayCategory(m, "cookie.rob", true);
            Brain.later(600, () -> Brain.inTurn(was, 14, () -> Brain.sayCategory(was, "cookie.robbed", true)));
            tell("robbed"); Bank.moves(was, m, 1);
        } else if (way == 1) Brain.later(200, () -> Brain.sayCategory(m, "cookie.pick", true));
        tell("takes " + Brain.base(m.getImageSet()));
        return true;
    }
    /** How many bites are gone; -1: she has none. */
    public static int bites(Mascot m) { Piece p = of(m, true); return p == null ? -1 : Math.min(BITES - 1, p.bites); }
    /** Before the last bite of somebody else's cookie: its owner is on her way, so she only holds it and waits (not for ever). */
    public static boolean waits(Mascot m) {
        Piece p = of(m, true);
        if (p == null || p.victim == null || p.victim == m || turtle(m) || p.bites + 1 < BITES) return false;
        long now = System.currentTimeMillis();
        return p.comes == p.victim ? now - p.claimed < 9000 : now < p.back + 2500;
    }
    public static void crunch(Mascot m) { Piece p = of(m, true); if (p == null) return; if (!turtle(m)) p.snapped = true; else if (p.face != null) SwingUtilities.invokeLater(p.face::repaint); }
    /** The bite she is chewing just now is gone too. False: that was the last one. */
    private static boolean settle(Piece p) {
        if (!p.snapped) return true;
        p.snapped = false;
        if (p.bites + 1 >= BITES) return false;
        p.bites++;
        return true;
    }
    /** One more bite. False: nothing is left. */
    public static boolean bitten(final Mascot m, int of) {
        Piece p = of(m, true);
        if (p == null) return false;
        p.snapped = false;
        if (++p.bites < of) return true;
        synchronized (all) { all.remove(p); java.util.ArrayDeque<Long> d = eaten.get(m); if (d == null) eaten.put(m, d = new java.util.ArrayDeque<Long>()); d.addLast(System.currentTimeMillis()); }
        hide(p, true);
        Brain.Life l = Brain.life(m); l.mood = Math.min(100, l.mood + 4);
        tell("eaten " + Brain.base(m.getImageSet()));
        if (full(m)) Brain.later(300, () -> Brain.sayCategory(m, "cookie.full", true));
        else if (!Brain.quiet() && Brain.rnd.nextDouble() < 0.6) Brain.later(300, () -> Brain.aside(m, "cookie.yum"));
        else if (!turtle(m)) gossip("Chat.cookie.after", 1500);
        return false;
    }

    /** The cookie in her hands, on the screen. */
    private static Rectangle mouth(Mascot m) {
        double s = Songs.scaling(); Point a = m.getAnchor(); String set = m.getImageSet();
        int up = set.equals("Eviling") ? 53 : 57, r = 19;
        return new Rectangle((int) (a.x - r * s), (int) (a.y - (up + r) * s), (int) (2 * r * s), (int) (2 * r * s));
    }
    /** The button went down on her: on the cookie she holds? Then the mouse has it now. p: in the picture. */
    public static boolean snatch(final Mascot m, Point at) {
        Piece p = of(m, true);
        if (p == null || turtle(m) || !snacks(m)) return false;
        Rectangle b = m.getBounds();
        if (!mouth(m).contains(b.x + at.x, b.y + at.y) || p.snapped && p.bites + 1 >= BITES) return false;
        settle(p);
        grab(p);
        return true;
    }
    static void grab(Piece p) {
        if (p.stake) {                                                     // not before the game is over
            long t = System.currentTimeMillis(); if (t - hands < 5000) return; hands = t; tell("hands off");
            for (Mascot m : Roles.cast()) if (Roles.girl(m) && !Brain.midTalk(m)) { Brain.sayCategory(m, "rps.hands", true); break; }
            return;
        }
        final Mascot was = p.owner;
        CookieHeap.out(p);
        p.only = null; p.way = 0; p.owner = null; p.to = p.aim = null; p.comes = null; p.wanted = null; p.lies = false; p.held = true; p.vx = p.vy = 0; watch();
        tell("held");
        if (was == null) { p.near = 0; p.taken = System.currentTimeMillis(); p.eyed = false; return; }
        if (p.victim != null && p.victim != was) p.victim = null;
        p.victim = was; p.taken = System.currentTimeMillis(); p.near = 0;
        Brain.touch(Brain.life(was));
        Brain.life(was).mood = Math.max(0, Brain.life(was).mood - 4);
        Brain.life(was).cooldownUntil = 0;
        tell("stolen " + Brain.base(was.getImageSet())); Bank.theft(was, 1);
        Brain.later(20, () -> chase(p, p.taken));                                                  // at once, before she thinks of something else
        Brain.later(60, () -> Brain.sayCategory(was, "cookie.stolen", true));
    }

    // ------------------------------------------------------------ how it looks

    private static BufferedImage pic(int bites) {
        int i = Math.max(0, Math.min(BITES - 1, bites));
        if (pics[i] == null) try { pics[i] = javax.imageio.ImageIO.read(new File("./ui/cookie_" + i + ".png")); } catch (Throwable t) { log.log(Level.WARNING, "cookie picture", t); pics[i] = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB); }
        return pics[i];
    }
    private static final int TURNS = 24;
    private static final Map<Integer, BufferedImage> sprites = new java.util.HashMap<Integer, BufferedImage>();
    /** So many bites gone, turned so far, so many pixels wide. */
    static BufferedImage sprite(int bites, double angle, int w) {
        int i = Math.max(0, Math.min(BITES - 1, bites)), turn = (int) Math.floorMod(Math.round(angle * TURNS / 360), (long) TURNS), key = (w * TURNS + turn) * BITES + i;
        synchronized (sprites) {
            BufferedImage small = sprites.get(key);
            if (small != null) return small;
            if (sprites.size() > 2 * TURNS * BITES) sprites.clear();                // another size now
            BufferedImage s = pic(i);
            while (s.getWidth() > 2 * w) { BufferedImage h = new BufferedImage(s.getWidth() / 2, s.getHeight() / 2, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D q = h.createGraphics(); q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); q.drawImage(s, 0, 0, h.getWidth(), h.getHeight(), null); q.dispose(); s = h; }
            small = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D q = small.createGraphics(); q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if (turn != 0) q.rotate(turn * 2 * Math.PI / TURNS, w / 2.0, w / 2.0);
            q.drawImage(s, 0, 0, w, w, null); q.dispose();
            sprites.put(key, small);
            return small;
        }
    }
    static final class Face extends JComponent {
        final Piece p; private int drawn = -1;
        Face(Piece p) { this.p = p; }
        @Override protected void paintComponent(Graphics g) { drawn = Math.min(BITES - 1, p.bites); g.drawImage(sprite(p.bites, p.angle, getWidth()), 0, 0, null); }
    }
    /** Seen as long as nobody holds it in her hands (the pictures of eating have their own). */
    private static void show(final Piece p) {
        final boolean seen = !p.heap && (p.owner == null || turtle(p.owner));
        SwingUtilities.invokeLater(() -> {
            synchronized (all) { if (!all.contains(p)) return; }
            int s = (int) Math.round(SIZE * Songs.scaling());
            if (p.w == null) {
                if (!seen) return;
                JWindow w = new JWindow();
                w.setName("NeuroCookie"); w.setFocusableWindowState(false); w.setAlwaysOnTop(true); w.setBackground(new Color(0, 0, 0, 0));
                p.face = new Face(p); p.face.setPreferredSize(new Dimension(s, s)); w.setContentPane(p.face); w.pack();
                p.face.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                p.face.addMouseListener(new java.awt.event.MouseAdapter() { @Override public void mousePressed(java.awt.event.MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) grab(p); } });
                p.w = w;
            }
            if (p.face.drawn != Math.min(BITES - 1, p.bites)) p.face.repaint();
            Point at = new Point((int) Math.round(p.x) - s / 2, (int) Math.round(p.y) - s / 2);
            if (!p.w.getLocation().equals(at)) p.w.setLocation(at);
            if (p.w.isVisible() != seen && !Bubble.mockUnseen) p.w.setVisible(seen);
        });
    }
    private static void hide(final Piece p, final boolean gone) { SwingUtilities.invokeLater(() -> { if (p.w != null) { p.w.setVisible(false); if (gone) p.w.dispose(); } }); }

    // ------------------------------------------------------------ by word

    private static final String C = "(?:餅乾|曲奇|cookies?\\b)";
    private static final Pattern STEAL = Pattern.compile("(?:偷|搶|沒收|拿走).{0,6}" + C + "|" + C + ".{0,4}(?:是我的|歸我|沒收|拿來)|\\b(?:steal|take|grab|snatch)\\b.{0,14}\\b(?:your|her|his|that|neuro'?s|evil'?s)\\b.{0,8}\\bcookies?\\b|クッキー.{0,6}(?:盗|奪|もらう|いただ)|쿠키.{0,6}(?:훔|뺏|가져)", Pattern.CASE_INSENSITIVE),
        GIVE = Pattern.compile("(?:給|餵|送|賞|請|拿)(?!我).{0,8}" + C + "|(?:吃|來).{0,4}" + C + "|" + C + ".{0,3}(?:給你|給妳|要不要|吃嗎|吃不吃)|^\\s*" + C + "[吧啊呀啦嘛喔！!。~～\\s]*$|\\b(?:have|here'?s|here is|want|eat|give (?:you|her|him|neuro|evil|the turtle|them)|get you|feed)\\b.{0,24}\\bcookies?\\b|\\bcookies? (?:for|time)\\b|クッキー.{0,6}(?:あげ|どうぞ|食べ|いる)|쿠키.{0,6}(?:줄게|먹|줄까|줘 ?볼까)", Pattern.CASE_INSENSITIVE),
        MINE = Pattern.compile("(?:給|分|請|餵)(?:一?(?:塊|片|個|點))?我|(?:不|沒|別|討厭).{0,4}(?:給|餵|吃)|\\bgive me\\b|\\b(?:don'?t|no|not|never)\\b|くれ|ちょうだい|나 ?줘|주지", Pattern.CASE_INSENSITIVE);
    private static final String N = "(?:[1-9]\\d{1,3}|[一二兩三四五六七八九]?[十百千](?:[一二三四五六七八九]?十?[一二三四五六七八九]?))", LOTS = "(?:一?大?堆|很多|好多|超多|大量|滿滿|無限|無數|更多|" + N + ")";
    private static final Pattern PILE = Pattern.compile("(?:變|生|造|召喚|憑空|給|來|倒|下|要|送|請|灑|撒|堆|疊).{0,8}" + LOTS + ".{0,5}" + C + "|(?:變出|變成|生出|生成|製造|創造|召喚|憑空).{0,8}" + C + "|" + C + ".{0,3}(?:雨|山|小山|大山|堆|塔|吃到飽)[吧啊呀啦嘛喔！!。~～\\s]*$|^\\s*" + LOTS + ".{0,5}" + C + "[吧啊呀啦嘛喔！!。~～\\s]*$"
        + "|\\b(?:make|create|spawn|summon|conjure|give|drop|rain|pour|want|have|need|more)\\b.{0,20}\\b(?:lots of|a lot of|many|tons of|a ton of|a pile of|piles of|a mountain of|a heap of|a bunch of|infinite|unlimited|more|[1-9]\\d{1,3})\\b.{0,12}\\bcookies\\b|\\b(?:create|spawn|summon|conjure|rain|pour)\\b.{0,12}\\bcookies\\b|\\bcookie (?:rain|pile|mountain|heap)\\b[!.\\s]*$|^\\s*(?:lots of|many|more|tons of|[1-9]\\d{1,3}) cookies[!.\\s]*$"
        + "|クッキー.{0,4}(?:いっぱい|たくさん|大量|の山|の雨|\\d{2,3}[枚個]).{0,8}(?:出|くだ|ちょう|あげ|ほし|欲し|作|降|[!！。]*$)|(?:いっぱい|たくさん|大量).{0,4}クッキー.{0,6}(?:出|くだ|ちょう|あげ|ほし|欲し|作|降|[!！。]*$)|쿠키.{0,4}(?:많이|잔뜩|산더미|가득|비 ?내|\\d{2,3}개)|(?:많은|엄청|산더미).{0,6}쿠키", Pattern.CASE_INSENSITIVE),
        NOPILE = Pattern.compile("(?:不|沒|別|討厭|昨天|剛剛|剛才|為什麼|怎麼|如果|喜歡|吃了|吃過|買|做了).{0,8}(?:" + C + "|要|給)|" + C + ".{0,6}(?:嗎|呢|？|\\?|為什麼|怎麼)|\\b(?:don'?t|no|not|never|why|did|didn'?t|ate|bought|yesterday|how)\\b|안 |왜|なぜ|どうして|食べた|ない", Pattern.CASE_INSENSITIVE),
        STORY = Pattern.compile("(?:昨天|剛剛|剛才|吃了|吃過|買了|為什麼|怎麼).{0,8}" + C + "|吃.{0,2}(?:很多|好多).{0,3}" + C + ".{0,3}(?:嗎|？|\\?)|\\b(?:why|yesterday|ate|bought)\\b", Pattern.CASE_INSENSITIVE),
        AWAY = Pattern.compile("(?:(?<!沒)收|清|打掃|掃|整理|丟掉|拿走|移除|刪).{0,8}" + C + "|" + C + ".{0,8}(?:(?<!沒)收(?!我)|清|掃|拿走|丟掉|不要了|消失|變不見|弄掉)|\\b(?:clean|clear|remove|sweep|tidy|throw|get rid|put)\\b.{0,24}\\bcookies?\\b|クッキー.{0,8}(?:片付|片づ|消し|しまっ|どけ)|쿠키.{0,8}(?:치워|치우|정리|없애)", Pattern.CASE_INSENSITIVE);
    /** How many cookies the words ask for; without a number: as many as usual. */
    static int number(String text) {
        String s = S2T.convert(When.half(text));
        java.util.regex.Matcher k = Pattern.compile("\\d{1,4}").matcher(s);
        if (k.find()) return Math.max(2, Math.min(CookieHeap.MAX, Integer.parseInt(k.group())));
        k = Pattern.compile("([一二兩三四五六七八九]?)([十百千])([一二三四五六七八九]?)(十?)([一二三四五六七八九]?)").matcher(s);
        if (!k.find()) return CookieHeap.POUR;
        int one = k.group(1).isEmpty() ? 1 : "一二三四五六七八九".indexOf(k.group(1).replace('兩', '二')) + 1, big = k.group(2).equals("十") ? 10 : k.group(2).equals("百") ? 100 : 1000, more = k.group(3).isEmpty() ? 0 : ("一二三四五六七八九".indexOf(k.group(3)) + 1) * (big == 10 ? 1 : big / 10);
        return Math.min(CookieHeap.MAX, one * big + more);
    }
    /** "give", "pile", "away", "steal" or null. */
    static String wish(String text) {
        if (!on() || text == null || text.length() > 50) return null;
        String s = S2T.convert(When.half(text));
        if (CookieHeap.any() && AWAY.matcher(s).find()) return "away";
        if (PILE.matcher(s).find()) return NOPILE.matcher(s).find() ? null : "pile";                 // "I ate a lot of cookies yesterday": only talk
        if (STEAL.matcher(s).find()) return "steal";
        return GIVE.matcher(s).find() && !MINE.matcher(s).find() && !STORY.matcher(s).find() ? "give" : null;
    }
    static void command(Intent in, Mascot m, List<Mascot> to) {
        String w = wish(in.text);
        if ("pile".equals(w)) { pile(m, number(in.text)); return; }
        if ("away".equals(w)) { away(m); return; }
        if ("steal".equals(w)) { Mascot who = m; for (Piece p : pieces()) if (p.owner != null) who = p.owner; Brain.sayCategory(who, "cookie.guard", true); return; }
        int n = 0;
        for (Mascot x : to) if (full(x) && to.size() == 1) { Brain.sayCategory(x, "cookie.full", true); return; }
        for (Mascot x : to) { final Mascot y = x; Brain.later(250L * n++, () -> give(y)); }
    }
}
