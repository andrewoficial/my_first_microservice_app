package org.example.web.service.userServ;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import lombok.extern.slf4j.Slf4j;
import org.example.web.entity.MyUser;
import org.example.web.repository.UserRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Сценарий управления пользователями web-сервера.
 *
 * <p>Панель «Управление сервером» не работает с JPA-репозиторием напрямую:
 * проверка логина, хеширование пароля и защита от удаления последнего
 * администратора живут здесь. Один и тот же сценарий подходит и для H2
 * в offline-режиме, и для PostgreSQL в online-режиме.</p>
 */
@Service
@Profile({"srv-offline", "srv-online"})
@Slf4j
public class UserAccountService {

    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_USER = "ROLE_USER";

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;

    public UserAccountService(UserRepository repository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<MyUser> listUsers() {
        return repository.findAll();
    }

    @Transactional
    public MyUser createUser(String name, String rawPassword, String role) {
        String normalizedName = requireName(name);
        if (repository.findByName(normalizedName).isPresent()) {
            throw new IllegalArgumentException(
                    "Пользователь \"" + normalizedName + "\" уже существует.");
        }

        MyUser user = new MyUser();
        user.setName(normalizedName);
        user.setPassword(passwordEncoder.encode(requirePassword(rawPassword)));
        user.setRole(normalizeRole(role));
        MyUser saved = repository.save(user);
        log.info("Создан пользователь web-сервера: {}", normalizedName);
        return saved;
    }

    @Transactional
    public MyUser updateUser(Long id, String name, String rawPassword, String role) {
        MyUser user = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден."));

        String normalizedName = requireName(name);
        repository.findByName(normalizedName)
                .filter(existing -> !Objects.equals(existing.getId(), id))
                .ifPresent(existing -> {
                    throw new IllegalArgumentException(
                            "Пользователь \"" + normalizedName + "\" уже существует.");
                });

        String normalizedRole = normalizeRole(role);
        if (isAdmin(user.getRole()) && !isAdmin(normalizedRole) && countAdmins() <= 1) {
            throw new IllegalArgumentException("Нельзя лишить прав последнего администратора.");
        }

        user.setName(normalizedName);
        user.setRole(normalizedRole);
        if (rawPassword != null && !rawPassword.isBlank()) {
            user.setPassword(passwordEncoder.encode(rawPassword));
        }

        MyUser saved = repository.save(user);
        log.info("Обновлён пользователь web-сервера: {}", normalizedName);
        return saved;
    }

    @Transactional
    public void deleteUser(Long id) {
        MyUser user = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Пользователь не найден."));
        if (isAdmin(user.getRole()) && countAdmins() <= 1) {
            throw new IllegalArgumentException("Нельзя удалить последнего администратора.");
        }
        repository.delete(user);
        log.info("Удалён пользователь web-сервера: {}", user.getName());
    }

    /**
     * Создаёт стандартную учётную запись для offline-режима, если база пустая.
     * Пароль по умолчанию — {@code offlinePassword}; его можно сменить в панели.
     */
    @Transactional
    public void ensureDefaultOfflineUser() {
        if (repository.count() > 0) {
            return;
        }

        MyUser user = new MyUser();
        user.setName("offlineUser");
        user.setPassword(passwordEncoder.encode("offlinePassword"));
        user.setRole(ROLE_ADMIN);
        repository.save(user);
        log.info("Создан встроенный пользователь offlineUser (пароль по умолчанию)");
    }

    /**
     * Приводит строку ролей к формату Spring Security: {@code ROLE_ADMIN},
     * {@code ROLE_USER}. Поддерживает как старые записи {@code ADMIN/USER},
     * так и готовые {@code ROLE_*}.
     */
    public static String normalizeRole(String role) {
        String value = role == null ? "" : role.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Выберите роль пользователя.");
        }

        List<String> normalized = new ArrayList<>();
        for (String token : value.split("[,;\\s]+")) {
            if (token.isBlank()) {
                continue;
            }
            String name = token.trim().toUpperCase(Locale.ROOT);
            if (name.startsWith("ROLE_")) {
                name = name.substring("ROLE_".length());
            }
            if ("АДМИНИСТРАТОР".equals(name)) {
                name = "ADMIN";
            }
            else if ("ПОЛЬЗОВАТЕЛЬ".equals(name)) {
                name = "USER";
            }
            if (name.isBlank()) {
                continue;
            }
            String roleName = "ROLE_" + name;
            if (!normalized.contains(roleName)) {
                normalized.add(roleName);
            }
        }

        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Выберите роль пользователя.");
        }
        return String.join(", ", normalized);
    }

    public static boolean isPasswordHashed(String password) {
        return password != null && password.matches("^\\$2[aby]\\$\\d{2}\\$.*");
    }

    private static boolean isAdmin(String role) {
        if (role == null) {
            return false;
        }
        for (String token : role.split("[,;\\s]+")) {
            String name = token.trim().toUpperCase(Locale.ROOT);
            if ("ADMIN".equals(name) || "ROLE_ADMIN".equals(name)) {
                return true;
            }
        }
        return false;
    }

    private long countAdmins() {
        return repository.findAll().stream()
                .filter(user -> isAdmin(user.getRole()))
                .count();
    }

    private static String requireName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Введите логин пользователя.");
        }
        return value;
    }

    private static String requirePassword(String password) {
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Введите пароль пользователя.");
        }
        return password;
    }
}
