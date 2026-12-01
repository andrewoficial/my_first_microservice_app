package org.example.gui.components;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.MouseEvent;
import java.util.function.IntPredicate;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;

/**
 * Единый вид таблиц со списками устройств: тёмный заголовок, полосатые строки,
 * тонкие границы и одинаковая высота строк. Чтобы окна не настраивали это заново.
 */
public final class StyledTableFactory {

    public static final Color STRIPE = new Color(0xF4F7FB);
    public static final Color HEADER_BG = new Color(0x2F4050);
    public static final Color BORDER = new Color(0xD5DCE5);
    public static final Color SELECTION_BG = new Color(0xDCEBFF);

    private StyledTableFactory() {
    }

    /** Не редактируемая модель с заданными колонками. */
    public static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    public static JTable create(DefaultTableModel model) {
        return create(model, column -> false, null);
    }

    public static JTable create(DefaultTableModel model, IntPredicate centeredColumns) {
        return create(model, centeredColumns, null);
    }

    /**
     * @param centeredColumns номера колонок, которые выравниваются по центру
     * @param tooltipProvider подсказка по строке; {@code null} — стандартная
     */
    public static JTable create(DefaultTableModel model, IntPredicate centeredColumns,
                                TooltipProvider tooltipProvider) {
        IntPredicate centers = centeredColumns == null ? column -> false : centeredColumns;
        JTable table = new JTable(model) {
            @Override
            public String getToolTipText(MouseEvent event) {
                if (tooltipProvider != null) {
                    String text = tooltipProvider.tooltip(event, this);
                    if (text != null) {
                        return text;
                    }
                }
                return super.getToolTipText(event);
            }
        };
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(28);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setSelectionBackground(SELECTION_BG);
        table.setSelectionForeground(Color.BLACK);
        table.setForeground(Color.BLACK);
        table.setDefaultRenderer(Object.class, new StyleCellRenderer(centers));

        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new StyleHeaderRenderer(centers));
        return table;
    }

    public static void setWidths(JTable table, int... widths) {
        int count = Math.min(widths.length, table.getColumnModel().getColumnCount());
        for (int i = 0; i < count; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    public static JScrollPane wrap(JTable table) {
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));
        scroll.getViewport().setBackground(Color.WHITE);
        return scroll;
    }

    @FunctionalInterface
    public interface TooltipProvider {
        String tooltip(MouseEvent event, JTable table);
    }

    private static final class StyleCellRenderer extends DefaultTableCellRenderer {

        private final IntPredicate centeredColumns;

        private StyleCellRenderer(IntPredicate centeredColumns) {
            this.centeredColumns = centeredColumns;
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column);
            label.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            label.setFont(table.getFont());
            label.setForeground(Color.BLACK);
            if (!isSelected) {
                label.setBackground(row % 2 == 0 ? table.getBackground() : STRIPE);
            }
            if (column == 0) {
                label.setFont(label.getFont().deriveFont(Font.BOLD));
            }
            label.setHorizontalAlignment(centeredColumns.test(column)
                    ? SwingConstants.CENTER : SwingConstants.LEFT);
            return label;
        }
    }

    private static final class StyleHeaderRenderer extends DefaultTableCellRenderer {

        private final IntPredicate centeredColumns;

        private StyleHeaderRenderer(IntPredicate centeredColumns) {
            this.centeredColumns = centeredColumns;
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column);
            label.setOpaque(true);
            label.setBackground(HEADER_BG);
            label.setForeground(Color.WHITE);
            label.setFont(table.getFont().deriveFont(Font.BOLD));
            label.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            label.setHorizontalAlignment(centeredColumns.test(column)
                    ? SwingConstants.CENTER : SwingConstants.LEFT);
            return label;
        }
    }
}
