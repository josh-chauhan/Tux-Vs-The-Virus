import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.swing.*;

/**
 * GamePanel class
 * A class that extends JPanel
 * Constructor sets background color, initializes the level geometry, and
 * starts an animation timer.
 *
 * The scene is rendered into a 320x200 offscreen buffer and blitted up to the
 * screen at a whole-number scale, using the same setup as TitleScreen so the
 * pixel art stays crisp.
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class GamePanel extends JPanel {

    // Internal render resolution; the window shows this upscaled.
    private static final int W = 320;
    private static final int H = 200;
    private static final int SCALE = 3;  // preferred window scale

    // Vertical reach of a normal jump, in render pixels. Half-size Tux is 31
    // px tall, so ~50 px (~1.6x his height) reads as a comfortable, realistic
    // single jump between platforms; the layout below uses it to space rows.
    private static final int JUMP_HEIGHT = 50;
    // y of the lower row of platforms (raised off the floor to leave room).
    private static final int LOW_Y = 130;

    // The floor Tux stands on: the visible ground line of the bulkhead
    // background, roughly 1.5 in above the bottom of the window. At SCALE 3 a
    // 600px-tall window maps to this 200px render buffer, so 1.5in (108 device
    // px) is about 36 render px -> y = 200 - 36 = 164.
    private static final double GROUND_Y = 164;

    // ----- fireball tuning -----
    private static final double FIREBALL_SPEED = 220;  // px/s, no gravity
    // Seconds between shots; clicks landing inside the window are dropped.
    private static final double FIRE_COOLDOWN = 0.80;
    // The source GIF animates at 80 ms per frame.
    private static final int FIREBALL_FRAME_MS = 80;

    // ----- wave 1 tuning -----
    // Worms come in from both screen edges: this many per side.
    private static final int WORMS_PER_SIDE = 10;
    // Calm window before wave 1 starts sending worms in.
    private static final double WORM_GRACE_PERIOD = 7.0;
    // Seconds between individual worm spawns once the grace period is over.
    private static final double WORM_SPAWN_INTERVAL = 1.0;

    // 8bit16 pixel font, the same one the title screen uses (see TitleScreen).
    private static final Font PIXEL_FONT = loadPixelFont();

    // ----- sprites (loaded from static/) -----
    private BufferedImage background;
    private BufferedImage platform;   // cropped 22x3 bar
    private BufferedImage tuxStand;   // half-size
    private BufferedImage tuxWalkA;   // half-size
    private BufferedImage tuxWalkB;   // half-size
    private BufferedImage tuxJump;    // half-size
    private BufferedImage[] fireballFrames = new BufferedImage[0];
    // BlueWorm sheets cropped to content and loaded in both orientations.
    // The art faces right: right-edge worms walk left and use the mirrored
    // copies; left-edge worms walk right and use the as-drawn copies.
    private BufferedImage[] wormWalkL = new BufferedImage[0];    // facing left
    private BufferedImage[] wormIdleL = new BufferedImage[0];
    private BufferedImage[] wormAttackL = new BufferedImage[0];
    private BufferedImage[] wormDeathL = new BufferedImage[0];
    private BufferedImage[] wormWalkR = new BufferedImage[0];    // facing right
    private BufferedImage[] wormIdleR = new BufferedImage[0];
    private BufferedImage[] wormAttackR = new BufferedImage[0];
    private BufferedImage[] wormDeathR = new BufferedImage[0];

    // ----- game state -----
    // All motion (gravity, jumping, platform collision) lives in the headless
    // World so it is unit-testable; this panel only feeds input and renders.
    private World world;
    private long walkClock = 0;          // ms spent walking, for frame cycling
    private final Set<Integer> heldKeys = new HashSet<>();
    private boolean jumpQueued = false;  // edge-triggered jump press
    private final List<Fireball> fireballs = new ArrayList<>();
    private final List<Worm> worms = new ArrayList<>();
    // Wave 1 waits out a grace period, then trickles worms in alternately from
    // both edges; spawnTimer counts down to the next spawn (starts at the
    // grace). wormsSpawned counts every worm, leftCount/rightCount each side.
    private int wormsSpawned = 0;
    private int leftCount = 0;
    private int rightCount = 0;
    private double spawnTimer = WORM_GRACE_PERIOD;
    // Elapsed ms for the wave banner's slow pulse (drawn like the title logo).
    private long bannerClock = 0;
    // Seconds left before the next shot is allowed; tick() counts it down.
    private double fireCooldown = 0;
    // Click is queued in the listener and consumed in tick(), like jumpQueued.
    private boolean clickQueued = false;
    private double clickX = 0;
    private double clickY = 0;

    // ----- game-over state -----
    // A worm touching Tux flips this true; tick() then freezes the scene and
    // paintComponent draws the "GAME OVER / Play Again?" card. The two buttons
    // are laid out in render px so the mouse hit-test (already converted to
    // render px) lines up with the drawn art.
    private boolean gameOver = false;
    // 0 = YES, 1 = NO; the keyboard highlight on the game-over card.
    private int overChoice = 0;
    private static final int YES_X = W / 2 - 46;
    private static final int NO_X = W / 2 + 6;
    private static final int BTN_Y = 124;
    private static final int BTN_W = 40;
    private static final int BTN_H = 18;
    // Wired by Main: YES returns to the title screen, NO exits the program.
    private Runnable onRestart;
    private Runnable onQuit;
    private Timer timer;

    // ----- pixel buffer -----
    private BufferedImage buffer;
    private Graphics2D bg2;

    public GamePanel(Color color) {
        setPreferredSize(new Dimension(W * SCALE, H * SCALE));
        setFocusable(true);
        setBackground(color);

        loadSprites();
        buildLevel();

        // The focus trap: arrows are Swing FocusTraversalKeys by default, so
        // they get consumed to move focus between components instead of
        // reaching this panel's KeyListener. Clearing them hands the arrows
        // back to the game.
        setFocusTraversalKeysEnabled(false);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                int c = e.getKeyCode();
                if (gameOver) {
                    // On the game-over card the arrows just move the
                    // YES/NO highlight and Enter/Space confirms the choice.
                    if (c == KeyEvent.VK_LEFT || c == KeyEvent.VK_RIGHT) {
                        overChoice = 1 - overChoice;
                        e.consume();
                        repaint();
                    } else if (c == KeyEvent.VK_ENTER || c == KeyEvent.VK_SPACE) {
                        chooseGameOver(overChoice);
                        e.consume();
                    }
                    return;
                }
                if (c == KeyEvent.VK_LEFT || c == KeyEvent.VK_RIGHT
                        || c == KeyEvent.VK_DOWN) {
                    heldKeys.add(c);
                    e.consume();
                } else if (c == KeyEvent.VK_SPACE || c == KeyEvent.VK_UP) {
                    jumpQueued = true;   // edge-trigger: jump once per press
                    e.consume();
                }
            }

            @Override
            public void keyReleased(KeyEvent e) {
                heldKeys.remove(e.getKeyCode());
            }
        });

        // Left click aims a fireball. The screen pixel is converted to game
        // space and queued here; the actual spawn happens in tick() so all
        // game-state mutation stays in the loop, same as the jump edge. While
        // the game-over card is up, the click instead selects YES/NO.
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() != MouseEvent.BUTTON1) return;
                // A click can steal focus from the panel; take it back so the
                // arrow keys keep reaching the KeyListener above.
                requestFocusInWindow();
                if (gameOver) {
                    int idx = overButtonAt(e.getX() / (double) SCALE,
                            e.getY() / (double) SCALE);
                    if (idx >= 0) chooseGameOver(idx);
                    return;
                }
                clickX = e.getX() / (double) SCALE;
                clickY = e.getY() / (double) SCALE;
                clickQueued = true;
            }
        });

        // One timer tick = one fixed physics step, then repaint. The timer is
        // started by startGame() (not here) so it never ticks behind the title
        // screen, and is stopped again when a run ends.
        timer = new Timer((int) (World.DT * 1000), e -> {
            tick();
            repaint();
        });
    }

    /**
     * Begin (or restart) a run: rebuild the level, clear every transient, and
     * start the loop. Main calls this when the title screen's Enter switches
     * to the GAME card, and after a game-over "YES" returns to the title.
     */
    void startGame() {
        buildLevel();
        fireballs.clear();
        worms.clear();
        wormsSpawned = 0;
        leftCount = 0;
        rightCount = 0;
        spawnTimer = WORM_GRACE_PERIOD;
        fireCooldown = 0;
        walkClock = 0;
        bannerClock = 0;
        heldKeys.clear();
        jumpQueued = false;
        clickQueued = false;
        gameOver = false;
        overChoice = 0;
        timer.restart();
    }

    /**
     * Resolve a game-over selection: 0 = YES (hand control back to the title
     * screen), 1 = NO (close the application). Stops the loop first so the
     * scene is frozen regardless of which way it goes.
     */
    private void chooseGameOver(int choice) {
        timer.stop();
        if (choice == 0) {
            if (onRestart != null) onRestart.run();
        } else if (onQuit != null) {
            onQuit.run();
        }
    }

    /**
     * Which button (0 = YES, 1 = NO) the render-space point (rx, ry) lands on,
     * or -1 when it misses both.
     */
    private static int overButtonAt(double rx, double ry) {
        if (ry < BTN_Y || ry >= BTN_Y + BTN_H) return -1;
        if (rx >= YES_X && rx < YES_X + BTN_W) return 0;
        if (rx >= NO_X && rx < NO_X + BTN_W) return 1;
        return -1;
    }

    /** Run-ending worm contact was detected; stop the loop and show the card. */
    private void triggerGameOver() {
        gameOver = true;
        overChoice = 0;
        timer.stop();
        repaint();
    }

    void setOnRestart(Runnable r) { this.onRestart = r; }

    void setOnQuit(Runnable r) { this.onQuit = r; }

    /** Advance the world one step from the current held-key state. */
    private void tick() {
        // The timer normally stops on game over, but a tick already queued on
        // the event thread may still land; bail out instead of simulating on.
        if (gameOver) return;
        int dir = (heldKeys.contains(KeyEvent.VK_RIGHT) ? 1 : 0)
                - (heldKeys.contains(KeyEvent.VK_LEFT) ? 1 : 0);
        boolean drop = heldKeys.contains(KeyEvent.VK_DOWN);
        boolean jump = jumpQueued;
        jumpQueued = false;

        world.step(dir, jump, drop);
        if (world.walking()) walkClock += (long) (World.DT * 1000);
        bannerClock += (long) (World.DT * 1000);

        if (fireCooldown > 0) fireCooldown -= World.DT;
        if (clickQueued) {
            clickQueued = false;
            if (fireCooldown <= 0) fireCooldown = fireAtClick();
        }
        stepFireballs();
        stepWorms();

        // Fell out of the world (dropped off the level): respawn at the top
        // platform so the test flow keeps going until wave/lose logic lands.
        if (world.fellOff()) {
            Rectangle top = topPlatform();
            double sx = top.x + (top.width - world.spriteWidth()) / 2.0;
            world.setLocation(sx, top.y - world.spriteHeight());
        }
    }

    /**
     * Spawn a fireball from the mouth toward the queued click. Turns Tux to
     * face the target first so the sprite and the fallback shot agree.
     *
     * @return the cooldown to start (seconds)
     */
    private double fireAtClick() {
        // Face the click first: the mouth offset mirrors with his facing, so
        // the spawn point has to be computed after the turn.
        world.face(clickX < world.x() + world.spriteWidth() / 2.0);
        double[] mouth = Fireball.mouthPoint(world.x(), world.y(),
                world.spriteWidth(), world.facingLeft());
        fireballs.add(new Fireball(mouth[0], mouth[1], clickX, clickY,
                FIREBALL_SPEED, world.facingLeft()));
        return FIRE_COOLDOWN;
    }

    /** Move every fireball one step, hit-test it against worms, drop useless ones. */
    private void stepFireballs() {
        Iterator<Fireball> it = fireballs.iterator();
        while (it.hasNext()) {
            Fireball f = it.next();
            f.step(World.DT);
            // A live worm touched by this fireball dies and consumes the shot.
            if (hitWorm(f)) {
                it.remove();
                continue;
            }
            // Gone once fully off the playfield, or after sinking past the
            // same floor line Tux stands on (shots aimed downward).
            if (f.offscreen(W, H) || f.y() - Fireball.SIZE / 2.0 >= world.groundY()) {
                it.remove();
            }
        }
    }

    /**
     * Kill the first non-dying worm whose body overlaps the fireball's box.
     *
     * @return true if a worm was hit (the caller removes the fireball)
     */
    private boolean hitWorm(Fireball f) {
        Rectangle fb = f.bounds();
        int wy = (int) Math.round(world.groundY() - Worm.HEIGHT);
        for (Worm worm : worms) {
            if (worm.state() == Worm.State.DEATH) continue;
            Rectangle wb = new Rectangle((int) Math.round(worm.x()), wy,
                    Worm.WIDTH, Worm.HEIGHT);
            if (fb.intersects(wb)) {
                worm.die();
                return true;
            }
        }
        return false;
    }

    /**
     * Wave 1: trickle worms in alternately from both screen edges and advance
     * their AI. (Combat/damage lands in a later wave; for now they only
     * approach and stop at Tux, per the Worm movement rules.)
     */
    private void stepWorms() {
        if (wormsSpawned < 2 * WORMS_PER_SIDE) {
            spawnTimer -= World.DT;
            if (spawnTimer <= 0) {
                // Alternate sides: even spawns come from the left, odd from
                // the right. Each worm starts a full body-width further off
                // its own edge and keeps a bigger standoff from Tux, so they
                // queue up behind each other instead of overlapping.
                boolean fromLeft = wormsSpawned % 2 == 0;
                int slot = fromLeft ? leftCount++ : rightCount++;
                double extra = slot * (Worm.WIDTH + 2);
                double startX = fromLeft ? -6 - extra - Worm.WIDTH : W + 6 + extra;
                worms.add(new Worm(startX, extra, fromLeft));
                wormsSpawned++;
                spawnTimer = WORM_SPAWN_INTERVAL;
            }
        }
        // Re-rank the living worms per side by their current closeness to Tux
        // and give each the queue slot for that rank. When one dies the
        // survivors shift up a rank, so each line closes toward Tux instead of
        // freezing with a stale gap behind the dead worm.
        List<Worm> left = new ArrayList<>();
        List<Worm> right = new ArrayList<>();
        for (Worm worm : worms) {
            if (worm.state() == Worm.State.DEATH) {
                worm.step(World.DT, world);   // dying: frozen, advance anim only
            } else if (worm.fromLeft()) {
                left.add(worm);
            } else {
                right.add(worm);
            }
        }
        // On the left side the front attacker has the largest x; on the
        // right, the smallest. Both rank into slot 0 first.
        left.sort(Comparator.comparingDouble(Worm::x).reversed());
        for (int i = 0; i < left.size(); i++) {
            left.get(i).step(World.DT, world, i * (Worm.WIDTH + 2));
        }
        right.sort(Comparator.comparingDouble(Worm::x));
        for (int i = 0; i < right.size(); i++) {
            right.get(i).step(World.DT, world, i * (Worm.WIDTH + 2));
        }
        // Drop worms whose death animation has finished playing.
        worms.removeIf(Worm::isDead);
        // Any live worm that made contact with Tux ends the run.
        for (Worm worm : worms) {
            if (worm.touchesTux(world)) {
                triggerGameOver();
                break;
            }
        }
    }

    private void loadSprites() {
        background = coverScale(tryRead("static/bulkhead-wallsx1.png"), W, H);

        // platform.png is a 32x32 sheet, but the visible bar is the 22x3
        // strip at (5, 15); crop it out once so it tiles/draws tightly.
        BufferedImage platFull = tryRead("static/platform.png");
        if (platFull != null) {
            platform = platFull.getSubimage(5, 15, 22, 3);
        }

        tuxStand = half(tryRead("static/tuxSprites/stand-0.png"));
        tuxWalkA = half(tryRead("static/tuxSprites/walk-0.png"));
        tuxWalkB = half(tryRead("static/tuxSprites/walk-2.png"));
        tuxJump = half(tryRead("static/tuxSprites/jump-0.png"));

        fireballFrames = loadGifFrames("static/antivirus_fireball_8x.gif");

        // BlueWorm sheets: Walk/Idle are 9 x 90px frames, Attack 16 x 90px,
        // Death 8 x 90px. The art faces right. Worms now come from both
        // edges, so each sheet is loaded once in its drawn orientation
        // (right-facing worms, i.e. the left-spawn crowd) and once mirrored
        // (left-facing worms, the right-spawn crowd). Cropping each frame to
        // its alpha bounding box first keeps the scaled sprite tight and the
        // feet aligned across frames.
        wormWalkR = loadSheet("static/BlueWorm/Walk.png", 9, 90);
        wormIdleR = loadSheet("static/BlueWorm/Idle.png", 9, 90);
        wormAttackR = loadSheet("static/BlueWorm/Attack.png", 16, 90);
        wormDeathR = loadSheet("static/BlueWorm/Death.png", 8, 90);
        wormWalkL = flipAll(wormWalkR);
        wormIdleL = flipAll(wormIdleR);
        wormAttackL = flipAll(wormAttackR);
        wormDeathL = flipAll(wormDeathR);
    }

    /** Mirror every frame of a sheet array (nulls passed through). */
    private static BufferedImage[] flipAll(BufferedImage[] frames) {
        BufferedImage[] out = new BufferedImage[frames.length];
        for (int i = 0; i < frames.length; i++) {
            out[i] = frames[i] == null ? null : flipHorizontal(frames[i]);
        }
        return out;
    }

    /**
     * Load one BlueWorm sheet: slice it into fixed-size cells, crop each to
     * its content, and nearest-resize to the Worm's draw size, keeping the
     * art's own right-facing orientation (see flipAll for the left set).
     * Returns an empty array when the file is unreadable (the worm still
     * moves; drawing falls back to a placeholder box).
     */
    private static BufferedImage[] loadSheet(String path, int frames, int cell) {
        BufferedImage sheet = tryRead(path);
        if (sheet == null) return new BufferedImage[0];
        BufferedImage[] out = new BufferedImage[frames];
        for (int i = 0; i < frames; i++) {
            BufferedImage cellImg =
                    sheet.getSubimage(i * cell, 0, cell, sheet.getHeight());
            Rectangle box = pixelBounds(cellImg);
            if (box == null) continue;   // fully transparent cell: skip
            BufferedImage crop = cellImg.getSubimage(box.x, box.y, box.width, box.height);
            out[i] = nearestResize(crop, Worm.WIDTH, Worm.HEIGHT);
        }
        return out;
    }

    /** Mirror an image left-to-right into a new ARGB image. */
    private static BufferedImage flipHorizontal(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.translate(src.getWidth(), 0);
        g.scale(-1, 1);
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    /**
     * Bounding box of the opaque pixels in an image, or null when there are
     * none. Used to trim the sheet's padding so scaling fills the sprite box.
     */
    private static Rectangle pixelBounds(BufferedImage img) {
        int minX = img.getWidth(), minY = img.getHeight();
        int maxX = -1, maxY = -1;
        for (int py = 0; py < img.getHeight(); py++) {
            for (int px = 0; px < img.getWidth(); px++) {
                if ((img.getRGB(px, py) >>> 24) != 0) {
                    if (px < minX) minX = px;
                    if (px > maxX) maxX = px;
                    if (py < minY) minY = py;
                    if (py > maxY) maxY = py;
                }
            }
        }
        return maxX < 0 ? null : new Rectangle(minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    /**
     *
     * Loads external font file
     * Defaults to monospaced if font is unreachable
     * @return Imported font
     */
    private static Font loadPixelFont() {
        try (InputStream in = new FileInputStream("static/fonts/8bit16.ttf")) {
            Font f = Font.createFont(Font.TRUETYPE_FONT, in);
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(f);
            return f;
        } catch (IOException | FontFormatException e) {
            System.err.println("Could not load 8bit16.ttf, using Monospaced: " + e);
            return new Font("Monospaced", Font.PLAIN, 8);
        }
    }

    /**
     * The 8bit16 pixel font. Size must be a multiple of 8 (8 = 1x, 16 = 2x,
     * 24 = 3x). Style is ignored: Java's fake bold smears pixel fonts.
     */
    private static Font retroFont(float size) {
        return PIXEL_FONT.deriveFont(Font.PLAIN, size);
    }

    /**
     * Load every frame of an animated GIF (ImageIO.read() returns only the
     * first) and nearest-neighbour shrink each to 16x16, so the original
     * 8x pixel art stays crisp. Area-averaging would muddy the pixels.
     *
     * @return the frame array, or an empty array when the file is unreadable
     */
    private static BufferedImage[] loadGifFrames(String path) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new File(path))) {
            ImageReader r = ImageIO.getImageReadersByFormatName("gif").next();
            r.setInput(iis);
            int n = r.getNumImages(true);
            BufferedImage[] frames = new BufferedImage[n];
            for (int i = 0; i < n; i++) {
                frames[i] = nearestResize(r.read(i), Fireball.SIZE, Fireball.SIZE);
            }
            r.dispose();
            return frames;
        } catch (IOException | IllegalArgumentException e) {
            return new BufferedImage[0]; // fireball sprite optional
        }
    }

    /** Nearest-neighbour resize: keeps hard pixel-art edges, unlike resize(). */
    private static BufferedImage nearestResize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    /**
     * Smash-style triangle of platforms: two low, one high, spread across the
     * playfield so walking left/right visibly moves Tux across the screen.
     * Each box is both a collision surface (World) and a draw location.
     */
    private void buildLevel() {
        world = new World(W, H,
                tuxStand != null ? tuxStand.getWidth() : 21,
                tuxStand != null ? tuxStand.getHeight() : 31,
                0, 0);
        world.setGroundY(GROUND_Y);             // match the background's floor
        world.addPlatform(new Rectangle(40, LOW_Y, 22, 3));                    // low, left
        world.addPlatform(new Rectangle(150, LOW_Y, 22, 3));                   // low, right
        world.addPlatform(new Rectangle(95, LOW_Y - JUMP_HEIGHT, 22, 3));      // high, middle

        // Start centred on the top platform.
        Rectangle top = topPlatform();
        world.setLocation(top.x + (top.width - world.spriteWidth()) / 2.0,
                top.y - world.spriteHeight());
    }

    /** The platform Tux respawns on: the one with the smallest y. */
    private Rectangle topPlatform() {
        Rectangle top = world.platforms().get(0);
        for (Rectangle r : world.platforms()) {
            if (r.y < top.y) top = r;
        }
        return top;
    }

    // =====================================================================
    //  IMAGE HELPERS (same approach as TitleScreen)
    // =====================================================================

    /** Smooth one-time resize (area averaging) into a new ARGB image. */
    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src.getScaledInstance(w, h, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        return out;
    }

    private static BufferedImage half(BufferedImage src) {
        if (src == null) return null;
        return resize(src, Math.max(1, src.getWidth() / 2), Math.max(1, src.getHeight() / 2));
    }

    /** Aspect-preserving "cover" scale + centre crop to exactly w x h. */
    private static BufferedImage coverScale(BufferedImage src, int w, int h) {
        if (src == null) return null;
        double s = Math.max((double) w / src.getWidth(), (double) h / src.getHeight());
        int dw = (int) Math.ceil(src.getWidth() * s);
        int dh = (int) Math.ceil(src.getHeight() * s);
        BufferedImage scaled = resize(src, dw, dh);
        return scaled.getSubimage((dw - w) / 2, (dh - h) / 2, w, h);
    }

    private static BufferedImage tryRead(String path) {
        try {
            return ImageIO.read(new File(path));
        } catch (IOException | IllegalArgumentException e) {
            return null; // sprite optional; we draw a fallback if missing
        }
    }

    // =====================================================================
    //  PAINTING
    // =====================================================================

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D screen = (Graphics2D) g0;

        // Everything is drawn into the low-res buffer with antialiasing off,
        // so sprites keep crisp chunky edges.
        ensureBuffer();
        Graphics2D g = bg2;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                           RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                           RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                           RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                           RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.clearRect(0, 0, W, H);

        drawBackground(g);
        drawPlatforms(g);
        drawTux(g);
        drawWorms(g);
        drawFireballs(g);
        drawWaveBanner(g);
        if (gameOver) drawGameOver(g);
        g.dispose();

        screen.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        screen.drawImage(buffer, 0, 0, W * SCALE, H * SCALE, null);
    }

    private void ensureBuffer() {
        if (buffer == null) {
            buffer = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        }
        bg2 = buffer.createGraphics();
    }

    /** Bulkhead walls backdrop (already scaled to W x H at load time). */
    private void drawBackground(Graphics2D g) {
        if (background == null) {
            g.setColor(new Color(10, 6, 22));
            g.fillRect(0, 0, W, H);
            return;
        }
        g.drawImage(background, 0, 0, null);
    }

    /** One cropped platform sprite per collision rect. */
    private void drawPlatforms(Graphics2D g) {
        for (Rectangle r : world.platforms()) {
            if (platform != null) {
                g.drawImage(platform, r.x, r.y, null);
            } else {
                g.setColor(new Color(160, 170, 190));
                g.fillRect(r.x, r.y, r.width, r.height);
            }
        }
    }

    /** Tux drawn from the World's simulated position, with pose and facing. */
    private void drawTux(Graphics2D g) {
        if (tuxStand == null || world == null) return;

        int sw = world.spriteWidth();
        int sh = world.spriteHeight();
        int tx = (int) Math.round(world.x());
        int ty = (int) Math.round(world.y());

        // Pose: airborne shows the jump sprite (unless dropping through),
        // walking alternates the two walk frames, idle shows stand.
        BufferedImage frame = tuxStand;
        if (!world.onGround() && !world.dropping()) {
            if (tuxJump != null) frame = tuxJump;
        } else if (world.walking()) {
            BufferedImage other = (walkClock / 128) % 2 == 0 ? tuxWalkA : tuxWalkB;
            if (other != null) frame = other;
        }

        if (world.facingLeft()) {
            Graphics2D gg = (Graphics2D) g.create();
            gg.translate(tx + sw, ty);
            gg.scale(-1, 1);
            gg.drawImage(frame, 0, 0, sw, sh, null);
            gg.dispose();
        } else {
            g.drawImage(frame, tx, ty, sw, sh, null);
        }
    }

    /**
     * Fireballs drawn last so they sit on top of Tux. Each spins independently
     * from frame 0 via its own age; the ball is round so it is not rotated to
     * its travel direction. Positions are rounded into the low-res buffer like
     * Tux, so the pixel art stays aligned.
     */
    private void drawFireballs(Graphics2D g) {
        for (Fireball f : fireballs) {
            Rectangle r = f.bounds();
            if (fireballFrames.length > 0) {
                int idx = (int) ((f.ageMs() / FIREBALL_FRAME_MS) % fireballFrames.length);
                if (fireballFrames[idx] != null) {
                    g.drawImage(fireballFrames[idx], r.x, r.y, null);
                    continue;
                }
            }
            // Fallback while the GIF is missing: a plain orange disc.
            g.setColor(new Color(255, 140, 0));
            g.fillOval(r.x, r.y, r.width, r.height);
        }
    }

    /**
     * Worms stand on the floor (feet on the ground line Tux also lands on),
     * scaled so their heads visually reach the first platform row. Sheets are
     * picked by spawn side: left-spawn worms walk right and use the art's own
     * orientation; right-spawn worms walk left and use the mirrored copies.
     */
    private void drawWorms(Graphics2D g) {
        if (world == null) return;
        int wy = (int) Math.round(world.groundY() - Worm.HEIGHT);
        // Reverse order: the closest worm (spawned first) draws on top.
        for (int i = worms.size() - 1; i >= 0; i--) {
            Worm worm = worms.get(i);
            int wx = (int) Math.round(worm.x());
            boolean left = worm.fromLeft();
            BufferedImage[] sheet;
            if (worm.state() == Worm.State.DEATH) {
                // hit by a fireball: play death once
                sheet = left ? wormDeathR : wormDeathL;
            } else if (worm.state() == Worm.State.ATTACK && worm.isStriking()) {
                // lunging: cycle the attack sheet
                sheet = left ? wormAttackR : wormAttackL;
            } else if (worm.state() == Worm.State.WALK) {
                sheet = left ? wormWalkR : wormWalkL;
            } else {
                sheet = left ? wormIdleR : wormIdleL;  // WAIT, or ATTACK wind-up
            }
            if (sheet.length > 0) {
                BufferedImage frame = sheet[worm.frameIndex(sheet.length)];
                if (frame != null) {
                    g.drawImage(frame, wx, wy, null);
                    continue;
                }
            }
            // Fallback while the sheets are missing: a blue placeholder.
            g.setColor(new Color(60, 140, 220));
            g.fillRect(wx, wy, Worm.WIDTH, Worm.HEIGHT);
        }
    }

    /**
     * The game-over card: a dimmed full-screen wash, then a panel styled like
     * the wave banner with "GAME OVER" in the logo's beveled gradient, a
     * "Play Again?" prompt, and YES/NO buttons. The selected button gets the
     * accent fill; the other is outlined only.
     */
    private void drawGameOver(Graphics2D g) {
        // dim the frozen scene behind the card
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, W, H);
        g.setComposite(old);

        int cw = 176;
        int chh = 110;
        int cx = W / 2 - cw / 2;
        int cy = H / 2 - chh / 2;
        Color accent = new Color(120, 220, 255);

        // panel
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.92f));
        g.setColor(new Color(8, 12, 34));
        g.fillRect(cx, cy, cw, chh);
        g.setComposite(old);
        g.setColor(accent);
        g.drawRect(cx, cy, cw, chh);
        g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 90));
        g.drawRect(cx - 1, cy - 1, cw + 2, chh + 2);

        // heading bar
        g.setFont(retroFont(8));
        g.setColor(accent);
        g.fillRect(cx + 1, cy + 1, cw - 2, 11);
        g.setColor(new Color(8, 12, 34));
        g.drawString("GAME OVER", centeredXIn(g, "GAME OVER", cx, cw), cy + 9);

        // "GAME OVER" big beveled line
        String over = "GAME OVER";
        g.setFont(retroFont(16));
        drawBeveledText(g, over, centeredXIn(g, over, cx, cw), cy + 46,
                new Color(255, 90, 90), new Color(140, 20, 30), g.getFontMetrics());

        // "Play Again?" prompt
        g.setFont(retroFont(8));
        g.setColor(new Color(220, 228, 255));
        g.drawString("Play Again?", centeredXIn(g, "Play Again?", cx, cw), cy + 66);

        // buttons
        drawOverButton(g, YES_X, BTN_Y, "YES", overChoice == 0);
        drawOverButton(g, NO_X, BTN_Y, "NO", overChoice == 1);
    }

    /** One game-over button; the selected one is filled, the other outlined. */
    private void drawOverButton(Graphics2D g, int x, int y, String label, boolean selected) {
        Color accent = new Color(120, 220, 255);
        if (selected) {
            g.setColor(accent);
            g.fillRect(x, y, BTN_W, BTN_H);
            g.setColor(new Color(8, 12, 34));
        } else {
            g.setColor(new Color(16, 24, 52));
            g.fillRect(x, y, BTN_W, BTN_H);
            g.setColor(accent);
            g.drawRect(x, y, BTN_W, BTN_H);
            g.setColor(new Color(220, 228, 255));
        }
        g.setFont(retroFont(8));
        g.drawString(label, centeredXIn(g, label, x, BTN_W), y + 12);
    }

    /**
     * "WAVE: 1 WORMS" box at the top of the playfield, styled after the
     * title screen cards: dark translucent panel, cyan double-border, solid
     * accent heading bar, 8bit16 pixel font. The heading is the card's
     * "WAVE: 1"; "WORMS" below uses the logo's cyan/blue gradient text.
     */
    private void drawWaveBanner(Graphics2D g) {
        String heading = "WAVE: 1";
        String sub = "WORMS";
        int bw = 96;
        int bh = 32;
        int x = W / 2 - bw / 2;
        int y = 4;
        Color accent = new Color(120, 220, 255);   // the logo's "THE VIRUS" cyan

        // panel
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.78f));
        g.setColor(new Color(8, 12, 34));
        g.fillRect(x, y, bw, bh);
        g.setComposite(old);
        g.setColor(accent);
        g.drawRect(x, y, bw, bh);
        g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 90));
        g.drawRect(x - 1, y - 1, bw + 2, bh + 2);

        // heading bar + centred label
        g.setFont(retroFont(8));
        g.setColor(accent);
        g.fillRect(x + 1, y + 1, bw - 2, 11);
        g.setColor(new Color(8, 12, 34));
        g.drawString(heading, centeredXIn(g, heading, x, bw), y + 9);

        // "WORMS" in the logo's gradient, with a gentle bob like the title
        Font big = retroFont(16);                  // 2x
        g.setFont(big);
        int bob = (int) Math.round(Math.sin(bannerClock * 0.0012) * 1.0);
        drawBeveledText(g, sub, centeredXIn(g, sub, x, bw), y + 27 + bob,
                new Color(120, 220, 255), new Color(20, 80, 160), g.getFontMetrics());
    }

    /**
     * X that visually centres s inside the span [x, x + w). Uses the inked
     * pixel bounds, not stringWidth(), which counts the empty space after the
     * last glyph and pushes text left (same technique as TitleScreen).
     */
    private static int centeredXIn(Graphics2D g, String s, int x, int w) {
        Rectangle r = g.getFont()
                .createGlyphVector(g.getFontRenderContext(), s)
                .getPixelBounds(null, 0, 0);
        return x + (w - r.width) / 2 - r.x;
    }

    /** Draws text with a vertical gradient fill, dark outline, and drop shadow. */
    private void drawBeveledText(Graphics2D g, String s, int x, int baseline,
                                 Color top, Color bottom, FontMetrics fm) {
        java.awt.geom.Rectangle2D bounds = fm.getStringBounds(s, g);
        int th = (int) bounds.getHeight();
        int ty = baseline - fm.getAscent();

        // drop shadow
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.6f));
        g.setColor(Color.BLACK);
        g.drawString(s, x + 1, baseline + 1);
        g.setComposite(old);

        // gradient fill via clip
        Shape clip = g.getClip();
        g.setClip(x, ty, (int) bounds.getWidth(), th);
        g.setPaint(new GradientPaint(0, ty, top, 0, ty + th, bottom));
        g.drawString(s, x, baseline);

        // outline pass
        g.setClip(clip);
        g.setColor(new Color(10, 10, 24));
        for (int[] d : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
            g.drawString(s, x + d[0], baseline + d[1]);
        }
        // redraw gradient on top of outline ring
        g.setClip(x, ty, (int) bounds.getWidth(), th);
        g.setPaint(new GradientPaint(0, ty, top, 0, ty + th, bottom));
        g.drawString(s, x, baseline);
        g.setClip(clip);
    }

}
