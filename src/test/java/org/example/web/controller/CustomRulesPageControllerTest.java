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

class CustomRulesPageControllerTest {

    private final CustomRulesPageController controller = new CustomRulesPageController();

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("/rules отдаёт страницу rules/rules")
    void pageName() {
        assertEquals("rules/rules", controller.rulesPage(new ExtendedModelMap()));
    }

    @Test
    @DisplayName("/rules без аутентификации — только просмотр")
    void anonymousIsReadOnly() {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.rulesPage(model);
        assertEquals(Boolean.FALSE, model.get("canEdit"));
    }

    @Test
    @DisplayName("/rules для администратора — можно менять правила")
    void adminCanEdit() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "root", "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.rulesPage(model);
        assertTrue((Boolean) model.get("canEdit"));
    }

    @Test
    @DisplayName("/rules для обычного пользователя — только просмотр")
    void userIsReadOnly() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.rulesPage(model);
        assertFalse((Boolean) model.get("canEdit"));
    }
}
