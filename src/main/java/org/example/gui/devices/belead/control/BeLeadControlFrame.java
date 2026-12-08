package org.example.gui.devices.belead.control;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Окно панели управления BeLead (чтение конфигурации, ноль/калибровка).
 */
public class BeLeadControlFrame extends JFrame {

    private final BeLeadControlPanel controlPanel;

    public BeLeadControlFrame() {
        super("BeLead — Панель управления (COM)");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setSize(1150, 640);
        setLocationRelativeTo(null);
        controlPanel = new BeLeadControlPanel();
        add(controlPanel);
    }

    @Override
    public void dispose() {
        controlPanel.shutdown();
        super.dispose();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new BeLeadControlFrame().setVisible(true));
    }
}
