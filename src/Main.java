import java.awt.*;
import javax.swing.*;

/**
 * Main class
 * Creates the SwingUtilities invoke later
 * Initializes the GamePanel object and adds sprites
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

public class Main {

    // Main method for the program
    public static void main(String[] args) {
        // Run the GUI
        createGUI();
    }

    /*
     * Declares the invokeLater()
     * Sets up the JFrame and GamePanel
     * Adds sprites to the GamePanel
     */
    private static void createGUI() {
        SwingUtilities.invokeLater(() -> {
            // Initialize JFrame
            JFrame frame = new JFrame("Tux vs. The Virus");

            // CardLayout shows one screen at a time
            CardLayout cards = new CardLayout();
            JPanel screens = new JPanel(cards);
            GamePanel panel = new GamePanel(Color.decode("#0a0616"));

            // Title screen: when Enter is pressed, switch to the game and start
            // a fresh run. The panel's loop is started here (not in its
            // constructor) so it never ticks behind the title screen.
            TitleScreen title = new TitleScreen(() -> {
                cards.show(screens, "GAME");
                panel.startGame();
                panel.requestFocusInWindow(); // so the game gets key presses
            });

            // Game-over YES: rebuild the title's "started" latch, go back to
            // the title card, and resume its animation.
            panel.setOnRestart(() -> {
                title.reset();
                cards.show(screens, "TITLE");
                title.requestFocusInWindow();
            });

            // Game-over NO: dispose the window and exit the JVM cleanly.
            panel.setOnQuit(() -> {
                frame.dispose();
                System.exit(0);
            });

            screens.add(title, "TITLE");
            screens.add(panel, "GAME");

            // Set up the frame parameters and make visible
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setLocationRelativeTo(null);
            frame.add(screens);
            frame.pack();
            frame.setResizable(false);
            frame.setVisible(true);

            title.requestFocusInWindow();  // so Enter reaches the title screen
        });
    }
}

