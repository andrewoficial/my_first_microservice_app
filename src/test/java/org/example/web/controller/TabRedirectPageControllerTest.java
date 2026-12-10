package org.example.web.controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.ExtendedModelMap;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TabRedirectPageControllerTest {

    private final TabRedirectPageController controller = new TabRedirectPageController();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("/tabRedirect отдаёт страницу 'tabRedirect/tabRedirect'")
    void returnsView() {
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("tabRedirect/tabRedirect", controller.tabRedirectPage(model));
    }

    @Test
    @DisplayName("/tabRedirect без аутентификации — только просмотр")
    void anonymousCannotEdit() {
        ExtendedModelMap model = new ExtendedModelMap();

        controller.tabRedirectPage(model);

        assertEquals(false, model.get("canEdit"));
    }

    @Test
    @DisplayName("/tabRedirect для администратора — можно редактировать")
    void adminCanEdit() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        ExtendedModelMap model = new ExtendedModelMap();

        controller.tabRedirectPage(model);

        assertEquals(true, model.get("canEdit"));
    }

    @Test
    @DisplayName("/tabRedirect для обычного пользователя — только просмотр")
    void regularUserCannotEdit() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user", null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        ExtendedModelMap model = new ExtendedModelMap();

        controller.tabRedirectPage(model);

        assertEquals(false, model.get("canEdit"));
    }
}
