package org.example.plugins;

/**
 * Состояние плагинов, сохраняемое между запусками. Плагин, о котором нет записи,
 * считается включённым — новый jar начинает работать без ручного разрешения.
 */
public interface PluginStateStore {

    boolean isEnabled(String pluginId);

    /** Запоминает решение; файл jar при этом не трогается. */
    void setEnabled(String pluginId, boolean enabled);

    /** Режим без сохранения: все плагины включены. */
    static PluginStateStore alwaysEnabled() {
        return new PluginStateStore() {
            @Override
            public boolean isEnabled(String pluginId) {
                return true;
            }

            @Override
            public void setEnabled(String pluginId, boolean enabled) {
                // Намеренно ничего не сохраняем.
            }
        };
    }
}
