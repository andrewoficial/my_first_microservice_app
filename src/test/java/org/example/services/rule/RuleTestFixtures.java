package org.example.services.rule;

import org.example.protocols.device.SomeDevice;
import org.example.services.pooling.behavior.algorythms.serial.ComRule;
import org.example.services.pooling.behavior.algorythms.serial.RuleParameter;
import org.example.services.pooling.behavior.algorythms.serial.RuleType;

/**
 * Фикстуры для characterization-тестов пакета {@code org.example.services.rule}.
 *
 * <p>Классы намеренно повторяют текущее поведение production-кода (первый
 * {@code getDeclaredConstructors()[0]}, conversion по строковому {@code type},
 * игнорирование неаннотированных параметров) — ничего не «исправляем».</p>
 */
final class RuleTestFixtures {

    private RuleTestFixtures() {
    }

    /** Базовая заглушка всех методов ComRule, чтобы фикстуры описывали только конструктор. */
    abstract static class StubRule implements ComRule  {
        @Override
        public String generateCommand() {
            return "";
        }

        @Override
        public void processResponse(byte[] response) {
        }

        @Override
        public void reset() {
        }

        @Override
        public String getRuleId() {
            return "stub-rule";
        }

        @Override
        public RuleType getRuleType() {
            return null;
        }

        @Override
        public String getDescription() {
            return "stub rule";
        }

        @Override
        public void updateState() {
        }

        @Override
        public long getNextPoolDelay() {
            return 0;
        }

        @Override
        public boolean isActiveRule() {
            return false;
        }

        @Override
        public SomeDevice getTargetDevice() {
            return null;
        }

        @Override
        public void setWaitingForAnswer(boolean state) {
        }

        @Override
        public boolean isWaitingForAnswer() {
            return false;
        }

        @Override
        public boolean isTimeForAction() {
            return false;
        }
    }

    /** FLOAT + INT + STRING: прямой путь convertValue. */
    public static class TypedParamsRule extends StubRule  {
        final float start;
        final int count;
        final String label;

        public TypedParamsRule(
                @RuleParameter(name = "start", type = "FLOAT",
                        description = "Initial value", min = 0, max = 24,
                        options = {"1", "2"}) float start,
                @RuleParameter(name = "count", type = "INT") int count,
                @RuleParameter(name = "label", type = "STRING") String label) {
            this.start = start;
            this.count = count;
            this.label = label;
        }
    }

    /** INT в аннотации, long в конструкторе — как Interval (ms) у OWON. */
    public static class LongIntervalRule extends StubRule  {
        final long delay;

        public LongIntervalRule(
                @RuleParameter(name = "Interval (ms)", type = "INT") long delay) {
            this.delay = delay;
        }
    }

    public static class BooleanParamRule extends StubRule  {
        final boolean enabled;

        public BooleanParamRule(@RuleParameter(name = "enabled", type = "BOOLEAN") boolean enabled) {
            this.enabled = enabled;
        }
    }

    /** Тип не из списка FLOAT/INT/BOOLEAN — значение остаётся строкой. */
    public static class CustomTypeRule extends StubRule  {
        final String mode;

        public CustomTypeRule(@RuleParameter(name = "mode", type = "CUSTOM") String mode) {
            this.mode = mode;
        }
    }

    public static class FailingRule extends StubRule  {
        public FailingRule(@RuleParameter(name = "value", type = "STRING") String value) {
            if ("boom".equals(value)) {
                throw new IllegalStateException("constructor failed");
            }
        }
    }

    /** Приватный конструктор: RuleFactory не может его вызвать. */
    public static class PrivateCtorRule extends StubRule  {
        private PrivateCtorRule(@RuleParameter(name = "value", type = "STRING") String value) {
        }
    }

    /** Абстрактный класс: newInstance кидает InstantiationException. */
    public abstract static class AbstractParamRule extends StubRule  {
        public AbstractParamRule(@RuleParameter(name = "value", type = "STRING") String value) {
        }
    }

    /** Два конструктора с одним параметром: фабрика берёт реально первый из getDeclaredConstructors(). */
    public static class TwoConstructorsRule extends StubRule  {
        final String source;
        final String value;

        public TwoConstructorsRule(@RuleParameter(name = "primary", type = "STRING") String value) {
            this.source = "primary";
            this.value = value;
        }

        public TwoConstructorsRule(@RuleParameter(name = "secondary", type = "STRING") Object value) {
            this.source = "secondary";
            this.value = String.valueOf(value);
        }
    }

    /** Второй параметр не аннотирован — ParamMetadata его проигнорирует. */
    public static class UnannotatedParamRule extends StubRule  {
        final String kept;
        final String ignored;

        public UnannotatedParamRule(
                @RuleParameter(name = "kept", type = "STRING") String kept,
                String ignored) {
            this.kept = kept;
            this.ignored = ignored;
        }
    }

    /** Конструктор без параметров. */
    public static class NoParamsRule extends StubRule  {
        public NoParamsRule() {
        }
    }

    /** Аннотация только с обязательным name — остальные значения по умолчанию. */
    public static class DefaultsRule extends StubRule  {
        public DefaultsRule(@RuleParameter(name = "onlyName") String value) {
        }
    }
}
