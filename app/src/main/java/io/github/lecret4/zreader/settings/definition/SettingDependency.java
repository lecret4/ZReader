package io.github.lecret4.zreader.settings.definition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.SettingContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 设置项依赖关系模型
 * <p>
 * 支持 0、1、2、3、4 个目标 SettingDefinition，接收目标值并返回对应的 {@link ViewStatus}。
 */
public class SettingDependency {

    @FunctionalInterface
    public interface DependencyEvaluator0 {
        ViewStatus evaluate();
    }

    @FunctionalInterface
    public interface DependencyEvaluator1<D1> {
        ViewStatus evaluate(D1 v1);
    }

    @FunctionalInterface
    public interface DependencyEvaluator2<D1, D2> {
        ViewStatus evaluate(D1 v1, D2 v2);
    }

    @FunctionalInterface
    public interface DependencyEvaluator3<D1, D2, D3> {
        ViewStatus evaluate(D1 v1, D2 v2, D3 v3);
    }

    @FunctionalInterface
    public interface DependencyEvaluator4<D1, D2, D3, D4> {
        ViewStatus evaluate(D1 v1, D2 v2, D3 v3, D4 v4);
    }

    @FunctionalInterface
    public interface DependencyEvaluator5<D1, D2, D3, D4, D5> {
        ViewStatus evaluate(D1 v1, D2 v2, D3 v3, D4 v4, D5 v5);
    }

    @FunctionalInterface
    public interface DependencyEvaluator6<D1, D2, D3, D4, D5, D6> {
        ViewStatus evaluate(D1 v1, D2 v2, D3 v3, D4 v4, D5 v5, D6 v6);
    }

    @FunctionalInterface
    public interface StatusEvaluator {
        ViewStatus evaluate(@Nullable LevelSettings settings);
    }

    private final List<SettingDefinition<?>> targets;
    private final StatusEvaluator evaluator;

    private SettingDependency(List<SettingDefinition<?>> targets, StatusEvaluator evaluator) {
        this.targets = Collections.unmodifiableList(targets != null ? new ArrayList<>(targets) : Collections.emptyList());
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator must not be null");
    }

    public static SettingDependency of(@NonNull List<SettingDefinition<?>> targets,
                                       @NonNull StatusEvaluator evaluator) {
        Objects.requireNonNull(targets, "targets must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        return new SettingDependency(targets, settings -> {
            ViewStatus s = evaluator.evaluate(settings);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static SettingDependency of(@NonNull DependencyEvaluator0 evaluator) {
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        return new SettingDependency(Collections.emptyList(), settings -> {
            ViewStatus s = evaluator.evaluate();
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static <D1> SettingDependency of(@NonNull SettingDefinition<D1> d1,
                                            @NonNull DependencyEvaluator1<D1> evaluator) {
        Objects.requireNonNull(d1, "d1 must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        return new SettingDependency(Collections.singletonList(d1), settings -> {
            D1 v1 = getValue(settings, d1);
            ViewStatus s = evaluator.evaluate(v1);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static <D1, D2> SettingDependency of(@NonNull SettingDefinition<D1> d1,
                                                @NonNull SettingDefinition<D2> d2,
                                                @NonNull DependencyEvaluator2<D1, D2> evaluator) {
        Objects.requireNonNull(d1, "d1 must not be null");
        Objects.requireNonNull(d2, "d2 must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        List<SettingDefinition<?>> list = new ArrayList<>(2);
        list.add(d1);
        list.add(d2);
        return new SettingDependency(list, settings -> {
            D1 v1 = getValue(settings, d1);
            D2 v2 = getValue(settings, d2);
            ViewStatus s = evaluator.evaluate(v1, v2);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static <D1, D2, D3> SettingDependency of(@NonNull SettingDefinition<D1> d1,
                                                    @NonNull SettingDefinition<D2> d2,
                                                    @NonNull SettingDefinition<D3> d3,
                                                    @NonNull DependencyEvaluator3<D1, D2, D3> evaluator) {
        Objects.requireNonNull(d1, "d1 must not be null");
        Objects.requireNonNull(d2, "d2 must not be null");
        Objects.requireNonNull(d3, "d3 must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        List<SettingDefinition<?>> list = new ArrayList<>(3);
        list.add(d1);
        list.add(d2);
        list.add(d3);
        return new SettingDependency(list, settings -> {
            D1 v1 = getValue(settings, d1);
            D2 v2 = getValue(settings, d2);
            D3 v3 = getValue(settings, d3);
            ViewStatus s = evaluator.evaluate(v1, v2, v3);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static <D1, D2, D3, D4> SettingDependency of(@NonNull SettingDefinition<D1> d1,
                                                        @NonNull SettingDefinition<D2> d2,
                                                        @NonNull SettingDefinition<D3> d3,
                                                        @NonNull SettingDefinition<D4> d4,
                                                        @NonNull DependencyEvaluator4<D1, D2, D3, D4> evaluator) {
        Objects.requireNonNull(d1, "d1 must not be null");
        Objects.requireNonNull(d2, "d2 must not be null");
        Objects.requireNonNull(d3, "d3 must not be null");
        Objects.requireNonNull(d4, "d4 must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        List<SettingDefinition<?>> list = new ArrayList<>(4);
        list.add(d1);
        list.add(d2);
        list.add(d3);
        list.add(d4);
        return new SettingDependency(list, settings -> {
            D1 v1 = getValue(settings, d1);
            D2 v2 = getValue(settings, d2);
            D3 v3 = getValue(settings, d3);
            D4 v4 = getValue(settings, d4);
            ViewStatus s = evaluator.evaluate(v1, v2, v3, v4);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static <D1, D2, D3, D4, D5> SettingDependency of(@NonNull SettingDefinition<D1> d1,
                                                            @NonNull SettingDefinition<D2> d2,
                                                            @NonNull SettingDefinition<D3> d3,
                                                            @NonNull SettingDefinition<D4> d4,
                                                            @NonNull SettingDefinition<D5> d5,
                                                            @NonNull DependencyEvaluator5<D1, D2, D3, D4, D5> evaluator) {
        Objects.requireNonNull(d1, "d1 must not be null");
        Objects.requireNonNull(d2, "d2 must not be null");
        Objects.requireNonNull(d3, "d3 must not be null");
        Objects.requireNonNull(d4, "d4 must not be null");
        Objects.requireNonNull(d5, "d5 must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        List<SettingDefinition<?>> list = new ArrayList<>(5);
        list.add(d1);
        list.add(d2);
        list.add(d3);
        list.add(d4);
        list.add(d5);
        return new SettingDependency(list, settings -> {
            D1 v1 = getValue(settings, d1);
            D2 v2 = getValue(settings, d2);
            D3 v3 = getValue(settings, d3);
            D4 v4 = getValue(settings, d4);
            D5 v5 = getValue(settings, d5);
            ViewStatus s = evaluator.evaluate(v1, v2, v3, v4, v5);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public static <D1, D2, D3, D4, D5, D6> SettingDependency of(@NonNull SettingDefinition<D1> d1,
                                                                @NonNull SettingDefinition<D2> d2,
                                                                @NonNull SettingDefinition<D3> d3,
                                                                @NonNull SettingDefinition<D4> d4,
                                                                @NonNull SettingDefinition<D5> d5,
                                                                @NonNull SettingDefinition<D6> d6,
                                                                @NonNull DependencyEvaluator6<D1, D2, D3, D4, D5, D6> evaluator) {
        Objects.requireNonNull(d1, "d1 must not be null");
        Objects.requireNonNull(d2, "d2 must not be null");
        Objects.requireNonNull(d3, "d3 must not be null");
        Objects.requireNonNull(d4, "d4 must not be null");
        Objects.requireNonNull(d5, "d5 must not be null");
        Objects.requireNonNull(d6, "d6 must not be null");
        Objects.requireNonNull(evaluator, "evaluator must not be null");
        List<SettingDefinition<?>> list = new ArrayList<>(6);
        list.add(d1);
        list.add(d2);
        list.add(d3);
        list.add(d4);
        list.add(d5);
        list.add(d6);
        return new SettingDependency(list, settings -> {
            D1 v1 = getValue(settings, d1);
            D2 v2 = getValue(settings, d2);
            D3 v3 = getValue(settings, d3);
            D4 v4 = getValue(settings, d4);
            D5 v5 = getValue(settings, d5);
            D6 v6 = getValue(settings, d6);
            ViewStatus s = evaluator.evaluate(v1, v2, v3, v4, v5, v6);
            return s != null ? s : ViewStatus.NORMAL;
        });
    }

    public List<SettingDefinition<?>> getTargets() {
        return targets;
    }

    public ViewStatus evaluate(@Nullable LevelSettings settings) {
        return evaluator.evaluate(settings);
    }

    public ViewStatus evaluate(@Nullable SettingManager settings, @Nullable SettingContext context) {
        if (settings == null) return evaluator.evaluate(null);
        LevelSettings bag = new LevelSettings();
        for (SettingDefinition<?> t : targets) {
            Object v = settings.get(t.getKey(), context);
            if (v != null) bag.set(t.getKey(), v);
        }
        return evaluator.evaluate(bag);
    }

    public boolean isSatisfied(@Nullable SettingManager settings, @Nullable SettingContext context) {
        return evaluate(settings, context) == ViewStatus.NORMAL;
    }

    public boolean isSatisfied(@Nullable LevelSettings settings) {
        return evaluate(settings) == ViewStatus.NORMAL;
    }

    @SuppressWarnings("unchecked")
    public static <V> V getValue(@Nullable LevelSettings settings, @NonNull SettingDefinition<V> def) {
        if (settings != null) {
            Object val = settings.getSettingValue(def.getKey());
            if (val != null) {
                if (def.getValueType() != null && def.getValueType().isInstance(val)) {
                    return (V) val;
                }
                return (V) val;
            }
        }
        return def.getDefaultValue();
    }
}
