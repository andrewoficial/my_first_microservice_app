package org.example.plugins;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * Classloader на один jar плагина. Ядро и API видны через родителя, остальные
 * классы ищутся только внутри этого jar: плагин не видит соседние плагины
 * и внутренние классы хоста.
 */
final class PluginClassLoader extends URLClassLoader {

    PluginClassLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (isShared(name)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                loaded = findClass(name);
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    private static boolean isShared(String name) {
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("org.example.plugins.api.");
    }
}
