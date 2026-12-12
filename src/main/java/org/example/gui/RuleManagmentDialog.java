package org.example.gui;

import static org.example.gui.utilites.GuiUtilities.changeFont;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.Toolkit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import lombok.extern.slf4j.Slf4j;
import org.example.services.connectionPool.AnyPoolService;
import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.properties.MyProperties;
import org.example.services.uiagnistic.CustomRulesService;

/**
 * Тонкое окно «Пользовательские правила». Шаблоны, создание и связки живут в
 * {@link CustomRulesService}.
 */
@Slf4j
public class RuleManagmentDialog extends JDialog {
    private final CustomRulesService rules;

    private JPanel JP_RuleCreate;
    private JComboBox JC_SampleRules;
    private JButton BT_SelectTemplate;
    private JPanel JP_Arguments;
    private JButton BT_CreateRule;
    private JPanel JP_RuleAssociate;
    private JButton BT_Refresh;
    private JComboBox JC_Clients;
    private JComboBox<CustomRulesService.RuleRow> JC_Rules;
    private JButton BT_AddPair;
    private JPanel JP_ExistingRules;
    private JComboBox<CustomRulesService.PairRow> JC_ExistPair;
    private JButton BT_RemovePair;
    private JPanel mainPanel;

    private final Map<String, JComponent> inputs = new LinkedHashMap<>();
    private List<CustomRulesService.FieldSpec> fields = List.of();
    private String selectedTemplateId;

    public RuleManagmentDialog(MyProperties prop, AnyPoolService anyPoolService, AnswerStorage answerStorage) {
        this(new CustomRulesService(answerStorage));
        if (anyPoolService == null) {
            log.warn("В конструктор RuleManagmentDialog передан null anyPoolService");
        }
    }

    public RuleManagmentDialog(CustomRulesService rules) {
        if (rules == null) {
            throw new IllegalArgumentException("CustomRulesService is null");
        }
        this.rules = rules;
        setModal(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(mainPanel);
        installRenderers();

        BT_SelectTemplate.addActionListener(e -> selectTemplate());
        BT_CreateRule.addActionListener(e -> createRule());
        BT_AddPair.addActionListener(e -> bindSelected());
        BT_RemovePair.addActionListener(e -> unbindSelected());
        BT_Refresh.addActionListener(e -> fillFromSnapshot());
        fillFromSnapshot();
    }

    private void installRenderers() {
        JC_SampleRules.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                Object shown = value instanceof CustomRulesService.Template template ? template.title() : value;
                return super.getListCellRendererComponent(list, shown, index, isSelected, cellHasFocus);
            }
        });
        JC_Clients.setRenderer(labelRenderer());
        JC_Rules.setRenderer(labelRenderer());
        JC_ExistPair.setRenderer(labelRenderer());
    }

    private DefaultListCellRenderer labelRenderer() {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean isSelected, boolean cellHasFocus) {
                String text = value == null ? "" : labelOf(value);
                return super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
            }
        };
    }

    private static String labelOf(Object value) {
        if (value instanceof CustomRulesService.ClientRow row) {
            return row.label();
        }
        if (value instanceof CustomRulesService.RuleRow row) {
            return row.label();
        }
        if (value instanceof CustomRulesService.PairRow row) {
            return row.label();
        }
        return String.valueOf(value);
    }

    private void selectTemplate() {
        Object selected = JC_SampleRules.getSelectedItem();
        if (!(selected instanceof CustomRulesService.Template template)) {
            return;
        }
        selectedTemplateId = template.id();
        JP_Arguments.removeAll();
        JP_Arguments.setLayout(new BoxLayout(JP_Arguments, BoxLayout.PAGE_AXIS));
        inputs.clear();
        try {
            fields = rules.fields(selectedTemplateId);
        }
        catch (IllegalArgumentException ex) {
            showError(ex);
            return;
        }
        for (CustomRulesService.FieldSpec field : fields) {
            JComponent input = createInputField(field);
            if (input == null) {
                continue;
            }
            input.setName(field.name());
            JP_Arguments.add(new JLabel(field.name() + ":"));
            JP_Arguments.add(input);
            inputs.put(field.name(), input);
        }
        JP_Arguments.revalidate();
        JP_Arguments.repaint();
    }

    private void createRule() {
        if (selectedTemplateId == null || fields.isEmpty()) {
            log.warn("Нет списка параметров для считывания из GUI");
            return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (CustomRulesService.FieldSpec field : fields) {
            JComponent input = inputs.get(field.name());
            if (input == null) {
                log.warn("Для параметра " + field.name() + " не было найдено поле ввода");
                continue;
            }
            values.put(field.name(), readInput(input));
        }
        try {
            rules.create(selectedTemplateId, values);
        }
        catch (RuntimeException ex) {
            showError(ex);
            return;
        }
        fillFromSnapshot();
    }

    private void bindSelected() {
        CustomRulesService.ClientRow client =
                (CustomRulesService.ClientRow) JC_Clients.getSelectedItem();
        CustomRulesService.RuleRow rule =
                (CustomRulesService.RuleRow) JC_Rules.getSelectedItem();
        if (client == null || rule == null) {
            return;
        }
        try {
            rules.bind(client.index(), rule.index());
        }
        catch (RuntimeException ex) {
            showError(ex);
            return;
        }
        fillFromSnapshot();
    }

    private void unbindSelected() {
        if (JC_Rules.getSelectedIndex() == -1) {
            return;
        }
        CustomRulesService.ClientRow client =
                (CustomRulesService.ClientRow) JC_Clients.getSelectedItem();
        CustomRulesService.RuleRow rule =
                (CustomRulesService.RuleRow) JC_Rules.getSelectedItem();
        if (client == null || rule == null) {
            return;
        }
        try {
            rules.unbind(client.index(), rule.index());
        }
        catch (RuntimeException ex) {
            showError(ex);
            return;
        }
        fillFromSnapshot();
    }

    private void fillFromSnapshot() {
        CustomRulesService.Snapshot snapshot = rules.snapshot();
        JC_SampleRules.removeAllItems();
        for (CustomRulesService.Template template : snapshot.templates()) {
            JC_SampleRules.addItem(template);
        }
        JC_Rules.removeAllItems();
        for (CustomRulesService.RuleRow rule : snapshot.rules()) {
            JC_Rules.addItem(rule);
        }
        JC_Clients.removeAllItems();
        for (CustomRulesService.ClientRow client : snapshot.clients()) {
            JC_Clients.addItem(client);
        }
        JC_ExistPair.removeAllItems();
        for (CustomRulesService.PairRow pair : snapshot.pairs()) {
            JC_ExistPair.addItem(pair);
        }
        repaint();
        resizeFrame();
    }

    private void resizeFrame() {
        Dimension dim = Toolkit.getDefaultToolkit().getScreenSize();
        this.setSize(dim.width / 2, dim.height / 2);
    }

    private void showError(RuntimeException ex) {
        log.error(ex.getMessage());
        JOptionPane.showMessageDialog(this, ex.getMessage() == null ? "Ошибка" : ex.getMessage());
    }

    private JComponent createInputField(CustomRulesService.FieldSpec field) {
        if (field == null || field.name() == null || field.name().isEmpty() || field.type() == null) {
            log.warn("Пустое поле параметра");
            return null;
        }
        return switch (field.type().toUpperCase()) {
            case "FLOAT" -> changeFont(new JSpinner(new SpinnerNumberModel(
                    0.1, field.min(), field.max(), 0.1)));
            case "INT" -> new JTextField(10);
            case "BOOLEAN" -> new JCheckBox();
            case "ENUM" -> new JComboBox<>(field.options().toArray(String[]::new));
            default -> new JTextField(20);
        };
    }

    private String readInput(JComponent component) {
        if (component instanceof JSpinner spinner) {
            return spinner.getValue().toString();
        }
        if (component instanceof JCheckBox checkBox) {
            return checkBox.isSelected() ? "true" : "false";
        }
        if (component instanceof JComboBox<?> combo) {
            Object selected = combo.getSelectedItem();
            return selected == null ? "" : selected.toString();
        }
        if (component instanceof JTextField text) {
            return text.getText();
        }
        return "";
    }

    {
// GUI initializer generated by IntelliJ IDEA GUI Designer
// >>> IMPORTANT!! <<<
// DO NOT EDIT OR ADD ANY CODE HERE!
        $$$setupUI$$$();
    }

    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        mainPanel = new JPanel();
        mainPanel.setLayout(new GridLayoutManager(7, 1, new Insets(0, 0, 0, 0), -1, -1));
        JP_RuleCreate = new JPanel();
        JP_RuleCreate.setLayout(new GridLayoutManager(3, 2, new Insets(0, 0, 0, 0), -1, -1));
        mainPanel.add(JP_RuleCreate, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        JC_SampleRules = new JComboBox();
        JP_RuleCreate.add(JC_SampleRules, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        BT_SelectTemplate = new JButton();
        BT_SelectTemplate.setText("Выбрать");
        JP_RuleCreate.add(BT_SelectTemplate, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        JP_Arguments = new JPanel();
        JP_Arguments.setLayout(new GridLayoutManager(2, 1, new Insets(0, 0, 0, 0), -1, -1));
        JP_RuleCreate.add(JP_Arguments, new GridConstraints(1, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JLabel label1 = new JLabel();
        label1.setText("2. Заполните шаблон (параметры) правила");
        JP_Arguments.add(label1, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer1 = new Spacer();
        JP_Arguments.add(spacer1, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        BT_CreateRule = new JButton();
        BT_CreateRule.setText("Создать правило");
        JP_RuleCreate.add(BT_CreateRule, new GridConstraints(2, 0, 1, 2, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer2 = new Spacer();
        mainPanel.add(spacer2, new GridConstraints(6, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        JP_RuleAssociate = new JPanel();
        JP_RuleAssociate.setLayout(new GridLayoutManager(3, 3, new Insets(0, 0, 0, 0), -1, -1));
        mainPanel.add(JP_RuleAssociate, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        BT_Refresh = new JButton();
        BT_Refresh.setText("Обновить окно");
        JP_RuleAssociate.add(BT_Refresh, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        JC_Clients = new JComboBox();
        JP_RuleAssociate.add(JC_Clients, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        JC_Rules = new JComboBox();
        JP_RuleAssociate.add(JC_Rules, new GridConstraints(2, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        BT_AddPair = new JButton();
        BT_AddPair.setText("Связать");
        JP_RuleAssociate.add(BT_AddPair, new GridConstraints(2, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label2 = new JLabel();
        label2.setText("Список вкладок");
        JP_RuleAssociate.add(label2, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label3 = new JLabel();
        label3.setText("Список правил");
        JP_RuleAssociate.add(label3, new GridConstraints(1, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        JP_ExistingRules = new JPanel();
        JP_ExistingRules.setLayout(new GridLayoutManager(1, 2, new Insets(0, 0, 0, 0), -1, -1));
        mainPanel.add(JP_ExistingRules, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        JC_ExistPair = new JComboBox();
        JP_ExistingRules.add(JC_ExistPair, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        BT_RemovePair = new JButton();
        BT_RemovePair.setText("Удалить связку");
        JP_ExistingRules.add(BT_RemovePair, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label4 = new JLabel();
        label4.setText("1. Выберите шаблон создаваемого правила");
        mainPanel.add(label4, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label5 = new JLabel();
        label5.setText("Список существующих связок \"Правило<->Клиент(вкладка)\"");
        mainPanel.add(label5, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label6 = new JLabel();
        label6.setText("для удаления нужно выбрать одно и то же правило в  \"Список правил\" и \"Список существующих связок \"Правило<->Клиент(вкладка)\"\"");
        mainPanel.add(label6, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return mainPanel;
    }

}
