/*
 * Decompiled with CFR 0.152.
 */
package com.group_finity.mascot;

import com.group_finity.mascot.DebugWindow;
import com.group_finity.mascot.Main;
import com.group_finity.mascot.Manager;
import com.group_finity.mascot.NativeFactory;
import com.group_finity.mascot.behavior.Behavior;
import com.group_finity.mascot.config.Configuration;
import com.group_finity.mascot.environment.Area;
import com.group_finity.mascot.environment.MascotEnvironment;
import com.group_finity.mascot.exception.CantBeAliveException;
import com.group_finity.mascot.hotspot.Hotspot;
import com.group_finity.mascot.image.MascotImage;
import com.group_finity.mascot.image.TranslucentWindow;
import com.group_finity.mascot.menu.JLongMenu;
import com.group_finity.mascot.neuro.Smooth;
import com.group_finity.mascot.sound.Sounds;
import java.awt.Cursor;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionListener;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.sampled.Clip;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

public class Mascot
implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final Logger log = Logger.getLogger(Mascot.class.getName());
    private static AtomicInteger lastId = new AtomicInteger();
    private final int id;
    private String imageSet;
    private final TranslucentWindow window = NativeFactory.getInstance().newTransparentWindow();
    private Manager manager = null;
    private Point anchor = new Point(0, 0);
    private MascotImage image = null;
    private boolean lookRight = false;
    private Behavior behavior = null;
    private int time = 0;
    private boolean animating = true;
    private boolean paused = false;
    private boolean dragging = false;
    private MascotEnvironment environment = new MascotEnvironment(this);
    private String sound = null;
    protected DebugWindow debugWindow = null;
    private ArrayList<String> affordances = new ArrayList(5);
    private ArrayList<Hotspot> hotspots = new ArrayList(5);
    private Point cursor = null;

    public Mascot(String imageSet) {
        this.id = lastId.incrementAndGet();
        this.imageSet = imageSet;
        log.log(Level.INFO, "Created a mascot ({0})", this);
        this.getWindow().setAlwaysOnTop(true);
        this.getWindow().asComponent().addMouseListener(new MouseAdapter(){

            @Override
            public void mousePressed(MouseEvent e) {
                Mascot.this.mousePressed(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                Mascot.this.mouseReleased(e);
            }
        });
        com.group_finity.mascot.neuro.Drop.accept(this, this.getWindow().asComponent());
        this.getWindow().asComponent().addMouseMotionListener(new MouseMotionListener(){

            @Override
            public void mouseMoved(MouseEvent e) {
                e = Smooth.inPicture(Mascot.this, e);
                if (Mascot.this.paused) {
                    Mascot.this.refreshCursor(false);
                } else if (Mascot.this.isHotspotClicked()) {
                    Mascot.this.setCursorPosition(e.getPoint());
                } else {
                    Mascot.this.refreshCursor(e.getPoint());
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                e = Smooth.inPicture(Mascot.this, e);
                if (Mascot.this.paused) {
                    Mascot.this.refreshCursor(false);
                } else if (Mascot.this.isHotspotClicked()) {
                    Mascot.this.setCursorPosition(e.getPoint());
                } else {
                    Mascot.this.refreshCursor(e.getPoint());
                }
            }
        });
    }

    public String toString() {
        return "mascot" + this.id;
    }

    private void mousePressed(MouseEvent event) {
        if (javax.swing.SwingUtilities.isLeftMouseButton(event)) com.group_finity.mascot.neuro.Brain.beforeMousePressed(this);
        if (!this.isPaused() && this.getBehavior() != null) {
            try {
                synchronized (this.engineLock()) {
                    this.getBehavior().mousePressed(Smooth.inPicture(this, event));
                }
            }
            catch (CantBeAliveException e) {
                log.log(Level.SEVERE, "Fatal Error", e);
                Main.showError(Main.getInstance().getLanguageBundle().getString("SevereShimejiErrorErrorMessage") + "\n" + e.getMessage() + "\n" + Main.getInstance().getLanguageBundle().getString("SeeLogForDetails"));
                this.dispose();
            }
        }
        if (javax.swing.SwingUtilities.isLeftMouseButton(event)) com.group_finity.mascot.neuro.Brain.onMousePressed(this);
    }

    private void mouseReleased(MouseEvent event) {
        boolean neuroClick = javax.swing.SwingUtilities.isLeftMouseButton(event) && !event.isPopupTrigger() && com.group_finity.mascot.neuro.Brain.onMouseReleased(this);
        if (event.isPopupTrigger() && !com.group_finity.mascot.neuro.Cookie.inHand()) {
            SwingUtilities.invokeLater(() -> this.showPopup(event.getX(), event.getY()));
        } else if (!this.isPaused() && this.getBehavior() != null) {
            try {
                synchronized (this.engineLock()) {
                    this.getBehavior().mouseReleased(Smooth.inPicture(this, event));
                }
            }
            catch (CantBeAliveException e) {
                log.log(Level.SEVERE, "Fatal Error", e);
                Main.showError(Main.getInstance().getLanguageBundle().getString("SevereShimejiErrorErrorMessage") + "\n" + e.getMessage() + "\n" + Main.getInstance().getLanguageBundle().getString("SeeLogForDetails"));
                this.dispose();
            }
        }
        if (neuroClick) com.group_finity.mascot.neuro.Brain.afterClick(this);
    }

    private void showPopup(int x, int y) {
        JPopupMenu popup = this.neuroPopup();
        this.getWindow().asComponent().requestFocus();
        popup.show(this.getWindow().asComponent(), x, y);
    }
    private JPopupMenu neuroPopup() {
        JPopupMenu popup = new JPopupMenu();
        popup.addPopupMenuListener(new PopupMenuListener(){

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                Mascot.this.setAnimating(true);
            }

            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                Mascot.this.setAnimating(false);
            }
        });
        JMenuItem increaseMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("CallAnother"));
        increaseMenu.addActionListener(event -> Main.getInstance().createMascot(this.imageSet));
        JMenuItem disposeMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("Dismiss"));
        disposeMenu.addActionListener(e -> this.dispose());
        JMenuItem gatherMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("FollowCursor"));
        gatherMenu.addActionListener(event -> this.getManager().setBehaviorAll(Main.getInstance().getConfiguration(this.imageSet), "ChaseMouse", this.imageSet));
        JMenuItem oneMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("DismissOthers"));
        oneMenu.addActionListener(event -> this.getManager().remainOne(this.imageSet));
        JMenuItem onlyOneMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("DismissAllOthers"));
        onlyOneMenu.addActionListener(event -> this.getManager().remainOne(this));
        JMenuItem restoreMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("RestoreWindows"));
        restoreMenu.addActionListener(event -> com.group_finity.mascot.neuro.Reach.restore(NativeFactory.getInstance().getEnvironment()));
        JMenuItem debugMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("RevealStatistics"));
        debugMenu.addActionListener(event -> {
            if (this.debugWindow == null) {
                this.debugWindow = new DebugWindow();
            }
            this.debugWindow.setVisible(true);
        });
        JMenuItem closeMenu = new JMenuItem(Main.getInstance().getLanguageBundle().getString("DismissAll"));
        closeMenu.addActionListener(e -> Main.getInstance().exit());
        JMenuItem pauseMenu = new JMenuItem(this.isAnimating() ? Main.getInstance().getLanguageBundle().getString("PauseAnimations") : Main.getInstance().getLanguageBundle().getString("ResumeAnimations"));
        pauseMenu.addActionListener(event -> this.setPaused(!this.isPaused()));
        JLongMenu submenu = new JLongMenu(Main.getInstance().getLanguageBundle().getString("SetBehaviour"), 30);
        submenu.setAutoscrolls(true);
        java.util.List<JMenuItem> neuroActs = new java.util.ArrayList<JMenuItem>();
        Configuration config = Main.getInstance().getConfiguration(this.getImageSet());
        Iterator<String> iterator = config.getBehaviorNames().iterator();
        while (iterator.hasNext()) {
            String behaviorName;
            final String command = behaviorName = iterator.next();
            try {
                Behavior behaviour = Main.getInstance().getConfiguration(this.getImageSet()).buildBehavior(command);
                if (behaviour.isHidden()) continue;
                JMenuItem item = new JMenuItem(Main.getInstance().getLanguageBundle().containsKey(behaviorName) ? Main.getInstance().getLanguageBundle().getString(behaviorName) : behaviorName.replaceAll("([a-z])(IE)?([A-Z])", "$1 $2 $3").replaceAll("  ", " "));
                String neuroWhy = null;
                try {
                    neuroWhy = NeuroExtras.menuBlockReason(this, config, behaviorName);
                } catch (Throwable neuroErr) {
                    neuroWhy = null;
                }
                if (neuroWhy != null) {
                    item.setEnabled(false);
                    item.setToolTipText(neuroWhy);
                }
                item.addActionListener(new ActionListener(){

                    @Override
                    public void actionPerformed(ActionEvent e) {
                        try {
                            Mascot.this.setBehavior(Main.getInstance().getConfiguration(Mascot.this.getImageSet()).buildBehavior(command));
                        }
                        catch (Exception err) {
                            log.log(Level.SEVERE, "Error ({0})", this);
                            Main.showError(Main.getInstance().getLanguageBundle().getString("CouldNotSetBehaviourErrorMessage") + "\n" + err.getMessage() + "\n" + Main.getInstance().getLanguageBundle().getString("SeeLogForDetails"));
                        }
                    }
                });
                neuroActs.add(item);
            }
            catch (Exception exception) {}
        }
        boolean neuroUi = true;
        try {                                                                   // Neuro v3: a small panel with pages instead of one long list (it was higher than the screen)
            closeMenu.setText("全部關閉（結束桌寵）");
            closeMenu.putClientProperty(com.group_finity.mascot.neuro.NeuroMenus.DANGER_KEY, Boolean.TRUE);
            com.group_finity.mascot.neuro.NeuroUi.panel(popup, this, neuroActs, java.util.Arrays.asList(gatherMenu, increaseMenu, restoreMenu, debugMenu), java.util.Arrays.asList(disposeMenu, oneMenu, onlyOneMenu, closeMenu), pauseMenu);
        } catch (Throwable neuroErr) { neuroUi = false; popup.removeAll(); log.log(Level.WARNING, "menu", neuroErr); }
        if (!neuroUi) {
            for (JMenuItem act : neuroActs) submenu.add(act);
            popup.add(increaseMenu);
            popup.add(new JSeparator());
            popup.add(gatherMenu);
            popup.add(restoreMenu);
            popup.add(debugMenu);
            popup.add(new JSeparator());
            popup.add(submenu);
            popup.add(new JSeparator());
            popup.add(pauseMenu);
            popup.add(new JSeparator());
            popup.add(disposeMenu);
            popup.add(oneMenu);
            popup.add(onlyOneMenu);
            popup.add(closeMenu);
        }
        popup.setLightWeightPopupEnabled(false);
        return popup;
    }

    private int neuroTroubles = 0;
    /** Neuro v3: something went wrong with this one. Without this the thread that moves everybody ended, and all of them stood still for good (a clone that went away in the middle of a hug). */
    private void neuroTrouble(RuntimeException e) {
        if (this.manager == null || !this.isAnimating()) return;                    // it is gone already
        if (this.neuroTroubles++ < 20) log.log(Level.WARNING, "Trouble with " + this + " in " + this.getBehavior(), e);
        try { this.setBehavior(Main.getInstance().getConfiguration(this.getImageSet()).buildBehavior("Fall")); } catch (Throwable t) { log.log(Level.FINE, "Fall", t); }
    }

    void tick() {
        this.environment.step();    // Neuro v3: the places inside a full-screen window follow the page
        if (this.isAnimating()) {
            if (this.getBehavior() != null) {
                try {
                    this.getBehavior().next();
                }
                catch (CantBeAliveException e) {
                    log.log(Level.SEVERE, "Fatal Error.", e);
                    Main.showError(Main.getInstance().getLanguageBundle().getString("CouldNotGetNextBehaviourErrorMessage") + "\n" + e.getMessage() + "\n" + Main.getInstance().getLanguageBundle().getString("SeeLogForDetails"));
                    this.dispose();
                }
                catch (RuntimeException e) { this.neuroTrouble(e); }
                this.setTime(this.getTime() + 1);
            }
            if (this.debugWindow != null) {
                this.debugWindow.setBehaviour(this.behavior.toString().substring(9, this.behavior.toString().length() - 1).replaceAll("([a-z])(IE)?([A-Z])", "$1 $2 $3").replaceAll("  ", " "));
                this.debugWindow.setShimejiX(this.anchor.x);
                this.debugWindow.setShimejiY(this.anchor.y);
                Area activeWindow = this.environment.getActiveIE();
                this.debugWindow.setWindowTitle(this.environment.getActiveIETitle());
                this.debugWindow.setWindowX(activeWindow.getLeft());
                this.debugWindow.setWindowY(activeWindow.getTop());
                this.debugWindow.setWindowWidth(activeWindow.getWidth());
                this.debugWindow.setWindowHeight(activeWindow.getHeight());
                Area workArea = this.environment.getWorkArea();
                this.debugWindow.setEnvironmentX(workArea.getLeft());
                this.debugWindow.setEnvironmentY(workArea.getTop());
                this.debugWindow.setEnvironmentWidth(workArea.getWidth());
                this.debugWindow.setEnvironmentHeight(workArea.getHeight());
            }
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    public void apply() {
        com.group_finity.mascot.neuro.Ledges.stepDone();
        try { this.neuroApply(); } catch (RuntimeException e) { this.neuroTrouble(e); }
    }
    private void neuroApply() {
        if (this.isAnimating()) {
            if (this.getImage() != null && Smooth.show(this, this.getWindow())) {
                com.group_finity.mascot.neuro.Brain.follow(this);
            } else if (this.getImage() != null) {
                this.getWindow().asComponent().setBounds(this.getBounds());
                this.getWindow().setImage(this.getImage().getImage());
                if (!this.getWindow().asComponent().isVisible()) {
                    this.getWindow().asComponent().setVisible(true);
                }
                this.getWindow().updateImage();
                com.group_finity.mascot.neuro.Brain.follow(this);
            } else if (this.getWindow().asComponent().isVisible()) {
                Smooth.hidden(this);
                this.getWindow().asComponent().setVisible(false);
            }
            if (!Sounds.isMuted() && this.sound != null && Sounds.contains(this.sound)) {
                Logger logger = log;
                synchronized (logger) {
                    Clip clip = Sounds.getSound(this.sound);
                    if (!clip.isRunning()) {
                        clip.stop();
                        clip.setMicrosecondPosition(0L);
                        clip.start();
                    }
                }
            }
        }
    }

    public void dispose() {
        log.log(Level.INFO, "destroy mascot ({0})", this);
        if (this.debugWindow != null) {
            this.debugWindow.setVisible(false);
            this.debugWindow = null;
        }
        this.animating = false;
        com.group_finity.mascot.neuro.Brain.disposed(this);
        Smooth.gone(this);
        final TranslucentWindow old = this.getWindow();
        // Closing a window waits for the event thread, and that one may be waiting for the engine (a click): the engine must not wait here (Neuro v3)
        if (SwingUtilities.isEventDispatchThread()) old.dispose(); else SwingUtilities.invokeLater(old::dispose);
        if (this.getManager() != null) {
            this.getManager().remove(this);
        }
    }

    private void refreshCursor(Point position) {
        if (com.group_finity.mascot.neuro.Petting.handle(this, position)) { this.getWindow().asComponent().setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)); return; }    // here the turtle can be picked up
        boolean useHand = com.group_finity.mascot.neuro.Petting.onHead(this, position) || this.hotspots.stream().anyMatch(hotspot -> hotspot.contains(this, position));
        this.refreshCursor(useHand);
    }

    private void refreshCursor(Boolean useHand) {
        this.getWindow().asComponent().setCursor(Cursor.getPredefinedCursor(useHand != false ? 12 : 0));
    }

    public Manager getManager() {
        return this.manager;
    }

    public void setManager(Manager manager) {
        this.manager = manager;
    }

    public Point getAnchor() {
        return this.anchor;
    }

    public void setAnchor(Point anchor) {
        this.anchor = anchor;
    }

    public MascotImage getImage() {
        return this.image;
    }

    public void setImage(MascotImage image) {
        this.image = image;
    }

    public boolean isLookRight() {
        return this.lookRight;
    }

    public void setLookRight(boolean lookRight) {
        this.lookRight = lookRight;
    }

    public Rectangle getBounds() {
        if (this.getImage() != null) {
            int top = this.getAnchor().y - this.getImage().getCenter().y;
            int left = this.getAnchor().x - this.getImage().getCenter().x;
            return new Rectangle(left, top, this.getImage().getSize().width, this.getImage().getSize().height);
        }
        return this.getWindow().asComponent().getBounds();
    }

    public int getTime() {
        return this.time;
    }

    private void setTime(int time) {
        this.time = time;
    }

    public Behavior getBehavior() {
        return this.behavior;
    }

    public void setBehavior(Behavior behavior) throws CantBeAliveException {
        synchronized (this.engineLock()) {
            this.behavior = behavior;
            this.behavior.init(this);
        }
    }

    /**
     * The engine locks its list of mascots, then the behaviour it moves. A click or a command that changes a behaviour from another thread has to
     * take them in the same order: starting a behaviour can ask for the list (how many are there?), and both would wait for each other forever (Neuro v3).
     */
    public Object engineLock() {
        Runnable look = com.group_finity.mascot.neuro.Brain.locking;
        if (look != null) look.run();
        Object list = com.group_finity.mascot.neuro.Brain.engineList(this.manager);
        return list != null ? list : this.hotspots;
    }

    public int getCount() {
        return com.group_finity.mascot.neuro.Brain.engineCount(this.manager, this.imageSet);
    }

    public int getTotalCount() {
        return com.group_finity.mascot.neuro.Brain.engineCount(this.manager, null);
    }

    private boolean isAnimating() {
        return this.animating && !this.paused;
    }

    /** False while its menu is open or it is paused (Neuro v3). */
    public boolean neuroAnimating() {
        return this.isAnimating();
    }

    /** Fades the mascot's window; 255 = normal (Neuro v3). */
    public void neuroAlpha(int alpha) {
        try { com.group_finity.mascot.win.WindowAlpha.set(this.getWindow(), alpha); } catch (Throwable t) { }
    }

    private void setAnimating(boolean animating) {
        this.animating = animating;
    }

    public TranslucentWindow getWindow() {
        return this.window;
    }

    public MascotEnvironment getEnvironment() {
        return this.environment;
    }

    public ArrayList<String> getAffordances() {
        return this.affordances;
    }

    public ArrayList<Hotspot> getHotspots() {
        return this.hotspots;
    }

    public void setImageSet(String set) {
        this.imageSet = set;
    }

    public String getImageSet() {
        return this.imageSet;
    }

    public String getSound() {
        return this.sound;
    }

    public void setSound(String name) {
        this.sound = name;
    }

    public boolean isPaused() {
        return this.paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean isDragging() {
        return this.dragging;
    }

    public void setDragging(boolean isDragging) {
        this.dragging = isDragging;
    }

    public boolean isHotspotClicked() {
        return this.cursor != null;
    }

    public Point getCursorPosition() {
        return this.cursor;
    }

    public void setCursorPosition(Point point) {
        this.cursor = point;
        if (point == null) {
            this.refreshCursor(false);
        } else {
            this.refreshCursor(point);
        }
    }
}

