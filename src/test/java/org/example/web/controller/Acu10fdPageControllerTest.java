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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Acu10fdPageControllerTest {

    private final Acu10fdPageController controller = new Acu10fdPageController();

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("/acu отдаёт страницу acu/acu")
    void pageName() {
        assertEquals("acu/acu", controller.acuPage(new ExtendedModelMap()));
    }

    @Test
    @DisplayName("/acu без аутентификации — только просмотр")
    void anonymousIsReadOnly() {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.acuPage(model);
        assertEquals(Boolean.FALSE, model.get("canEdit"));
    }

    @Test
    @DisplayName("/acu для администратора — можно командовать прибором")
    void adminCanEdit() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "root", "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.acuPage(model);
        assertTrue((Boolean) model.get("canEdit"));
    }

    @Test
    @DisplayName("/acu для обычного пользователя — только просмотр")
    void userIsReadOnly() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.acuPage(model);
        assertFalse((Boolean) model.get("canEdit"));
    }
}
