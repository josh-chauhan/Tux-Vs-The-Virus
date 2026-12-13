/**
 * Worm class
 * Headless movement/AI logic for the BlueWorm enemies of wave 1.
 *
 * Worms spawn off either screen edge and walk toward Tux, but they may never
 * move past him: each worm's position is clamped against Tux every step.
 * - If Tux is low enough to reach (standing on the floor or the first/low
 *   platform row), the worm stops just short of him and cycles through
 *   waiting and attack animations, hitting him from the ground.
 * - If Tux is above the worm's vertical reach (the high platform), the worm
 *   keeps advancing until it is centred directly under him and then idles
 *   there, so it "waits under the high platform".
 *
 * Like World, this class holds no rendering code so the behaviour is
 * unit-testable: feed it a dt and the live World, assert on state/x.
 *
 * @author Purdue CS
 * @version April 10, 2026
 */
class Worm {

    /** High-level animation/behaviour state of one worm. */
    enum State { WALK, WAIT, ATTACK, DEATH }

    // Draw/collision size in render px: the 52x45 sprite content scaled so the
    // head reaches the first platform row's top (GROUND_Y - 34), i.e. exactly
    // tall enough that the worm visually touches the low platforms it can hit.
    static final int WIDTH = 39;
    static final int HEIGHT = 34;

    static final double SPEED = 55;        // px/s, slower than Tux's 95
    // Horizontal gap (worm left edge to Tux right edge) kept while attacking.
    static final double STANDOFF = 4;
    // A worm whose left edge closes to within this of Tux's right edge (and is
    // vertically in reach) counts as making contact, ending the run. The front
    // attacking worm parks at exactly STANDOFF, so this reads as "touching".
    static final double TOUCH_MARGIN = STANDOFF;
    // Max vertical distance, Tux's feet above the floor, a ground worm can
    // hit. The low platform row sits 34 px up (164-130), the high row 84 px,
    // so low Tux is attackable and high Tux is not. HEIGHT (34) matches the
    // low row exactly, so the sprite visually spans the reach that hits it.
    static final double VERTICAL_REACH = 40;

    static final int WALK_FRAME_MS = 100;   // per-frame duration by state
    static final int IDLE_FRAME_MS = 140;
    static final int ATTACK_FRAME_MS = 40;
    static final int ATTACK_MS = 16 * ATTACK_FRAME_MS;  // full attack cycle
    static final int WAIT_MS = 900;         // pause between attacks
    static final int DEATH_FRAME_MS = 80;   // death animation: 8 frames
    static final int DEATH_MS = 8 * DEATH_FRAME_MS;  // total death duration

    private double x;            // left edge, render px
    private double stateMs;      // time spent in the current state, ms
    private State state = State.WALK;
    // Personal gap kept from Tux when attacking, so several worms queuing
    // up to one of his sides stand next to each other instead of overlapping.
    private final double standoffExtra;
    // Which screen edge this worm spawned from: left-worms walk right and
    // mirror back toward the left edge; right-worms do the opposite.
    private final boolean fromLeft;

    /**
     * @param startX        left edge at spawn (just off one edge of the screen)
     * @param standoffExtra extra gap (px) kept from Tux while attacking
     * @param fromLeft      true if this worm spawns off the left edge, walking
     *                      right, and should be drawn facing right
     */
    Worm(double startX, double standoffExtra, boolean fromLeft) {
        x = startX;
        this.standoffExtra = standoffExtra;
        this.fromLeft = fromLeft;
    }

    /** Convenience: a right-edge worm, walking left. Used by the tests. */
    Worm(double startX, double standoffExtra) {
        this(startX, standoffExtra, false);
    }

    /**
     * Advance the worm one step against the live world, keeping its default
     * spawn standoff. Used by the tests and by dying worms (whose value is
     * never read, since a dying worm returns early).
     *
     * @param dt seconds elapsed this step (World.DT)
     * @param w  the world, for Tux's current pose and the floor line
     */
    void step(double dt, World w) {
        step(dt, w, standoffExtra);
    }

    /**
     * Advance the worm one step, overriding its queue standoff. The panel
     * re-ranks the living worms every tick and passes a fresh slot so the
     * queue closes up the instant a worm dies, instead of freezing survivors
     * at a stale gap behind where the dead worm used to stand.
     *
     * @param dt            seconds elapsed this step (World.DT)
     * @param w             the world, for Tux's current pose and the floor line
     * @param standoffExtra extra gap (px) kept from Tux while attacking
     */
    void step(double dt, World w, double standoffExtra) {
        stateMs += dt * 1000;
        // A dying worm only advances its animation; it stops moving and
        // stops reacting to Tux until the death animation finishes.
        if (state == State.DEATH) return;

        double tuxX = w.x();
        double tuxCenter = tuxX + w.spriteWidth() / 2.0;
        double tuxBottom = w.y() + w.spriteHeight();
        boolean reachable = (w.groundY() - tuxBottom) <= VERTICAL_REACH;

        // The edge of Tux this worm approaches, and the extreme x it may
        // occupy: just short of him when it can hit him, or centred under
        // him when he is out of reach above. Left-worms mirror the clamp so
        // they stop at his left edge and can only retreat back left.
        double nearEdge = fromLeft ? tuxX : tuxX + w.spriteWidth();
        double limit;
        if (reachable) {
            limit = fromLeft ? nearEdge - STANDOFF - standoffExtra - WIDTH
                             : nearEdge + STANDOFF + standoffExtra;
        } else {
            limit = tuxCenter - WIDTH / 2.0
                    + (fromLeft ? -standoffExtra / 2.0 : standoffExtra / 2.0);
        }
        // Tux walked right through the worm: keep the no-pass rule absolutely.
        if (fromLeft ? x > limit : x < limit) x = limit;
        // "Too far" = how far Tux has retreated from this worm: right-side
        // worms trail behind at larger x, left-side worms at smaller x.
        double tooFar = fromLeft ? limit - 1 : limit + 1;

        switch (state) {
            case WALK -> {
                x += (fromLeft ? SPEED : -SPEED) * dt;
                if (fromLeft ? x >= limit : x <= limit) {   // arrived: stop at the boundary
                    x = limit;
                    state = reachable ? State.ATTACK : State.WAIT;
                    stateMs = 0;
                }
            }
            case WAIT -> {
                if (fromLeft ? x < tooFar : x > tooFar) {   // Tux retreated: pursue again
                    state = State.WALK;
                    stateMs = 0;
                } else if (reachable) {    // Tux dropped into range: attack
                    state = State.ATTACK;
                    stateMs = 0;
                }
            }
            case ATTACK -> {
                if (fromLeft ? x < tooFar : x > tooFar) {   // Tux retreated: pursue again
                    state = State.WALK;
                    stateMs = 0;
                } else if (!reachable) {   // he climbed out of range: idle
                    state = State.WAIT;
                    stateMs = 0;
                } else if (stateMs >= WAIT_MS + ATTACK_MS) {
                    state = State.WAIT;    // finished one attack, pause
                    stateMs = 0;
                }
            }
            default -> { }                  // DEATH handled above
        }
    }

    /**
     * Kill this worm: switch into the death animation. Idempotent, so
     * multiple fireball hits in one step do not restart the cycle.
     */
    void die() {
        if (state == State.DEATH) return;
        state = State.DEATH;
        stateMs = 0;
    }

    /** True once the death animation has played all the way through. */
    boolean isDead() {
        return state == State.DEATH && stateMs >= DEATH_MS;
    }

    /** True during the lunging part of the attack cycle (no damage dealt yet). */
    boolean isStriking() {
        return state == State.ATTACK && stateMs >= WAIT_MS && stateMs < WAIT_MS + ATTACK_MS;
    }

    double x() { return x; }
    double centerX() { return x + WIDTH / 2.0; }
    State state() { return state; }
    boolean fromLeft() { return fromLeft; }

    /**
     * True when this worm has closed in on Tux and can reach him, i.e. it has
     * made contact. A worm is clamped so it never walks past Tux's right edge;
     * the front attacker parks at exactly STANDOFF px from it, so "left edge
     * within TOUCH_MARGIN of his right edge" means it is right on top of him.
     * Worms queued behind sit further right and do not count. A worm cannot
     * reach Tux who is standing high enough that his feet are more than
     * VERTICAL_REACH above the floor, so climbing out of reach is a dodge.
     * A dying worm never makes contact.
     */
    boolean touchesTux(World w) {
        if (state == State.DEATH) return false;
        double tuxBottom = w.y() + w.spriteHeight();
        boolean reachable = (w.groundY() - tuxBottom) <= VERTICAL_REACH;
        if (!reachable) return false;
        return fromLeft
                ? x + WIDTH >= w.x() - TOUCH_MARGIN
                : x <= w.x() + w.spriteWidth() + TOUCH_MARGIN;
    }

    /**
     * Index into the frame array of the sheet matching the current state.
     * During the attack state the worm holds an idle pose until the strike
     * begins, then cycles the attack sheet.
     */
    int frameIndex(int frameCount) {
        if (frameCount <= 0) return 0;
        if (state == State.DEATH) {
            // Play the death sheet once and hold on the last frame; the worm
            // is removed shortly after, so a clamped index looks cleaner than
            // looping the explosion.
            int idx = (int) (stateMs / DEATH_FRAME_MS);
            return Math.min(idx, frameCount - 1);
        }
        if (state == State.ATTACK) {
            return isStriking()
                    ? (int) (((stateMs - WAIT_MS) / ATTACK_FRAME_MS) % frameCount)
                    : (int) ((stateMs / IDLE_FRAME_MS) % frameCount);
        }
        int ms = state == State.WALK ? WALK_FRAME_MS : IDLE_FRAME_MS;
        return (int) ((stateMs / ms) % frameCount);
    }
}
