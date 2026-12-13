import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Tux vs. The Virus - retro 2D title screen.
 *
 * The whole scene is rendered into a 320x200 offscreen buffer and blitted up
 * to the screen at a whole-number scale (in real device pixels, so Windows /
 * macOS display scaling can't smear it), letterboxed if the window doesn't
 * divide evenly.
 *
 * Text uses the 8bit16 pixel font. Its em is 8 font-pixels, so it is only
 * drawn at sizes 8, 16, 24... (1x, 2x, 3x) to keep every glyph pixel square.
 */
public class TitleScreen extends JPanel implements ActionListener {

    // Internal render resolution; the window shows this upscaled.
    private static final int W = 320;
    private static final int H = 200;
    private static final int SCALE = 3;  // preferred window scale

    
    private static final Font PIXEL_FONT = loadPixelFont();

    private final Timer timer = new Timer(33, this); // ~30 FPS
    private long t = 0; // global time in ms

    // ----- sprites (optional, loaded from static/) -----
    private BufferedImage tuxStand;
    private BufferedImage tuxWalkA;
    private BufferedImage tuxWalkB;
    private BufferedImage fireball;
    private BufferedImage background;

    // ----- pixel buffer -----
    private BufferedImage buffer;
    private Graphics2D bg2;

    // ----- state -----
    private boolean started = false;
    private int logoBottom = 74; // measured bottom edge of the logo, set each paint
    private final Runnable onStart; // what to do when Enter is pressed (set by Main)

    public TitleScreen(Runnable onStart) {
        this.onStart = onStart;
        setPreferredSize(new Dimension(W * SCALE, H * SCALE));
        setBackground(new Color(4, 4, 18));
        loadSprites();

        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !started) {
                    started = true;
                    timer.stop(); // stop animating the title
                    if (onStart != null) onStart.run(); // Main switches to the game

                }
            }
        });
        setFocusable(true);
        timer.start();
    }

    /**
     * Restore the title screen to its initial, waiting state so a "Play
     * Again?" from the game-over card shows "PRESS ENTER TO START" again and
     * a fresh Enter can launch a new run. Clears the started latch and restarts
     * the animation timer that was stopped when a run began.
     */
    public void reset() {
        started = false;
        if (!timer.isRunning()) timer.start();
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

    private void loadSprites() {
        tuxStand = half(tryRead("static/tuxSprites/stand-0.png"));
        tuxWalkA = half(tryRead("static/tuxSprites/walk-0.png"));
        tuxWalkB = half(tryRead("static/tuxSprites/walk-2.png"));
        fireball = tryRead("static/antivirus_fireball_8x.gif");
        background = coverScale(tryRead("static/backgrounds/cyberpunk-street.png"), W, H);
    }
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

    @Override
    public void actionPerformed(ActionEvent e) {
        t += 33;
        repaint();
    }

    // =====================================================================
    //  PAINTING
    // =====================================================================

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D screen = (Graphics2D) g0;


        // Everything is drawn into the low-res buffer with antialiasing off,
        // so glyphs and sprites keep crisp chunky edges.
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
        drawTitleLogo(g);
        drawGoalAndControls(g);
        drawTuxOnStreet(g);
        drawPressStart(g);
        g.dispose(); 


        screen.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        screen.drawImage(buffer, 0, 0, W * SCALE, H * SCALE, null);
        drawScanlines(screen, W * SCALE, H * SCALE);
    }

    private void ensureBuffer() {
        if (buffer == null) {
            buffer = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
            bg2 = buffer.createGraphics();
        } else {
            bg2 = buffer.createGraphics();
        }
    }




    /** Cyberpunk street backdrop (already scaled to W x H at load time). */
    private void drawBackground(Graphics2D g) {
        if (background == null) {
            g.setColor(new Color(10, 6, 22));
            g.fillRect(0, 0, W, H);
            return;
        }
        
        g.drawImage(background, 0, 0, null);

        // darken slightly so the logo and cards stay readable over bright neon
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
        g.setColor(new Color(6, 2, 18));
        g.fillRect(0, 0, W, H);
        g.setComposite(old);
    }

    /** The big beveled gradient logo, arcade style. */
    private void drawTitleLogo(Graphics2D g) {
        Font big = retroFont(Font.PLAIN, 24); // 3x
        Font mid = retroFont(Font.PLAIN, 16); // 2x

        String top = "TUX";
        String vs = "vs.";
        String bot = "THE VIRUS";

        g.setFont(big);
        FontMetrics fmB = g.getFontMetrics();
        g.setFont(mid);
        FontMetrics fmM = g.getFontMetrics();

        // slight slow vertical bob; whole pixels only so it doesn't jitter
        int bob = (int) Math.round(Math.sin(t * 0.0012) * 1.5);
        int gapPx = 4;
        int y = 12 + bob;


        g.setFont(big);
        drawBeveledText(g, top, centeredX(g, top), y + fmB.getAscent(),
                new Color(255, 214, 40), new Color(200, 60, 20), fmB);
        y += fmB.getAscent() + gapPx;

      g.setFont(mid);
        drawBeveledText(g, vs, centeredX(g, vs), y + fmM.getAscent(),
                new Color(255, 120, 60), new Color(120, 20, 20), fmM);
        y += fmM.getAscent() + gapPx;

        g.setFont(big);
        drawBeveledText(g, bot, centeredX(g, bot), y + fmB.getAscent(),
                new Color(120, 220, 255), new Color(20, 80, 160), fmB);
        y += fmB.getAscent();

        logoBottom = y - bob; // keep the cards steady while the logo bobs
    }

    /**
     * X that visually centres s across the screen. Uses the inked pixel
     * bounds, not stringWidth(), which counts the empty space after the last
     * glyph and pushes text left.
     */
    private static int centeredX(Graphics2D g, String s) {
        return cardCenterX(g, s, 0, W);
    }

    /** X that visually centres s inside the span [x, x + w). */
    private static int cardCenterX(Graphics2D g, String s, int x, int w) {
        Rectangle r = g.getFont()
                .createGlyphVector(g.getFontRenderContext(), s)
                .getPixelBounds(null, 0, 0);
        return x + (w - r.width) / 2 - r.x;
    }

    /** Draws text with a vertical gradient fill, dark outline, and drop shadow. */
    private void drawBeveledText(Graphics2D g, String s, int x, int baseline,
                                 Color top, Color bottom, FontMetrics fm) {
        Rectangle2D bounds = fm.getStringBounds(s, g);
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

    /**
     * Goal + controls cards. They start just below the logo's measured bottom
     * edge (logoBottom), so they can never overlap the title.
     */
    private void drawGoalAndControls(Graphics2D g) {
        Font h2 = retroFont(Font.PLAIN, 8);
        Font body = retroFont(Font.PLAIN, 8);

        int bw = 145, bh = 52;
        int gap = 6;
        int gx = W / 2 - bw - gap / 2;
        int cx = W / 2 + gap / 2;
        int y = logoBottom + 6;

        drawInfoCard(g, gx, y, bw, bh, h2, body, new Color(255, 190, 60), "GOAL",
                new String[]{   // 6 px per character: keep lines <= 22 chars
                    "Defeat waves of",
                    "computer viruses",
                    "to save GNUVille!"});

        drawInfoCard(g, cx, y, bw, bh, h2, body, new Color(90, 220, 255), "CONTROLS",
                new String[]{
                    "Arrows: move",
                    "Down: duck",
                    "Space/Up: jump",
                    "Click: fireball"});

        // fireball sprite next to controls if loaded
        if (fireball != null) {
            int fs = 12;
            g.drawImage(fireball, cx + bw - fs - 3, y + bh - fs - 3, fs, fs, null);
        }
    }

    private void drawInfoCard(Graphics2D g, int x, int y, int w, int h,
                              Font hFont, Font bFont,
                              Color accent, String heading, String[] lines) {
        // panel
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.78f));
        g.setColor(new Color(8, 12, 34));
        g.fillRect(x, y, w, h);
        g.setComposite(old);
        g.setColor(accent);
        g.drawRect(x, y, w, h);
        g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 90));
        g.drawRect(x - 1, y - 1, w + 2, h + 2);

        // heading: accent bar + centred label
        g.setFont(hFont);
        g.setColor(accent);
        g.fillRect(x + 1, y + 1, w - 2, 11);
        g.setColor(new Color(8, 12, 34));
        g.drawString(heading, cardCenterX(g, heading, x, w), y + 9);

        // body lines
        g.setFont(bFont);
        g.setColor(new Color(220, 228, 255));
        int ly = y + 22;
        for (String line : lines) {
            g.drawString(line, cardCenterX(g, line, x, w), ly);
            ly += 8;
        }
    }

    /** Tux patrols the street at the bottom, walk-cycling and turning around. */
    private void drawTuxOnStreet(Graphics2D g) {
        if (tuxStand == null) return;

        // already shrunk to half size at load time
        int sw = tuxStand.getWidth();
        int sh = tuxStand.getHeight();

        // short loop on the far left, so he never wanders under the cards
        int range = 30;
        int phase = (int) ((t / 90.0) % (range * 2));
        int tx = 8 + (phase < range ? phase : range * 2 - phase);
        boolean facingLeft = phase >= range;
        int ty = H - sh - 2;

        BufferedImage frame = (t / 160) % 2 == 0 ? tuxStand
                : (tuxWalkA != null ? tuxWalkA : tuxStand);

        if (facingLeft) {
            Graphics2D gg = (Graphics2D) g.create();
            gg.translate(tx + sw, ty);
            gg.scale(-1, 1);
            gg.drawImage(frame, 0, 0, sw, sh, null);
            gg.dispose();
        } else {
            g.drawImage(frame, tx, ty, sw, sh, null);
        }
    }

    /** Blinking "PRESS ENTER TO START" prompt. */
    private void drawPressStart(Graphics2D g) {
        String msg = started ? "LOADING..." : "PRESS ENTER TO START";
        double blink = (t / 500.0) % 2.0;
        float alpha = started ? 1f : (float) (blink < 1.0 ? 1.0 : 0.15);

        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        g.setFont(retroFont(Font.PLAIN, 16)); // 2x
        int x = centeredX(g, msg);
        int y = 176;

        // drop shadow for legibility over the bright street art
        g.setColor(new Color(0, 0, 0, 200));
        g.drawString(msg, x + 1, y + 1);
        g.setColor(new Color(255, 250, 205));
        g.drawString(msg, x, y);
        g.setComposite(old);
    }

    /** CRT scanline + vignette overlay for retro feel (screen space). */
    private void drawScanlines(Graphics2D g, int w, int h) {
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.10f));
        g.setColor(Color.BLACK);
        int step = SCALE * 2;
        for (int y = 0; y < h; y += step) {
            g.fillRect(0, y, w, SCALE);
        }
        // slow horizontal sweep highlight
        int bandH = 60;
        int sweep = (int) ((t * 0.06) % (h + bandH * 2)) - bandH;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.05f));
        g.setColor(Color.WHITE);
        g.fillRect(0, sweep, w, bandH);

        // vignette corners
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
        g.setColor(new Color(0, 0, 0, 70));
        g.setStroke(new BasicStroke(40, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 3; i++) {
            g.drawRoundRect(-26 - i * 26, -26 - i * 26,
                    w + 52 + i * 52, h + 52 + i * 52, 150 + i * 80, 150 + i * 80);
        }
        g.setComposite(old);
    }

    /**
     * The 8bit16 pixel font. Size must be a multiple of 8 (8 = 1x, 16 = 2x,
     * 24 = 3x). Style is ignored: Java's fake bold smears pixel fonts.
     */
    private Font retroFont(int style, float size) {
        return PIXEL_FONT.deriveFont(Font.PLAIN, size);
    }

    // =====================================================================
    //  MAIN
    // =====================================================================


}