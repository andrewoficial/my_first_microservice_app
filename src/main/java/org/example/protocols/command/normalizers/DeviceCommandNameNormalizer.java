package org.example.protocols.command.normalizers;

// Интерфейс для нормализации имен команд
public interface DeviceCommandNameNormalizer {
    String normalize(String commandName);
}
