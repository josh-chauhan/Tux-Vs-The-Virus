import java.awt.Rectangle;

/**
 * Fireball class
 * A projectile spat from Tux's mouth toward a mouse click.
 *
 * Deliberately headless (no Swing/AWT drawing, like World) so its motion math
 * is unit-testable: it travels in a straight line at constant speed, ages on
 * every step to drive its animation, and reports when it has left the
 * playfield. Later steps will reuse bounds() for hitting worms.
 *
 * @author Purdue CS
 * @version December 12, 2026
 */
class Fireball {

    // The sprite is a 16x16 pixel-art ball; the same box is the footprint.
    static final int SIZE = 16;

    // Mouth position inside the half-size Tux sprite, measured from the box's
    // top-left: ~19 px across (the beak tip in his natural right-facing art)
    // and ~11 px down. Named so GamePanel/testing can tune the spawn point.
    static final int MOUTH_X = 19;
    static final int MOUTH_Y = 11;

    // A click closer than this to the mouth counts as "on the muzzle".
    private static final double MIN_AIM_DIST = 1.0;

    private double x, y;            // center of the ball, in render px
    private final double vx, vy;    // px/s, constant: fireballs ignore gravity
    private long ageMs;             // time alive, drives the frame cycling

    /**
     * @param startX     spawn x (mouth center)
     * @param startY     spawn y (mouth center)
     * @param targetX    clicked x in game pixels
     * @param targetY    clicked y in game pixels
     * @param speed      constant travel speed in px/s
     * @param facingLeft Tux's facing; the fallback shot goes straight ahead
     */
    Fireball(double startX, double startY, double targetX, double targetY,
             double speed, boolean facingLeft) {
        x = startX;
        y = startY;
        double dx = targetX - startX;
        double dy = targetY - startY;
        double dist = Math.hypot(dx, dy);
        if (dist < MIN_AIM_DIST) {
            // Aiming at (nearly) the mouth would give a zero-length direction
            // (or NaN after normalizing); shoot straight ahead instead.
            vx = facingLeft ? -speed : speed;
            vy = 0;
        } else {
            // Unit vector from mouth to click, scaled to speed.
            vx = speed * dx / dist;
            vy = speed * dy / dist;
        }
    }

    /** Advance one step: straight-line motion plus animation aging. */
    void step(double dt) {
        x += vx * dt;
        y += vy * dt;
        ageMs += Math.round(dt * 1000);
    }

    /** True once the whole 16x16 box has left the w x h playfield. */
    boolean offscreen(int w, int h) {
        double half = SIZE / 2.0;
        return x + half <= 0 || x - half >= w
                || y + half <= 0 || y - half >= h;
    }

    /** Axis-aligned box centered on (x, y), for drawing and later hit tests. */
    Rectangle bounds() {
        double half = SIZE / 2.0;
        return new Rectangle((int) Math.round(x - half),
                (int) Math.round(y - half), SIZE, SIZE);
    }

    /**
     * Where a fireball spawns: Tux's beak tip in render px. Shared by
     * GamePanel and the tests so the two can never drift apart.
     *
     * @param tuxX       left edge of Tux's box
     * @param tuxY       top edge of Tux's box
     * @param tuxW       width of Tux's box
     * @param facingLeft true mirrors the x offset across the sprite
     * @return {mouthX, mouthY}
     */
    static double[] mouthPoint(double tuxX, double tuxY, int tuxW,
                               boolean facingLeft) {
        double mx = facingLeft ? tuxX + tuxW - MOUTH_X : tuxX + MOUTH_X;
        return new double[] {mx, tuxY + MOUTH_Y};
    }

    double x() { return x; }
    double y() { return y; }
    double vx() { return vx; }
    double vy() { return vy; }
    long ageMs() { return ageMs; }
}
