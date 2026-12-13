package org.example.gui.settings.updates;

import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.example.services.SettingsService;
import org.example.services.update.ProgramUpdater;
import org.example.services.update.Release;
import org.example.services.update.SourceChangelog;
import org.example.services.update.UpdateSource;

import javax.swing.*;
import java.awt.*;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;

/**
 * Вкладка «Обновление программы»: настройки источников и ручная проверка/загрузка обновлений.
 * <p>
 * Вёрстка описана в {@code UpdateSettingsPanel.form}; здесь остаётся только поведение.
 * Панель не запускает фоновые проверки сама — она вызывается из окна настроек по кнопке.
 */
@Slf4j
public class UpdateSettingsPanel {

    private static final String ALL_SOURCES = "Все источники";
    private static final int PROGRESS_TIMER_DELAY_MS = 150;

    private final ProgramUpdater programUpdater;
    private final SettingsService settingsService;

    @Getter
    private JPanel root;

    JTextField gitflicKeyVal;
    private JLabel gitflicKeyLbl;
    JTextField giteaKeyVal;
    private JLabel giteaKeyLbl;
    private JLabel repoGitflicLbl;
    JTextField repoGitflicVal;
    private JLabel repoGiteaLbl;
    JTextField repoGiteaVal;
    private JLabel githubKeyLbl;
    JTextField githubKeyVal;
    private JLabel repoGithubLbl;
    JTextField repoGithubVal;

    @Getter
    private JPanel programmUpdateCheckContainer;
    @Getter
    private JPanel updateActionContainer;

    private JLabel sourceLbl;
    private JComboBox<String> sourceCombo;
    private JButton checkButton;
    private JLabel checkResultLbl;
    private JScrollPane checkScroll;
    private JTextPane checkResult;
    private JLabel changelogLbl;
    private JScrollPane changelogScroll;
    private JTextPane changelog;
    private JButton downloadButton;
    private JProgressBar downloadProgress;
    private JTextField downloadStatus;
    private JButton saveButton;
    private JLabel saveStatusLbl;

    private String pendingDownloadUrl;
    private String pendingDownloadFileName;
    private Timer progressTimer;

    public UpdateSettingsPanel(SettingsService settingsService, ProgramUpdater programUpdater) {
        this.settingsService = settingsService;
        this.programUpdater = programUpdater;
        loadSettings();
        initUpdateSection();
    }

    private void loadSettings() {
        SettingsService.UpdateSettings settings = settingsService.loadUpdateSettings();
        gitflicKeyVal.setText(settings.gitflicToken());
        githubKeyVal.setText(settings.githubToken());
        giteaKeyVal.setText(settings.giteaToken());
        repoGitflicVal.setText(settings.gitflicRepo());
        repoGithubVal.setText(settings.githubRepo());
        repoGiteaVal.setText(settings.giteaRepo());
        saveStatusLbl.setText(" ");
    }

    private void initUpdateSection() {
        checkResult.setContentType("text/plain");
        checkResult.setEditable(false);
        changelog.setContentType("text/plain");
        changelog.setEditable(false);
        downloadProgress.setMinimum(0);
        downloadProgress.setMaximum(100);
        downloadProgress.setStringPainted(true);
        downloadProgress.setValue(0);
        downloadButton.setEnabled(false);
        downloadStatus.setEditable(false);

        refreshSources();

        checkButton.addActionListener(event -> startUpdateCheck());
        downloadButton.addActionListener(event -> startDownload());
        saveButton.addActionListener(event -> saveSettings());
    }

    private void refreshSources() {
        Object selected = sourceCombo.getSelectedItem();
        sourceCombo.removeAllItems();
        sourceCombo.addItem(ALL_SOURCES);
        for (UpdateSource source : programUpdater.getActiveSources()) {
            sourceCombo.addItem(source.name);
        }
        if (selected != null) {
            sourceCombo.setSelectedItem(selected);
        }
        if (sourceCombo.getSelectedItem() == null) {
            sourceCombo.setSelectedItem(ALL_SOURCES);
        }
    }

    private void startUpdateCheck() {
        checkButton.setEnabled(false);
        downloadButton.setEnabled(false);
        pendingDownloadUrl = null;
        pendingDownloadFileName = null;
        checkResult.setText("Приступаю к проверке источников обновлений...");
        changelog.setText("");
        downloadStatus.setText("Идёт проверка...");

        final String selectedSource = (String) sourceCombo.getSelectedItem();
        final boolean checkAll = selectedSource == null || ALL_SOURCES.equals(selectedSource);
        final String currentVersion = currentVersion();

        new SwingWorker<List<SourceChangelog>, Void>() {
            @Override
            protected List<SourceChangelog> doInBackground() {
                return programUpdater.getChangelogsSince(currentVersion);
            }

            @Override
            protected void done() {
                checkButton.setEnabled(true);
                try {
                    renderCheckResult(get(), selectedSource, checkAll, currentVersion);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    showCheckError(ex);
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    showCheckError(cause);
                }
            }
        }.execute();
    }

    private void renderCheckResult(List<SourceChangelog> changelogs, String selectedSource,
                                   boolean checkAll, String currentVersion) {
        List<SourceChangelog> safeChangelogs = changelogs != null ? changelogs : Collections.emptyList();
        StringBuilder report = new StringBuilder();
        report.append("Текущая версия: ").append(displayVersion(currentVersion)).append('\n');
        if (checkAll) {
            report.append("Проверяем все источники...\n\n");
        } else {
            report.append("Проверяем источник: ").append(selectedSource).append("\n\n");
        }

        boolean anyNewer = false;
        String bestDownloadUrl = "";
        String bestFileName = "";
        StringBuilder fullChangelog = new StringBuilder();
        int checkedSources = 0;

        for (SourceChangelog sourceChangelog : safeChangelogs) {
            if (sourceChangelog == null) {
                continue;
            }
            if (!checkAll && !sourceChangelog.sourceName.equals(selectedSource)) {
                continue;
            }
            checkedSources++;
            report.append("=== Источник: ").append(sourceChangelog.sourceName).append(" ===\n");

            if (sourceChangelog.hasError()) {
                report.append("Ошибка: ").append(sourceChangelog.error).append("\n\n");
                continue;
            }
            if (!sourceChangelog.hasNewer()) {
                report.append("Нет новых версий.\n\n");
                continue;
            }

            anyNewer = true;
            report.append("Найдено новых версий: ").append(sourceChangelog.newerReleases.size()).append('\n');

            Release newest = sourceChangelog.newerReleases.get(0);
            if (bestDownloadUrl.isEmpty() && newest.hasDownload()) {
                bestDownloadUrl = newest.downloadUrl;
                bestFileName = newest.resolveFileName();
            }

            for (Release release : sourceChangelog.newerReleases) {
                report.append("  • ").append(release.version).append(" — ")
                        .append(firstLine(release.notes)).append('\n');
            }
            report.append('\n');

            fullChangelog.append("══════════════════════════════════════\n");
            fullChangelog.append("Источник: ").append(sourceChangelog.sourceName).append('\n');
            fullChangelog.append(sourceChangelog.getCombinedNotes()).append("\n\n");
        }

        if (checkedSources == 0) {
            report.append("Нет доступных источников для выбранного варианта.\n");
        }

        checkResult.setText(report.toString());
        checkResult.setCaretPosition(0);

        pendingDownloadUrl = bestDownloadUrl;
        pendingDownloadFileName = bestFileName;
        if (anyNewer) {
            downloadButton.setEnabled(true);
            changelog.setText(fullChangelog.length() > 0
                    ? fullChangelog.toString()
                    : "Есть новые версии, но не удалось получить описания изменений.");
            downloadStatus.setText(bestDownloadUrl.isEmpty()
                    ? "Доступно обновление (ссылка уточняется при загрузке)"
                    : "Доступно обновление");
        } else {
            downloadButton.setEnabled(false);
            changelog.setText("Обновлений не найдено.");
            downloadStatus.setText("Обновлений не найдено");
        }
        changelog.setCaretPosition(0);
    }

    private void showCheckError(Throwable error) {
        log.warn("Не удалось проверить обновления: {}", error.toString());
        checkResult.setText("Не удалось проверить обновления: " + error.getMessage());
        changelog.setText("");
        downloadStatus.setText("Ошибка проверки");
    }

    private void startDownload() {
        downloadButton.setEnabled(false);
        downloadProgress.setValue(0);
        downloadStatus.setText("Загрузка обновления...");

        final String url = pendingDownloadUrl;
        final String fileName = pendingDownloadFileName;
        startProgressTimer();

        new SwingWorker<Void, Void>() {
            private Throwable error;

            @Override
            protected Void doInBackground() {
                try {
                    if (url != null && !url.isBlank()) {
                        programUpdater.downloadFromDirectUrl(url, fileName);
                    } else {
                        programUpdater.downloadUpdate();
                    }
                } catch (Exception ex) {
                    error = ex;
                }
                return null;
            }

            @Override
            protected void done() {
                stopProgressTimer();
                downloadProgress.setValue(error == null ? 100 : 0);
                if (error == null) {
                    downloadStatus.setText("Загрузка завершена");
                    saveStatusLbl.setText("Обновление скачано в папку программы");
                } else {
                    log.warn("Не удалось скачать обновление", error);
                    downloadStatus.setText("Ошибка загрузки: " + error.getMessage());
                }
                downloadButton.setEnabled(true);
            }
        }.execute();
    }

    private void startProgressTimer() {
        stopProgressTimer();
        progressTimer = new Timer(PROGRESS_TIMER_DELAY_MS, event -> {
            if (programUpdater.isBusy()) {
                downloadProgress.setValue(programUpdater.getUpdatePercents());
            }
        });
        progressTimer.start();
    }

    private void stopProgressTimer() {
        if (progressTimer != null) {
            progressTimer.stop();
            progressTimer = null;
        }
    }

    private void saveSettings() {
        settingsService.saveUpdateSettings(new SettingsService.UpdateSettings(
                textOf(gitflicKeyVal),
                textOf(githubKeyVal),
                textOf(giteaKeyVal),
                textOf(repoGitflicVal),
                textOf(repoGithubVal),
                textOf(repoGiteaVal)
        ));

        refreshSources();
        saveStatusLbl.setText("Настройки сохранены");
        log.info("Настройки источников обновлений сохранены");
    }

    private String currentVersion() {
        return settingsService.currentVersion();
    }

    private static String textOf(JTextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }

    private static String displayVersion(String version) {
        return version == null || version.isBlank() ? "не определена" : version;
    }

    private static String firstLine(String text) {
        String value = text == null ? "" : text.trim();
        int lineEnd = value.indexOf('\n');
        if (lineEnd >= 0) {
            value = value.substring(0, lineEnd).trim();
        }
        if (value.length() > 80) {
            value = value.substring(0, 77) + "...";
        }
        return value;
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
        root = new JPanel();
        root.setLayout(new GridLayoutManager(3, 1, new Insets(0, 0, 0, 0), -1, -1));
        programmUpdateCheckContainer = new JPanel();
        programmUpdateCheckContainer.setLayout(new GridLayoutManager(15, 1, new Insets(0, 0, 0, 0), -1, -1));
        root.add(programmUpdateCheckContainer, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        gitflicKeyLbl = new JLabel();
        gitflicKeyLbl.setText("Ключ для GitFlic");
        programmUpdateCheckContainer.add(gitflicKeyLbl, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer1 = new Spacer();
        programmUpdateCheckContainer.add(spacer1, new GridConstraints(14, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        gitflicKeyVal = new JTextField();
        programmUpdateCheckContainer.add(gitflicKeyVal, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        giteaKeyLbl = new JLabel();
        giteaKeyLbl.setText("Ключ для GiTea");
        programmUpdateCheckContainer.add(giteaKeyLbl, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        giteaKeyVal = new JTextField();
        programmUpdateCheckContainer.add(giteaKeyVal, new GridConstraints(6, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        repoGitflicLbl = new JLabel();
        repoGitflicLbl.setText("Ссылка на репозиторий GitFlic");
        programmUpdateCheckContainer.add(repoGitflicLbl, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        repoGitflicVal = new JTextField();
        programmUpdateCheckContainer.add(repoGitflicVal, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        repoGiteaLbl = new JLabel();
        repoGiteaLbl.setText("Ссылка на репозиторий GiTea");
        programmUpdateCheckContainer.add(repoGiteaLbl, new GridConstraints(7, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        repoGiteaVal = new JTextField();
        programmUpdateCheckContainer.add(repoGiteaVal, new GridConstraints(8, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        programmUpdateCheckContainer.add(panel1, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel2 = new JPanel();
        panel2.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        programmUpdateCheckContainer.add(panel2, new GridConstraints(9, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        githubKeyLbl = new JLabel();
        githubKeyLbl.setText("Ключ для GitHub");
        programmUpdateCheckContainer.add(githubKeyLbl, new GridConstraints(10, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        githubKeyVal = new JTextField();
        programmUpdateCheckContainer.add(githubKeyVal, new GridConstraints(11, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        repoGithubLbl = new JLabel();
        repoGithubLbl.setText("Ссылка на репозиторий GitHub");
        programmUpdateCheckContainer.add(repoGithubLbl, new GridConstraints(12, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        repoGithubVal = new JTextField();
        programmUpdateCheckContainer.add(repoGithubVal, new GridConstraints(13, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        updateActionContainer = new JPanel();
        updateActionContainer.setLayout(new GridLayoutManager(8, 1, new Insets(8, 0, 0, 0), -1, -1));
        root.add(updateActionContainer, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        final JPanel panel3 = new JPanel();
        panel3.setLayout(new GridLayoutManager(1, 3, new Insets(0, 0, 0, 8), -1, -1));
        updateActionContainer.add(panel3, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        sourceLbl = new JLabel();
        sourceLbl.setText("Источник:");
        panel3.add(sourceLbl, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        sourceCombo = new JComboBox();
        panel3.add(sourceCombo, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        checkButton = new JButton();
        checkButton.setText("Проверить обновления");
        panel3.add(checkButton, new GridConstraints(0, 2, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, new Dimension(170, 32), new Dimension(170, 32), new Dimension(220, 48), 0, false));
        checkResultLbl = new JLabel();
        checkResultLbl.setText("Результат проверки:");
        updateActionContainer.add(checkResultLbl, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        checkScroll = new JScrollPane();
        updateActionContainer.add(checkScroll, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, new Dimension(-1, 100), new Dimension(-1, 140), null, 0, false));
        checkResult = new JTextPane();
        checkResult.setEditable(false);
        checkScroll.setViewportView(checkResult);
        changelogLbl = new JLabel();
        changelogLbl.setText("Что нового:");
        updateActionContainer.add(changelogLbl, new GridConstraints(3, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        changelogScroll = new JScrollPane();
        updateActionContainer.add(changelogScroll, new GridConstraints(4, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, new Dimension(-1, 180), new Dimension(-1, 240), null, 0, false));
        changelog = new JTextPane();
        changelog.setEditable(false);
        changelogScroll.setViewportView(changelog);
        final JPanel panel4 = new JPanel();
        panel4.setLayout(new GridLayoutManager(1, 2, new Insets(4, 0, 0, 0), 6, -1));
        updateActionContainer.add(panel4, new GridConstraints(5, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        downloadButton = new JButton();
        downloadButton.setText("Скачать");
        panel4.add(downloadButton, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, new Dimension(140, 32), new Dimension(140, 32), new Dimension(160, 48), 0, false));
        downloadProgress = new JProgressBar();
        panel4.add(downloadProgress, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        downloadStatus = new JTextField();
        downloadStatus.setEditable(false);
        updateActionContainer.add(downloadStatus, new GridConstraints(6, 0, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, new Dimension(300, 30), null, null, 0, false));
        final JPanel panel5 = new JPanel();
        panel5.setLayout(new GridLayoutManager(1, 2, new Insets(8, 0, 0, 0), 6, -1));
        updateActionContainer.add(panel5, new GridConstraints(7, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        saveButton = new JButton();
        saveButton.setText("Сохранить настройки");
        panel5.add(saveButton, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, new Dimension(180, 32), new Dimension(180, 32), null, 0, false));
        saveStatusLbl = new JLabel();
        panel5.add(saveStatusLbl, new GridConstraints(0, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer2 = new Spacer();
        root.add(spacer2, new GridConstraints(2, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_VERTICAL, 1, GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return root;
    }

}
