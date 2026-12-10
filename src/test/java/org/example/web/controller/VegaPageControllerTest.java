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

class VegaPageControllerTest {

    private final VegaPageController controller = new VegaPageController();

    @AfterEach
    void clearAuth() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("/vega отдаёт страницу vega/vega")
    void pageName() {
        assertEquals("vega/vega", controller.vegaPage(new ExtendedModelMap()));
    }

    @Test
    @DisplayName("/vega без аутентификации — только просмотр")
    void anonymousIsReadOnly() {
        ExtendedModelMap model = new ExtendedModelMap();
        controller.vegaPage(model);
        assertEquals(Boolean.FALSE, model.get("canControl"));
    }

    @Test
    @DisplayName("/vega для администратора — можно управлять соединением")
    void adminCanControl() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "root", "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.vegaPage(model);
        assertTrue((Boolean) model.get("canControl"));
    }

    @Test
    @DisplayName("/vega для обычного пользователя — только просмотр")
    void userIsReadOnly() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "user", "n/a", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        ExtendedModelMap model = new ExtendedModelMap();
        controller.vegaPage(model);
        assertFalse((Boolean) model.get("canControl"));
    }
}
