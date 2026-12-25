package org.example.core.utilites;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SendHistoryTest {

    @Test
    @DisplayName("push/navigate: вверх по истории и обратно к черновику")
    void pushAndNavigate() {
        SendHistory history = new SendHistory(50);
        history.push("@RDUH");
        history.push("@RDUL");
        history.push("@RDTH");

        // вверх: последняя → предыдущая → самая старая
        assertEquals("@RDTH", history.navigate(-1, ""));
        assertEquals("@RDUL", history.navigate(-1, "@RDTH"));
        assertEquals("@RDUH", history.navigate(-1, "@RDUL"));

        // стоп на самой старой
        assertEquals("@RDUH", history.navigate(-1, "@RDUH"));

        // вниз обратно
        assertEquals("@RDUL", history.navigate(1, "@RDUH"));
        assertEquals("@RDTH", history.navigate(1, "@RDUL"));

        // за последней — черновик
        assertEquals("", history.navigate(1, "@RDTH"));
    }

    @Test
    @DisplayName("черновик сохраняется при уходе в историю и восстанавливается")
    void draftPreserved() {
        SendHistory history = new SendHistory(50);
        history.push("@RDMD");
        history.push("@RDUH");

        assertEquals("@RDUH", history.navigate(-1, "@WRV 42")); // черновик "@WRV 42"
        assertEquals("@RDMD", history.navigate(-1, "@RDUH"));
        assertEquals("@RDUH", history.navigate(1, "@RDMD"));
        assertEquals("@WRV 42", history.navigate(1, "@RDUH")); // черновик вернулся
    }

    @Test
    @DisplayName("пустые и повторы подряд не пишутся")
    void noDuplicatesOrBlanks() {
        SendHistory history = new SendHistory(50);
        history.push("");
        history.push("   ");
        history.push("@RDMD");
        history.push("@RDMD");
        history.push(null);
        assertEquals(1, history.size());
        assertEquals("@RDMD", history.navigate(-1, ""));
    }

    @Test
    @DisplayName("новая отправка сбрасывает позицию навигации")
    void pushResetsPosition() {
        SendHistory history = new SendHistory(50);
        history.push("@RDMD");
        history.push("@RDUH");
        assertEquals("@RDUH", history.navigate(-1, "@RDUH")); // UP — последняя отправленная
        assertEquals("@RDMD", history.navigate(-1, "@RDUH"));

        history.push("@RDTH"); // после push → на «новой строке»
        assertEquals("@RDTH", history.navigate(-1, ""));
    }

    @Test
    @DisplayName("ограничение размера: старые команды вытесняются")
    void limitEviction() {
        SendHistory history = new SendHistory(2);
        history.push("@A");
        history.push("@B");
        history.push("@C");
        assertEquals(2, history.size());
        assertEquals("@C", history.navigate(-1, ""));
        assertEquals("@B", history.navigate(-1, "@C"));
    }

    @Test
    @DisplayName("пустая история: навигация возвращает текущий текст")
    void emptyHistory() {
        SendHistory history = new SendHistory(10);
        assertEquals("текущий", history.navigate(-1, "текущий"));
        assertEquals("текущий", history.navigate(1, "текущий"));
    }
}
