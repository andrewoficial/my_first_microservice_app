package org.example.gui.plugins;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Window;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;

import org.example.gui.components.StyledTableFactory;
import org.example.plugins.PluginListing;
import org.example.plugins.PluginManager;

/**
 * Окно управления плагинами. Показывает все jar из папки, их версию и описание,
 * позволяет включить или отключить плагин без удаления файла.
 */
public final class PluginManagerWindow extends JDialog {

    private static final String[] COLUMNS = {"Плагин", "Версия", "Описание", "Состояние"};
    private static final Color HINT_COLOR = new Color(0xB2, 0x6B, 0x00);
    /** Зазоры основной раскладки окна, px. */
    private static final int MAIN_GAP = 10;
    /** Зазоры панели заголовка, px. */
    private static final int HEADER_GAP_V = 6;
    private static final int HEADER_GAP_H = 4;
    /** Размер шрифта заголовка, pt. */
    private static final float TITLE_FONT_SIZE = 14f;
    /** Минимальный размер окна, px. */
    private static final int MIN_WIDTH = 940;
    private static final int MIN_HEIGHT = 400;
    /** Ширины колонок таблицы, px. */
    private static final int COL_NAME = 200;
    private static final int COL_VERSION = 80;
    private static final int COL_DESC = 480;
    private static final int COL_STATE = 180;
    /** Зазоры панели кнопок, px. */
    private static final int BUTTONS_GAP = 8;

    private final PluginManager manager;
    private final DefaultTableModel model = StyledTableFactory.model(COLUMNS);
    private final JTable table = StyledTableFactory.create(model,
            column -> column == 1 || column == 3);
    private final JLabel summary = new JLabel();
    private List<PluginListing> rows = List.of();
    private final JButton enableButton = new JButton("Включить");
    private final JButton disableButton = new JButton("Отключить");

    public PluginManagerWindow(Window owner, PluginManager manager) {
        super(owner, "Плагины", ModalityType.APPLICATION_MODAL);
        if (manager == null) {
            throw new IllegalArgumentException("менеджер плагинов не задан");
        }
        this.manager = manager;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(MAIN_GAP, MAIN_GAP));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildTable(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        refresh();
        pack();
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));
        setLocationRelativeTo(owner);
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(HEADER_GAP_V, HEADER_GAP_H));
        JLabel title = new JLabel("Плагины из папки " + manager.folder());
        title.setFont(title.getFont().deriveFont(Font.BOLD, TITLE_FONT_SIZE));
        JLabel hint = new JLabel("Отключение не удаляет jar: решение сохраняется "
                + "в config/plugins.properties и применяется после перезапуска.");
        hint.setForeground(HINT_COLOR);
        header.add(title, BorderLayout.NORTH);
        header.add(summary, BorderLayout.CENTER);
        header.add(hint, BorderLayout.SOUTH);
        return header;
    }

    private JScrollPane buildTable() {
        StyledTableFactory.setWidths(table, COL_NAME, COL_VERSION, COL_DESC, COL_STATE);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        return StyledTableFactory.wrap(table);
    }

    private JPanel buildFooter() {
        JButton refreshButton = new JButton("Обновить");
        JButton addJarButton = new JButton("Добавить плагин");
        JButton closeButton = new JButton("Закрыть");
        refreshButton.addActionListener(event -> refresh());
        addJarButton.addActionListener(event -> addPluginJar());
        enableButton.addActionListener(event -> setSelectedEnabled(true));
        disableButton.addActionListener(event -> setSelectedEnabled(false));
        closeButton.addActionListener(event -> dispose());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, BUTTONS_GAP, 0));
        buttons.add(addJarButton);
        buttons.add(refreshButton);
        buttons.add(enableButton);
        buttons.add(disableButton);
        buttons.add(closeButton);

        JPanel footer = new JPanel(new BorderLayout());
        JLabel note = new JLabel("Выберите плагин в таблице, затем включите или отключите его.");
        note.setForeground(secondaryColor());
        footer.add(note, BorderLayout.WEST);
        footer.add(buttons, BorderLayout.EAST);
        return footer;
    }

    private void refresh() {
        List<PluginListing> listings = manager.listings();
        rows = List.copyOf(listings);
        model.setRowCount(0);
        for (PluginListing listing : listings) {
            model.addRow(new Object[]{
                    listing.title().isBlank() ? listing.fileName() : listing.title(),
                    listing.version().isBlank() ? "—" : listing.version(),
                    listing.description().isBlank() ? "—" : listing.description(),
                    stateText(listing)
            });
        }
        summary.setText(summaryText(listings));
        updateButtons();
    }

    /**
     * Кнопка «Добавить плагин»: проводник с фильтром jar, выбранный файл
     * копируется в папку плагинов (перезапись запрещена). После добавления —
     * обновление таблицы: сканер сразу покажет состояние нового jar.
     */
    private void addPluginJar() {
        javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
        chooser.setDialogTitle("Выберите jar-файл плагина");
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "Плагин (.jar)", "jar"));
        if (chooser.showOpenDialog(this) != javax.swing.JFileChooser.APPROVE_OPTION) {
            return;
        }
        java.io.File selected = chooser.getSelectedFile();
        try {
            java.nio.file.Path added = manager.installJar(selected.toPath());
            JOptionPane.showMessageDialog(this,
                    "Плагин добавлен: " + added.getFileName()
                            + ".\nДля загрузки классов перезапустите приложение.",
                    "Плагины", JOptionPane.INFORMATION_MESSAGE);
        }
        catch (Exception e) {
            JOptionPane.showMessageDialog(this,
                    "Не удалось добавить плагин: " + e.getMessage(),
                    "Плагины", JOptionPane.ERROR_MESSAGE);
        }
        refresh();
    }

    private void setSelectedEnabled(boolean enabled) {
        PluginListing selected = selectedListing();
        if (selected == null || !isToggleable(selected) || selected.card() == null) {
            return;
        }
        try {
            manager.setEnabled(selected.card().id(), enabled);
        }
        catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this,
                    "Не удалось сохранить состояние плагина: " + e.getMessage(),
                    "Плагины", JOptionPane.ERROR_MESSAGE);
            return;
        }
        refresh();
    }

    private PluginListing selectedListing() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        return modelRow >= 0 && modelRow < rows.size() ? rows.get(modelRow) : null;
    }

    private void updateButtons() {
        PluginListing selected = selectedListing();
        boolean toggleable = selected != null && isToggleable(selected);
        boolean compatible = selected != null
                && selected.status() == PluginListing.Status.COMPATIBLE;
        boolean disabled = selected != null
                && selected.status() == PluginListing.Status.DISABLED;
        enableButton.setEnabled(toggleable && disabled);
        disableButton.setEnabled(toggleable && compatible);
    }

    private static boolean isToggleable(PluginListing listing) {
        return listing.status() == PluginListing.Status.COMPATIBLE
                || listing.status() == PluginListing.Status.DISABLED;
    }

    private static String summaryText(List<PluginListing> listings) {
        if (listings.size() == 1 && isFolderProblem(listings.get(0))) {
            return listings.get(0).logLine();
        }
        long enabled = listings.stream()
                .filter(item -> item.status() == PluginListing.Status.COMPATIBLE)
                .count();
        long disabled = listings.stream()
                .filter(item -> item.status() == PluginListing.Status.DISABLED)
                .count();
        long broken = listings.size() - enabled - disabled;
        return "Найдено: " + listings.size() + " · подключено: " + enabled
                + " · отключено: " + disabled + " · с проблемами: " + broken;
    }

    private static boolean isFolderProblem(PluginListing listing) {
        return listing.status() == PluginListing.Status.NO_FOLDER
                || listing.status() == PluginListing.Status.EMPTY_FOLDER
                || listing.status() == PluginListing.Status.UNREADABLE_FOLDER;
    }

    private static String stateText(PluginListing listing) {
        return switch (listing.status()) {
            case COMPATIBLE -> "Подключён";
            case DISABLED -> "Отключён";
            case INCOMPATIBLE -> "Несовместим: " + listing.detail();
            case NOT_A_PLUGIN -> "Не плагин";
            case BROKEN -> "Ошибка: " + listing.detail();
            case NO_FOLDER, EMPTY_FOLDER, UNREADABLE_FOLDER -> "Папка недоступна";
        };
    }

    private static Color secondaryColor() {
        Color color = UIManager.getColor("Label.disabledForeground");
        return color == null ? Color.GRAY : color;
    }

}
