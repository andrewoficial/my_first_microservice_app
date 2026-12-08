package org.example.web.service.myUserDetailService;

import org.example.web.entity.MyUser;
import org.example.web.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Тесты offline-аутентификации: пользователи читаются из {@code tb_users},
 * а не из захардкоженной записи.
 */
public class MyUserDetailServiceOfflineTest {

    private UserRepository repository;
    private MyUserDetailServiceOffline service;

    @BeforeEach
    public void setUp() {
        repository = mock(UserRepository.class);
        service = new MyUserDetailServiceOffline(repository);
    }

    @Test
    @DisplayName("loadUserByUsername: возвращает пользователя из H2")
    public void loadsUserFromRepository() {
        MyUser user = new MyUser();
        user.setName("alice");
        user.setPassword("$2a$10$hash");
        user.setRole("ROLE_ADMIN");
        when(repository.findByName("alice")).thenReturn(Optional.of(user));

        UserDetails details = service.loadUserByUsername("alice");

        assertEquals("alice", details.getUsername());
        assertEquals("$2a$10$hash", details.getPassword());
        assertTrue(details.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority())));
    }

    @Test
    @DisplayName("loadUserByUsername: неизвестный логин даёт UsernameNotFoundException")
    public void rejectsUnknownUser() {
        when(repository.findByName("bob")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> service.loadUserByUsername("bob"));
    }
}
