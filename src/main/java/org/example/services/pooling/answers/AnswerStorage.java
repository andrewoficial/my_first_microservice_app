package org.example.services.pooling.answers;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentLinkedQueue;

import lombok.extern.slf4j.Slf4j;
import org.example.services.DeviceAnswer;
import org.example.services.GraphDataRepository;
import org.example.services.TabAnswerPart;
import org.example.services.utilites.MyUtilities;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AnswerStorage {
    private final ConcurrentHashMap<Integer, Integer> queueOffset = new ConcurrentHashMap<>();

    private final ThreadLocal<StringBuilder> sbAnswer = ThreadLocal.withInitial(StringBuilder::new);
    private final ConcurrentHashMap<Integer,
        ConcurrentLinkedQueue<DeviceAnswer>> answersByTab = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> deviceTabPairs = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, String> tabDevicePairs = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Integer> clientsList = new ConcurrentLinkedQueue<>();
    private final int MAX_ANSWERS_PER_TAB = 20_000;

    private final GraphDataRepository graphDataRepository;

    // Command stability tracking
    private final int STABLE_THRESHOLD = 3;
    private final ConcurrentHashMap<Integer, CommandBuffer> commandBuffers = new ConcurrentHashMap<>();

    public AnswerStorage(GraphDataRepository graphDataRepository) {
        this.graphDataRepository = graphDataRepository;
    }

    private class CommandBuffer {
        private final ConcurrentLinkedDeque<String> buffer = new ConcurrentLinkedDeque<>();
        private volatile String stableCommand = null;

        synchronized void recordCommand(String command) {
            buffer.addLast(command);
            while (buffer.size() > STABLE_THRESHOLD) {
                buffer.removeFirst();
            }
            updateStability();
        }

        private void updateStability() {
            if (buffer.isEmpty()) {
                stableCommand = null;
                return;
            }
            if (buffer.size() == 1) {
                String prev = stableCommand;
                stableCommand = buffer.peekFirst();
                if (prev == null) {
                    log.info("Command STABILIZED (first seen): '{}' for buffer: {}", stableCommand, buffer);
                }
                return;
            }
            String first = buffer.peekFirst();
            boolean allSame = true;
            for (String cmd : buffer) {
                if (!cmd.equals(first)) {
                    allSame = false;
                    break;
                }
            }
            String prev = stableCommand;
            stableCommand = allSame ? first : null;
            if (prev == null && stableCommand != null) {
                log.info("Command STABILIZED: '{}' for buffer: {}", stableCommand, buffer);
            }
            else if (prev != null && stableCommand == null) {
                log.info("Command UNSTABLE (was '{}'), buffer: {}", prev, buffer);
            }
            else if (prev != null && !prev.equals(stableCommand)) {
                log.info("Command SWITCHED: '{}' → '{}', buffer: {}", prev, stableCommand, buffer);
            }
        }

        String getStableCommand() {
            return stableCommand;
        }
    }

    public int getQueueOffset(int clientId) {
        return queueOffset.getOrDefault(clientId, 0);
    }

    /**
     * Регистрирует связку «идентификатор устройства ↔ clientId вкладки».
     *
     * <p>Поддерживает обе карты в согласованном состоянии: {@code tabDevicePairs}
     * (clientId → ident, для отображения/сохранения) и {@code deviceTabPairs}
     * (ident → clientId, для переадресации ответа в нужную вкладку). Связка
     * считается взаимно-однозначной: при переназначении устаревшая обратная
     * запись снимается.</p>
     */
    public synchronized void registerDeviceTabPair(String ident, Integer clientId) {
        if (ident == null || ident.isBlank()) {
            log.warn("Попытка зарегистрировать пустой идентификатор устройства");
            return;
        }
        if (clientId == null || clientId < 0) {
            log.warn("Попытка зарегистрировать связку с некорректным clientId: " + clientId);
            return;
        }

        // clientId уже был связан с другим идентификатором — снимаем устаревшую обратную связку.
        String previousIdent = tabDevicePairs.put(clientId, ident);
        if (previousIdent != null && !previousIdent.equals(ident)) {
            deviceTabPairs.remove(previousIdent, clientId);
        }

        // Идентификатор уже был связан с другой вкладкой — снимаем устаревшую прямую связку.
        Integer previousClientId = deviceTabPairs.put(ident, clientId);
        if (previousClientId != null && !previousClientId.equals(clientId)) {
            tabDevicePairs.remove(previousClientId, ident);
        }

        log.info("Регистрирую связку устройства с вкладкой. Device id: " + ident + " and clientId: " + clientId);
        log.info("После регистрации размер хранилища: " + tabDevicePairs.size());
    }

    public ConcurrentLinkedQueue<Integer> getClientsList() {
        return clientsList;
    }

    public void addInTabsList(Integer clientId) {
        if (clientId == null) {
            log.warn("Попытка добавить клиента с null id ");
            return;
        }
        clientsList.add(clientId);
    }

    public void removeInTabsList(Integer clientId) {
        if (clientId == null) {
            log.warn("Попытка удалить клиента с null id ");
            return;
        }
        if ( ! clientsList.contains(clientId)) {
            log.warn("Попытка удалить клиента котрого нет ");
            return;
        }
        clientsList.remove(clientId);
    }

    public boolean isInTabsList(Integer clientId) {
        if (clientId == null) {
            log.warn("Попытка удалить клиента с null id ");
            return false;
        }
        return clientsList.contains(clientId);
    }
    public int getAnswersQueueForClient(int clientId) {
        ConcurrentLinkedQueue<DeviceAnswer> queue = answersByTab.get(clientId);
        return queue != null ? queue.size() : 0;
    }

    public List<Integer> getListOfTabsInStorage() {
        return new ArrayList<>(answersByTab.keySet());
    }

    public Set<Integer> getTabsInStorage() {
        return answersByTab.keySet();
    }

    public ConcurrentHashMap<Integer, String> getDeviceTabPair() {
        return tabDevicePairs;
    }

    public Integer getTabByIdent(String ident) {
        if (ident == null) {
            return null;
        }
        return deviceTabPairs.get(ident);
    }

    public String getIdentByTab(Integer tab) {
        if (tab == null) {
            return null;
        }
        return tabDevicePairs.get(tab);
    }

    public boolean isCommandStable(Integer tabId) {
        CommandBuffer cb = commandBuffers.get(tabId);
        return cb != null && cb.getStableCommand() != null;
    }

    public String getStableCommand(Integer tabId) {
        CommandBuffer cb = commandBuffers.get(tabId);
        return cb != null ? cb.getStableCommand() : null;
    }

    public void addAnswer(DeviceAnswer answer) {
        // Блок базовых проверок
        if (answer == null) {
            log.error("Отклонено сохранение ответа [ объект ответа null ]");
            return;
        }

        Integer clientId = answer.getClientId();
        if (clientId == null) {
            log.error("Отклонено сохранение ответа [ ClientId: null ]");
            return;
        }
        if (clientId < 0) {
            log.error("Отклонено сохранение ответа [ ClientId: " + clientId + " < 0 ]");
            return;
        }

        // Проверки временных меток
        if (answer.getRequestSendTime() == null) {
            log.error("Отклонено сохранение ответа [" + clientId + "] - не указано время отправки");
            return;
        }
        if (answer.getAnswerReceivedTime() == null) {
            log.error("Отклонено сохранение ответа [" + clientId + "] - не указано время получения");
            return;
        }

        // Проверки строковых данных
        if (answer.getAnswerReceivedString() == null || answer.getAnswerReceivedString().isEmpty()) {
            log.error(String.format("Отклонено сохранение для клиента [%d] - пустая строка ответа ", clientId));
            return;
        }

        // Record command and check stability
        String command = answer.getRequestSendString();
        if (command != null) {
            command = command.trim();
        }
        if (command != null && !command.isEmpty()) {
            commandBuffers.computeIfAbsent(clientId, k -> new CommandBuffer())
                    .recordCommand(command);
        }

        // Добавление ответа
        ConcurrentLinkedQueue<DeviceAnswer> queue = answersByTab.computeIfAbsent(clientId,
            k -> new ConcurrentLinkedQueue<>());
        queue.add(answer);

        // Store in GraphDataRepository — always store, regardless of stability
        if (command != null && !command.isEmpty()) {
            graphDataRepository.addData(clientId, command, answer);
        }

        // Очистка старых записей — используем уже полученный queue вместо повторных get()
        if (queue.size() > MAX_ANSWERS_PER_TAB) {
            log.info("Для клиента" + clientId + " найдено записей больше допустимого (" + MAX_ANSWERS_PER_TAB +
                ") инициирована очистка");
            while (queue.size() > MAX_ANSWERS_PER_TAB) {
                DeviceAnswer removed = queue.poll();
                if (removed != null) {
                    // Атомарный инкремент вместо read-modify-write гонки
                    int newOffset = queueOffset.merge(clientId, 1, Integer::sum);
                    log.info("Удален устаревший ответ [" + clientId + "]: " + removed.getRequestSendTime() +
                        " сдвиг окна хранилища установлен на " + newOffset);
                }
                else {
                    log.warn("Ошибка очистки ответов [" + clientId + "]: очередь оказалась пустой");
                    break;
                }
            }
        }

    }
    public TabAnswerPart getAnswersQueForTab(Integer lastPosition, Integer clientId, boolean showCommands) {
        ConcurrentLinkedQueue<DeviceAnswer> queue = answersByTab.getOrDefault(clientId, new ConcurrentLinkedQueue<>());
        int queueOffsetInt = queueOffset.getOrDefault(clientId, 0);

        // Позиция устарела (очистка удалила элементы до нашей позиции) — сбрасываем
        int effectivePosition = Math.max(lastPosition, queueOffsetInt);
        int realPosition = effectivePosition - queueOffsetInt;

        StringBuilder sb = sbAnswer.get();
        sb.setLength(0);

        // Итерируем без копирования всей очереди в ArrayList.
        // ConcurrentLinkedQueue.iterator() — weakly consistent, не аллоцирует список.
        // При overflow cleanup между вызовами возможны дубли — это безопасно:
        // maxLength в renderData() обрежет старое, данные не теряются.
        int idx = 0;
        for (DeviceAnswer answer : queue) {
            if (idx >= realPosition) {
                appendAnswer(sb, answer, showCommands);
            }
            idx++;
        }

        // Возвращаем текущий размер очереди + offset как позицию для следующего вызова.
        // Это гарантирует: (1) данные не теряются, (2) нет бесконечных дублей,
        // (3) при overflow cleanup позиция корректируется через queueOffset.
        return new TabAnswerPart(sb.toString(), queueOffsetInt + queue.size());
    }

    public TabAnswerPart getAnswersQueForWeb(Integer lastPosition, Integer clientId, boolean showCommands) {
        ConcurrentLinkedQueue<DeviceAnswer> queue = answersByTab.getOrDefault(clientId, new ConcurrentLinkedQueue<>());

        StringBuilder sb = new StringBuilder();
        int idx = 0;
        for (DeviceAnswer answer : queue) {
            if (idx >= lastPosition) {
                appendAnswer(sb, answer, showCommands);
            }
            idx++;
        }

        return new TabAnswerPart(sb.toString(), idx);
    }

    public String getAnswersForTab(Integer tabNumber, boolean showCommands) {
        StringBuilder sb = sbAnswer.get();
        sb.setLength(0);

        ConcurrentLinkedQueue<DeviceAnswer> queue = answersByTab.getOrDefault(tabNumber, null);
        if (queue != null) {
            for (DeviceAnswer answer : queue) {
                appendAnswer(sb, answer, showCommands);
            }
        }
        return sb.toString();
    }

    private void appendAnswer(StringBuilder sb, DeviceAnswer answer, boolean showCommands) {
        if (answer == null) {
            log.warn("Передан NULL answer в склейку ответов для вывода в GUI");
            return;
        }

        if (showCommands) {
            LocalDateTime requestTime = answer.getRequestSendTime();
            String requestString = answer.getRequestSendString();
            if (requestTime == null) {
                requestTime = LocalDateTime.now();
                log.warn("В объекте answer null параметр requestSendTime, использовано текущее время");
            }
            if (requestString == null) {
                requestString = "NaN command";
                log.warn("В объекте answer null параметр requestSendString, использовано значение по умолчанию");
            }
            sb.append(MyUtilities.CUSTOM_FORMATTER.format(requestTime))
                    .append(" :\t")
                    .append(requestString)
                    .append("\n");
        }

        LocalDateTime answerTime = answer.getAnswerReceivedTime();
        String answerString = answer.getAnswerReceivedString();
        if (answerTime == null) {
            answerTime = LocalDateTime.now();
            log.warn("В объекте answer null параметр answerReceivedTime, использовано текущее время");
        }
        if (answerString == null || answerString.isEmpty()) {
            answerString = "NaN answer";
            log.warn("В объекте answer null или пустой параметр answerReceivedString, "
                    + "использовано значение по умолчанию");
        }
        sb.append(MyUtilities.CUSTOM_FORMATTER.format(answerTime))
                .append(":\t")
                .append(answerString)
                .append("\n");
    }

    public List<DeviceAnswer> getAnswersForGraph(Integer tabNumber) {
        ConcurrentLinkedQueue<DeviceAnswer> answers = answersByTab.getOrDefault(tabNumber, null);
        if (answers != null) {
            return List.copyOf(answers);
        }
        else {
            log.error("Для клиента " + tabNumber + " возвращен пустой массив ответов");
            return new ArrayList<>();
        }
    }

    public List<DeviceAnswer> getRecentAnswersForGraph(Integer tabNumber, int range) {

        List<DeviceAnswer> snapshot = List.copyOf(answersByTab.getOrDefault(tabNumber, new ConcurrentLinkedQueue<>()));

        int size = snapshot.size();
        if (range >= size) {
            return snapshot;
        }

        return snapshot.subList(size - range, size);
    }

    public DeviceAnswer getLastAnswerForTab(int tabNumber) {
        ConcurrentLinkedQueue<DeviceAnswer> queue = answersByTab.getOrDefault(tabNumber, null);
        if (queue == null || queue.isEmpty()) {
            return null;
        }
        // Iterator — weakly consistent, последний элемент точно присутствует
        DeviceAnswer last = null;
        for (DeviceAnswer answer : queue) {
            last = answer;
        }
        return last;
    }

    /**
     * Снимает связку вкладки с устройством в обе стороны. Очередь ответов не
     * трогает — удаление самой вкладки выполняет {@code TabService}.
     */
    public synchronized void removeDeviceTabPair(Integer clientId) {
        if (clientId == null) {
            return;
        }
        String ident = tabDevicePairs.remove(clientId);
        if (ident != null) {
            deviceTabPairs.remove(ident, clientId);
        }
    }

    public void removeAnswersForTab(int tabNum) {
        removeDeviceTabPair(tabNum);
    }

    public int getQueueOffsetForClient(int clientId) {
        if (queueOffset == null || queueOffset.get(clientId) == null) {
            return 0;
        }
        return queueOffset.get(clientId);
    }
}
