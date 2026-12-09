package org.example.core.utilites;

/**
 * Сокращение имени прибора для ВЫВОДА во вкладки/заголовки.
 *
 * <p>Данные хранятся длинными (лимит данных — {@code Constants.Gui.Windows.DEVICE_NAME_LIMIT} = 50),
 * а при отрисовке длинное имя сворачивается в компактную форму «первые три … последние два»:
 * {@code ThermocameraTT5166} → {@code The…66}. Правило появилось вместе с фиксацией бага №1:
 * лимит 5 символов и в данных, и во вкладке терял имена целиком.</p>
 *
 * <p>Лимит вывода настраивается в v2-настройках ({@code tabNameLimit}, по умолчанию 8) —
 * читается через {@code MyProperties.getTabNameLimit()}.</p>
 */
public final class DeviceNameShortener {

    /** Лимит имени при выводе во вкладку по умолчанию. */
    public static final int DEFAULT_TAB_NAME_LIMIT = 8;

    /** Количество ведущих символов при сокращении. */
    private static final int HEAD_CHARS = 3;
    /** Количество хвостовых символов при сокращении. */
    private static final int TAIL_CHARS = 2;

    private DeviceNameShortener() {
    }

    /** Сокращает имя для вкладки с лимитом по умолчанию ({@value #DEFAULT_TAB_NAME_LIMIT}). */
    public static String shortenForTab(String name) {
        return shortenForTab(name, DEFAULT_TAB_NAME_LIMIT);
    }

    /**
     * Сокращает имя для вкладки: строки не длиннее {@code limit} возвращаются как есть,
     * более длинные сворачиваются в {@code первые три + '…' + последние два}.
     * {@code null} превращается в пустую строку; слишком маленький лимит (&lt; 6)
     * бессмыслен для формулы — имя возвращается без изменений.
     */
    public static String shortenForTab(String name, int limit) {
        if (name == null) {
            return "";
        }
        if (limit < HEAD_CHARS + 1 + TAIL_CHARS || name.length() <= limit) {
            return name;
        }
        return name.substring(0, HEAD_CHARS) + "…" + name.substring(name.length() - TAIL_CHARS);
    }
}
