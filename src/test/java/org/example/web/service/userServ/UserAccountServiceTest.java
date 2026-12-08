package org.example.web.service.userServ;

import org.example.web.entity.MyUser;
import org.example.web.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Тесты сценария управления пользователями сервера.
 */
public class UserAccountServiceTest {

    private UserRepository repository;
    private PasswordEncoder passwordEncoder;
    private UserAccountService service;

    @BeforeEach
    public void setUp() {
        repository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        service = new UserAccountService(repository, passwordEncoder);
    }

    @Test
    @DisplayName("createUser: логин обрезается, пароль хешируется, роль нормализуется")
    public void createUserEncodesPasswordAndNormalizesRole() {
        when(repository.findByName("alice")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret")).thenReturn("$2a$10$hash");
        when(repository.save(any(MyUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MyUser created = service.createUser("  alice  ", "secret", "admin");

        assertEquals("alice", created.getName());
        assertEquals("$2a$10$hash", created.getPassword());
        assertEquals(UserAccountService.ROLE_ADMIN, created.getRole());
        verify(passwordEncoder).encode("secret");
    }

    @Test
    @DisplayName("createUser: повторный логин отклоняется")
    public void createUserRejectsDuplicateName() {
        when(repository.findByName("alice")).thenReturn(Optional.of(new MyUser()));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.createUser("alice", "secret", UserAccountService.ROLE_USER));

        assertTrue(error.getMessage().contains("уже существует"));
        verify(repository, never()).save(any(MyUser.class));
    }

    @Test
    @DisplayName("updateUser: пустой пароль сохраняет старый хеш")
    public void updateUserKeepsPasswordWhenBlank() {
        MyUser user = user(1L, "alice", "$2a$10$old", UserAccountService.ROLE_USER);
        when(repository.findById(1L)).thenReturn(Optional.of(user));
        when(repository.findByName("alice")).thenReturn(Optional.of(user));
        when(repository.save(any(MyUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MyUser updated = service.updateUser(1L, "alice", "  ", "Администратор");

        assertEquals("$2a$10$old", updated.getPassword());
        assertEquals(UserAccountService.ROLE_ADMIN, updated.getRole());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    @DisplayName("updateUser: новый пароль хешируется")
    public void updateUserEncodesNewPassword() {
        MyUser user = user(1L, "alice", "$2a$10$old", UserAccountService.ROLE_USER);
        when(repository.findById(1L)).thenReturn(Optional.of(user));
        when(repository.findByName("alice")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("new-secret")).thenReturn("$2a$10$new");
        when(repository.save(any(MyUser.class))).thenAnswer(invocation -> invocation.getArgument(0));

        MyUser updated = service.updateUser(1L, "alice", "new-secret", "user");

        assertEquals("$2a$10$new", updated.getPassword());
        assertEquals(UserAccountService.ROLE_USER, updated.getRole());
    }

    @Test
    @DisplayName("updateUser: нельзя снять права с последнего администратора")
    public void updateUserProtectsLastAdmin() {
        MyUser admin = user(1L, "root", "$2a$10$hash", UserAccountService.ROLE_ADMIN);
        when(repository.findById(1L)).thenReturn(Optional.of(admin));
        when(repository.findByName("root")).thenReturn(Optional.of(admin));
        when(repository.findAll()).thenReturn(List.of(admin));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.updateUser(1L, "root", "", UserAccountService.ROLE_USER));

        assertTrue(error.getMessage().contains("последнего администратора"));
        verify(repository, never()).save(any(MyUser.class));
    }

    @Test
    @DisplayName("deleteUser: нельзя удалить последнего администратора")
    public void deleteUserProtectsLastAdmin() {
        MyUser admin = user(1L, "root", "$2a$10$hash", UserAccountService.ROLE_ADMIN);
        when(repository.findById(1L)).thenReturn(Optional.of(admin));
        when(repository.findAll()).thenReturn(List.of(admin));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> service.deleteUser(1L));

        assertTrue(error.getMessage().contains("последнего администратора"));
        verify(repository, never()).delete(any(MyUser.class));
    }

    @Test
    @DisplayName("deleteUser: обычного пользователя удаляет")
    public void deleteUserRemovesRegularUser() {
        MyUser user = user(1L, "alice", "$2a$10$hash", UserAccountService.ROLE_USER);
        when(repository.findById(1L)).thenReturn(Optional.of(user));

        service.deleteUser(1L);

        verify(repository).delete(user);
    }

    @Test
    @DisplayName("ensureDefaultOfflineUser: пустая база получает offlineUser")
    public void ensureDefaultOfflineUserCreatesAdmin() {
        when(repository.count()).thenReturn(0L);
        when(passwordEncoder.encode("offlinePassword")).thenReturn("$2a$10$offline");

        service.ensureDefaultOfflineUser();

        ArgumentCaptor<MyUser> captor = ArgumentCaptor.forClass(MyUser.class);
        verify(repository).save(captor.capture());
        assertEquals("offlineUser", captor.getValue().getName());
        assertEquals(UserAccountService.ROLE_ADMIN, captor.getValue().getRole());
    }

    @Test
    @DisplayName("ensureDefaultOfflineUser: непустую базу не трогает")
    public void ensureDefaultOfflineUserKeepsExistingUsers() {
        when(repository.count()).thenReturn(1L);

        service.ensureDefaultOfflineUser();

        verify(repository, never()).save(any(MyUser.class));
    }

    @Test
    @DisplayName("normalizeRole: старые роли получают префикс ROLE_ и разделитель")
    public void normalizeRoleAddsPrefix() {
        assertEquals("ROLE_USER, ROLE_ADMIN",
                UserAccountService.normalizeRole("USER, ADMIN"));
        assertEquals("ROLE_ADMIN",
                UserAccountService.normalizeRole("ROLE_ADMIN"));
        assertThrows(IllegalArgumentException.class,
                () -> UserAccountService.normalizeRole("  "));
    }

    @Test
    @DisplayName("isPasswordHashed: распознаёт BCrypt")
    public void isPasswordHashedDetectsBcrypt() {
        assertTrue(UserAccountService.isPasswordHashed("$2a$10$abc"));
        assertTrue(UserAccountService.isPasswordHashed("$2y$12$abc"));
        assertEquals(false, UserAccountService.isPasswordHashed("plain"));
    }

    private static MyUser user(Long id, String name, String password, String role) {
        MyUser user = new MyUser();
        user.setId(id);
        user.setName(name);
        user.setPassword(password);
        user.setRole(role);
        return user;
    }
}
