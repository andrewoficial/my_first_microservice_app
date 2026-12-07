package org.example.gui.devices.belead.emulation;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * Окно эмулятора BeLead.
 */
public class BeLeadEmulatorFrame extends JFrame {

    private final BeLeadEmulationPanel emulationPanel;

    public BeLeadEmulatorFrame() {
        super("BeLead — Эмулятор (COM)");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setSize(1050, 720);
        setLocationRelativeTo(null);
        emulationPanel = new BeLeadEmulationPanel();
        add(emulationPanel);
    }

    @Override
    public void dispose() {
        emulationPanel.shutdown();
        super.dispose();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new BeLeadEmulatorFrame().setVisible(true));
    }
}
