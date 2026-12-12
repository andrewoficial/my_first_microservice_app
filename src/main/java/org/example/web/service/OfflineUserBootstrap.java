package org.example.web.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.web.service.userServ.UserAccountService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Создаёт стартовую учётную запись для offline-режима.
 *
 * <p>Раньше вход в {@code srv-offline} был жёстко привязан к пользователю
 * {@code offlineUser} в коде. Теперь пользователи хранятся в H2-таблице
 * {@code tb_users}, а эта запись нужна только для первого запуска пустой базы.</p>
 */
@Component
@Profile("srv-offline")
@RequiredArgsConstructor
@Slf4j
public class OfflineUserBootstrap implements ApplicationRunner {

    private final UserAccountService userAccountService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            userAccountService.ensureDefaultOfflineUser();
        }
        catch (RuntimeException e) {
            log.warn("Не удалось создать пользователя offlineUser: {}", e.getMessage());
        }
    }
}
