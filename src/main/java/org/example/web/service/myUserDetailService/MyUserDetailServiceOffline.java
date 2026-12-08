package org.example.web.service.myUserDetailService;

import org.example.web.config.myUserDetails.MyUserDetailsOffline;
import org.example.web.entity.MyUser;
import org.example.web.repository.UserRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

/**
 * Загружает пользователей offline-режима из H2-таблицы {@code tb_users}.
 * Стартовая запись {@code offlineUser} создаётся {@code OfflineUserBootstrap}
 * только при пустой базе.
 */
@Profile("srv-offline")
public class MyUserDetailServiceOffline implements UserDetailsService {

    private final UserRepository repository;

    public MyUserDetailServiceOffline(UserRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Optional<MyUser> user = repository.findByName(username);
        return user.map(MyUserDetailsOffline::new)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
    }
}
