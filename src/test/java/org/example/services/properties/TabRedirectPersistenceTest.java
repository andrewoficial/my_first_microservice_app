package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;

import org.example.core.MainLeftPanelStateCollection;
import org.example.services.GraphDataRepository;
import org.example.services.pooling.answers.AnswerStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Сквозной round-trip «Переадресации вкладок»: пары сохраняются через
 * {@link MyProperties#setIdentAndTabBounding(ConcurrentHashMap)} и
 * восстанавливаются при следующем старте через {@code initializeProperties()}.
 *
 * <p>Используется настоящий {@link MyPropertiesFileHandler} во временной
 * директории — config/ проекта не читается и не перезаписывается.</p>
 */
class TabRedirectPersistenceTest {
    private static final int N_500001 = 500001;
    private static final int N_500002 = 500002;

    @TempDir
    Path configDir;

    private MainLeftPanelStateCollection stateCollection;
    private ch.qos.logback.classic.Level previousRootLevel;

    @BeforeEach
    void setUp() {
        ch.qos.logback.classic.Logger root =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        previousRootLevel = root.getLevel();

        stateCollection = MainLeftPanelStateCollection.getInstance();
        stateCollection.clearCollection();
    }

    @AfterEach
    void tearDown() {
        stateCollection.clearCollection();
        ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME))
                .setLevel(previousRootLevel);
    }

    private MyProperties newProperties(AnswerStorage storage) throws Exception {
        MyProperties properties = mock(MyProperties.class, Mockito.withSettings()
                .defaultAnswer(Mockito.CALLS_REAL_METHODS));
        setField(properties, "fileHandler", new MyPropertiesFileHandler(configDir));
        setField(properties, "answerStorage", storage);
        setField(properties, "leftPanelStateCollection", stateCollection);
        invokeInitialize(properties);
        return properties;
    }

    private static void setField(MyProperties target, String name, Object value) throws Exception {
        Field field = MyProperties.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void invokeInitialize(MyProperties target) throws Exception {
        Method method = MyProperties.class.getDeclaredMethod("initializeProperties");
        method.setAccessible(true);
        try {
            method.invoke(target);
        }
        catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new AssertionError(cause);
        }
    }

    private static AnswerStorage newStorage() {
        return new AnswerStorage(new GraphDataRepository());
    }

    @Test
    @DisplayName("save/reload: связки восстанавливаются в обе стороны")
    void pairsSurviveSaveAndReload() throws Exception {
        AnswerStorage first = newStorage();
        MyProperties firstProperties = newProperties(first);
        first.registerDeviceTabPair("SN-1", N_500001);
        first.registerDeviceTabPair("SN-2", N_500002);
        firstProperties.setIdentAndTabBounding(first.getDeviceTabPair());

        AnswerStorage second = newStorage();
        newProperties(second);

        assertEquals(N_500001, second.getTabByIdent("SN-1"));
        assertEquals(N_500002, second.getTabByIdent("SN-2"));
        assertEquals("SN-1", second.getIdentByTab(N_500001));
        assertEquals("SN-2", second.getIdentByTab(N_500002));
        assertNull(second.getTabByIdent("SN-3"));
    }

    @Test
    @DisplayName("save/reload: пустая карта очищает сохранённые связки")
    void emptyPairsClearStoredAssociations() throws Exception {
        AnswerStorage first = newStorage();
        MyProperties firstProperties = newProperties(first);
        first.registerDeviceTabPair("SN-1", N_500001);
        firstProperties.setIdentAndTabBounding(first.getDeviceTabPair());

        firstProperties.setIdentAndTabBounding(new ConcurrentHashMap<>());

        AnswerStorage second = newStorage();
        newProperties(second);

        assertTrue(second.getDeviceTabPair().isEmpty());
        assertNull(second.getTabByIdent("SN-1"));
    }

    @Test
    @DisplayName("save/reload: переназначение ident заменяет старую связку")
    void reassignmentSurvivesReload() throws Exception {
        AnswerStorage first = newStorage();
        MyProperties firstProperties = newProperties(first);
        first.registerDeviceTabPair("SN-1", N_500001);
        first.registerDeviceTabPair("SN-1", N_500002);
        firstProperties.setIdentAndTabBounding(first.getDeviceTabPair());

        AnswerStorage second = newStorage();
        newProperties(second);

        assertEquals(N_500002, second.getTabByIdent("SN-1"));
        assertEquals("SN-1", second.getIdentByTab(N_500002));
        assertNull(second.getIdentByTab(N_500001));
    }
}
