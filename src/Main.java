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

            // Title screen: when Enter is pressed, switch to the game
            TitleScreen title = new TitleScreen(() -> {
                cards.show(screens, "GAME");
                panel.requestFocusInWindow(); // so the game gets key presses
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

