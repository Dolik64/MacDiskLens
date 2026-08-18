package cz.jirkadolezal.macdisklens;

import cz.jirkadolezal.macdisklens.service.DuScanner;
import cz.jirkadolezal.macdisklens.service.MacSystemService;
import cz.jirkadolezal.macdisklens.ui.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class App {
    private App() {
    }

    public static void main(String[] args) {
        System.setProperty("apple.laf.useScreenMenuBar", "true");
        System.setProperty("apple.awt.application.name", "MacDiskLens");

        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // Swing's cross-platform look and feel remains available.
        }

        SwingUtilities.invokeLater(() -> {
            MainFrame frame = new MainFrame(new DuScanner(), new MacSystemService());
            frame.setVisible(true);
        });
    }
}
