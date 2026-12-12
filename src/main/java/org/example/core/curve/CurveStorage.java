package org.example.core.curve;

import java.util.HashMap;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class CurveStorage {
    private final HashMap<String, CurveData> curves = new HashMap<>();

    public boolean isEmpty() {
        return curves.isEmpty();
    }

    public void addOrUpdateCurve(String name, CurveData curve) {
        if (name == null || name.isEmpty()) {
            log.warn("Пустое имя кривой");
            return;
        }
        if (curve == null || (! curve.isConsistent())) {
            log.warn("Попытка добавить некорректную кривую");
            return;
        }
        if (curves.containsKey(name)) {
            log.warn("При выполнении addOrUpdateCurve с таким именем уже есть кривая [" + name + "]");
            curves.remove(name);
        }
        curves.put(name, curve);
    }

    public CurveData getCurve(String name) {
        if (name == null || name.isEmpty()) {
            log.warn("Попытка получить кривую с пустым именем");
            return null;
        }
        if (! curves.containsKey(name)) {
            log.warn("При getCurve с таким именем не найдена [" + name + "]");
            return null;
        }
        return curves.get(name);
    }

    public void removeCurve(String name) {
        if (name == null || name.isEmpty()) {
            log.warn("Попытка удалить кривую с пустым именем");
            return;
        }
        if (! curves.containsKey(name)) {
            log.warn("При removeCurve с таким именем не найдена [" + name + "]");
            return;
        }
        curves.remove(name);
    }

    public boolean isContains(String name) {
        if (name == null || name.isEmpty()) {
            log.warn("Попытка получить кривую с пустым именем");
            return false;
        }
        return curves.containsKey(name);
    }


}
