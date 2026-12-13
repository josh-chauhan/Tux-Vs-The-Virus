import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * World class
 * Headless game physics for step 3: gravity, jumping, and solid one-way
 * platform collision, with down-arrow drop-through.
 *
 * The simulation is deliberately free of any Swing/AWT rendering so it can be
 * unit-tested: feed it a fixed dt, a movement direction, and jump/drop
 * requests, then assert on the resulting position.
 *
 * Platform model (Smash-style one-way bars):
 * - You can jump up through a platform from below (no collision while rising).
 * - You land on it when your feet cross its top edge while falling.
 * - Holding down while standing on a platform makes you phase through it and
 *   fall, landing safely on any platform (or the floor) below.
 *
 * @author Purdue CS
 * @version April 10, 2026
 */
class World {

    /** Fixed time step the whole sim runs on, in seconds. */
    static final double DT = 0.064;

    // Tuned so a jump rises ~50 px. With Euler integration (gravity applied
    // before position) the discrete apex is V0^2/(2G) - V0*DT/2, so V0 is set
    // a little above the continuous value: 420^2/2800 - 420*0.032 = ~50 px.
    static final double GRAVITY = 1400;   // px/s^2, downward is +y
    static final double JUMP_VELOCITY = 420;  // px/s, initial upward speed
    static final double MOVE_SPEED = 95;  // px/s horizontal

    /** How long drop-through stays armed after pressing down (seconds). */
    static final double DROP_TIME = 0.18;

    private final int width;   // playfield width in render px
    private final int height;  // playfield height in render px
    // y of the solid floor Tux stands on. Defaults to the bottom edge; the
    // panel sets it to the visible ground line of the background photo.
    private double groundY;
    private final List<Rectangle> platforms = new ArrayList<>();

    // ----- Tux state (x, y are the top-left of his collision box) -----
    private double x, y;
    private double vy;                  // vertical velocity, px/s
    private int spriteW, spriteH;
    private boolean onGround;           // standing on a platform
    private double dropTimer;           // > 0 => ignore platform tops briefly
    private boolean facingLeft;
    private boolean walking;

    /**
     * @param width     playfield width in render px
     * @param height    playfield height in render px
     * @param spriteW   Tux collision width in px
     * @param spriteH   Tux collision height in px
     * @param startX    initial left-edge x of Tux
     * @param startY    initial top-edge y of Tux
     */
    World(int width, int height, int spriteW, int spriteH,
          double startX, double startY) {
        this.width = width;
        this.height = height;
        this.groundY = height;        // floor at the very bottom by default
        this.spriteW = spriteW;
        this.spriteH = spriteH;
        this.x = startX;
        this.y = startY;
    }

    /** Set the y of the solid floor (the background's visible ground line). */
    void setGroundY(double gy) {
        groundY = gy;
    }

    /** Add a one-way platform collision box (top edge = landing surface). */
    void addPlatform(Rectangle r) {
        platforms.add(r);
    }

    List<Rectangle> platforms() {
        return platforms;
    }

    /**
     * Advance the simulation by one fixed step.
     *
     * @param dir  -1 = left, 0 = none, +1 = right
     * @param jump true if jump was pressed this step (edge-triggered)
     * @param drop true if down is being held (drop-through while grounded)
     */
    void step(int dir, boolean jump, boolean drop) {
        // ----- horizontal: free movement, clamped to the screen edges -----
        walking = dir != 0;
        if (dir != 0) {
            facingLeft = dir < 0;
            x += dir * MOVE_SPEED * DT;
            if (x < 0) x = 0;
            if (x > width - spriteW) x = width - spriteW;
        }

        // ----- jump (only from a solid surface) -----
        if (jump && onGround) {
            vy = -JUMP_VELOCITY;
            onGround = false;
        }

        // ----- drop-through: while standing, holding down phases through -----
        if (drop && onGround) {
            onGround = false;
            dropTimer = DROP_TIME;
            vy = 0; // start the fall cleanly rather than inheriting old motion
        }
        if (dropTimer > 0) dropTimer -= DT;

        // ----- vertical: gravity then one-way collision against platform tops -----
        double prevBottom = y + spriteH;
        vy += GRAVITY * DT;
        y += vy * DT;

        onGround = false;
        if (vy >= 0 && dropTimer <= 0) {
            double newBottom = y + spriteH;
            Rectangle best = null; // highest landing surface crossed this step
            for (Rectangle p : platforms) {
                boolean overlapsX = x + spriteW > p.x && x < p.x + p.width;
                boolean crossedTop = prevBottom <= p.y + 1 && newBottom >= p.y;
                if (overlapsX && crossedTop) {
                    if (best == null || p.y < best.y) best = p;
                }
            }
            if (best != null) {
                y = best.y - spriteH;   // snap feet to the surface
                vy = 0;
                onGround = true;
            }
        }

        // The ground catches him (also reachable after dropping off a platform).
        if (y + spriteH >= groundY) {
            y = groundY - spriteH;
            vy = 0;
            onGround = true;
        }
    }

    /** True if Tux fell out of the playfield (respawn handled by the caller). */
    boolean fellOff() {
        return y > height;
    }

    double x() { return x; }
    double y() { return y; }
    double vy() { return vy; }
    int spriteWidth() { return spriteW; }
    int spriteHeight() { return spriteH; }
    boolean onGround() { return onGround; }
    boolean facingLeft() { return facingLeft; }
    boolean walking() { return walking; }
    boolean dropping() { return dropTimer > 0; }

    /** Teleport Tux (used for respawn after falling off). */
    void setLocation(double nx, double ny) {
        x = nx;
        y = ny;
        vy = 0;
        onGround = false;
        dropTimer = 0;
    }

    /**
     * Force Tux's facing without moving him. Used when firing at a mouse
     * click; walking in step() may turn him back on later ticks, which is
     * the intended behaviour.
     */
    void face(boolean left) {
        facingLeft = left;
    }

    double groundY() { return groundY; }
}
