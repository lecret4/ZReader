package io.github.lecret4.zreader.settings.definition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import io.github.lecret4.zreader.settings.SettingManager;
import io.github.lecret4.zreader.settings.model.LevelSettings;
import io.github.lecret4.zreader.settings.model.SettingContext;
import io.github.lecret4.zreader.settings.model.SettingScope;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 强类型设置项元数据定义 (SettingDefinition)
 * <p>
 * 遵循 Schema-Driven 设计：
 * 1. key：独一无二的 SettingKey 枚举；
 * 2. viewGroup：所属逻辑分类小分组；
 * 3. viewType / viewTemplate：对应的前端展示与交互模板；
 * 4. defaultValue：默认值；
 * 5. valueType：值类型 Class；
 * 6. supportedScopes：支持的作用域范围；
 * 7. dependency：可选的前置依赖关系，指示其所依赖的目标设置项及计算其 {@link ViewStatus} 的规则。
 *
 * @param <T> 设置项值类型
 */
public class SettingDefinition<T> {

    private final SettingKey key;
    private final ViewGroup viewGroup;
    private final ViewType viewType;
    private final ViewTemplate viewTemplate;
    private final T defaultValue;
    @Nullable
    private final Supplier<T> defaultValueProvider;
    private final Set<SettingScope> supportedScopes;
    private final Class<T> valueType;
    private final SettingDependency dependency;

    /**
     * 完整构造函数
     *
     * @param key             独一无二凭据枚举
     * @param viewGroup       所属小分类 Group
     * @param viewType        前端样式模板类型
     * @param viewTemplate    前端样式模板实例
     * @param defaultValue    默认值（允许为 null）
     * @param supportedScopes 支持的作用域集合（若为 null 则默认仅支持全局）
     */
    public SettingDefinition(SettingKey key,
                             ViewGroup viewGroup,
                             ViewType viewType,
                             ViewTemplate viewTemplate,
                             T defaultValue,
                             Set<SettingScope> supportedScopes) {
        this(key, viewGroup, viewType, viewTemplate, defaultValue, supportedScopes, null, null);
    }

    public SettingDefinition(SettingKey key,
                             ViewGroup viewGroup,
                             ViewType viewType,
                             ViewTemplate viewTemplate,
                             T defaultValue,
                             Set<SettingScope> supportedScopes,
                             Class<T> valueType) {
        this(key, viewGroup, viewType, viewTemplate, defaultValue, supportedScopes, valueType, null);
    }

    @SuppressWarnings("unchecked")
    public SettingDefinition(SettingKey key,
                             ViewGroup viewGroup,
                             ViewType viewType,
                             ViewTemplate viewTemplate,
                             T defaultValue,
                             Set<SettingScope> supportedScopes,
                             Class<T> valueType,
                             SettingDependency dependency) {
        this(key, viewGroup, viewType, viewTemplate, defaultValue, null, supportedScopes, valueType, dependency);
    }

    @SuppressWarnings("unchecked")
    public SettingDefinition(SettingKey key,
                             ViewGroup viewGroup,
                             ViewType viewType,
                             ViewTemplate viewTemplate,
                             T defaultValue,
                             @Nullable Supplier<T> defaultValueProvider,
                             Set<SettingScope> supportedScopes,
                             Class<T> valueType,
                             SettingDependency dependency) {
        this.key = Objects.requireNonNull(key, "key must not be null");
        this.viewGroup = viewGroup;
        this.viewTemplate = viewTemplate;
        this.viewType = viewType != null ? viewType : (viewTemplate != null ? viewTemplate.getViewType() : null);
        this.defaultValue = defaultValue; // 允许为 null
        this.defaultValueProvider = defaultValueProvider;
        this.valueType = valueType != null ? valueType : (defaultValue != null ? (Class<T>) defaultValue.getClass() : null);

        if (supportedScopes == null || supportedScopes.isEmpty()) {
            this.supportedScopes = Collections.singleton(SettingScope.GLOBAL);
        } else {
            this.supportedScopes = Collections.unmodifiableSet(EnumSet.copyOf(supportedScopes));
        }
        this.dependency = dependency;
        if (this.viewTemplate instanceof io.github.lecret4.zreader.settings.definition.template.SliderViewTemplate) {
            ((io.github.lecret4.zreader.settings.definition.template.SliderViewTemplate) this.viewTemplate)
                    .bindSettingMetadata(this.defaultValue, this.valueType);
        }
    }

    public SettingKey getKey() {
        return key;
    }

    public ViewGroup getGroup() {
        return viewGroup;
    }

    public ViewType getViewType() {
        return viewType;
    }

    public ViewTemplate getViewTemplate() {
        return viewTemplate;
    }

    /**
     * 将 ViewTemplate 安全转换为指定的具体子类型
     *
     * @param clazz 目标 ViewTemplate 子类 Class
     * @param <V>   具体 ViewTemplate 类型
     * @return 转换后的子类实例
     */
    public <V extends ViewTemplate> V getViewTemplate(Class<V> clazz) {
        if (clazz.isInstance(viewTemplate)) {
            return clazz.cast(viewTemplate);
        }
        throw new ClassCastException("ViewTemplate is of type " + viewTemplate.getClass().getName() + ", expected " + clazz.getName());
    }

    public Class<T> getValueType() {
        return valueType;
    }

    public T getDefaultValue() {
        if (defaultValueProvider != null) {
            T provided = defaultValueProvider.get();
            if (provided != null) {
                return provided;
            }
        }
        return defaultValue;
    }

    public Set<SettingScope> getSupportedScopes() {
        return supportedScopes;
    }

    /**
     * 获取该设置项所声明的依赖规则
     */
    @Nullable
    public SettingDependency getDependency() {
        return dependency;
    }

    /**
     * 兼容别名方法，返回当前依赖（包装为单元素不可变列表或空列表）
     */
    public List<SettingDependency> getDependencies() {
        return dependency != null ? Collections.singletonList(dependency) : Collections.emptyList();
    }

    /**
     * 是否声明了依赖规则
     */
    public boolean hasDependency() {
        return dependency != null;
    }

    /**
     * 兼容别名方法，等价于 hasDependency()
     */
    public boolean hasDependencies() {
        return dependency != null;
    }

    /**
     * 根据当前生效的 LevelSettings 检查所有依赖规则并求值对应的 ViewStatus
     *
     * @param settings 当前生效的 LevelSettings
     * @return 对应的 {@link ViewStatus}，无依赖时返回 {@link ViewStatus#NORMAL}
     */
    public ViewStatus evaluateStatus(@Nullable SettingManager settings) {
        return evaluateStatus(settings, SettingContext.global());
    }

    public ViewStatus evaluateStatus(@Nullable SettingManager settings, @Nullable SettingContext context) {
        ViewStatus status = (dependency == null) ? ViewStatus.NORMAL : dependency.evaluate(settings, context);
        SettingScope scope = (context != null) ? context.getScope() : SettingScope.GLOBAL;
        return applyScopeRestriction(status, scope);
    }

    public boolean areDependenciesSatisfied(@Nullable SettingManager settings) {
        return evaluateStatus(settings) == ViewStatus.NORMAL;
    }

    public boolean areDependenciesSatisfied(@Nullable SettingManager settings, @Nullable SettingContext context) {
        return evaluateStatus(settings, context) == ViewStatus.NORMAL;
    }

    public ViewStatus evaluateStatus(@Nullable LevelSettings settings) {
        if (dependency == null) {
            return ViewStatus.NORMAL;
        }
        return dependency.evaluate(settings);
    }

    public ViewStatus evaluateStatus(@Nullable LevelSettings settings, @Nullable SettingScope scope) {
        return applyScopeRestriction(evaluateStatus(settings), scope);
    }

    private ViewStatus applyScopeRestriction(ViewStatus status, @Nullable SettingScope scope) {
        if (this.key == SettingKey.AI_CONFIG || this.key == SettingKey.TRANS_GOOGLE_MODEL_PACK) {
            if (status == ViewStatus.HIDDEN || status == ViewStatus.DISABLED) {
                return status;
            }
            return (scope == SettingScope.GLOBAL || scope == null) ? ViewStatus.NORMAL : ViewStatus.CUSTOM_1;
        }
        return status;
    }

    /**
     * 根据当前生效的 LevelSettings 检查依赖是否满足为 NORMAL 状态
     *
     * @param settings 当前生效的 LevelSettings
     * @return true 若无依赖规则或依赖状态为 NORMAL；否则返回 false
     */
    public boolean areDependenciesSatisfied(@Nullable LevelSettings settings) {
        return evaluateStatus(settings) == ViewStatus.NORMAL;
    }

    /**
     * 判断当前设置项在指定配置下是否可用（非 DISABLED 且非 HIDDEN）
     */
    public boolean isAvailable(@Nullable LevelSettings settings) {
        ViewStatus s = evaluateStatus(settings);
        return s != ViewStatus.DISABLED && s != ViewStatus.HIDDEN;
    }

    /**
     * 根据 Group 小分类获取该分类下所有声明了依赖关系的设置项元数据列表
     */
    public static List<SettingDefinition<?>> getByGroupAndHasDependencies(ViewGroup viewGroup) {
        return SettingDefinitions.getByGroupAndHasDependencies(viewGroup);
    }

    public static List<SettingDefinition<?>> getByGroupWithDependencies(ViewGroup viewGroup) {
        return SettingDefinitions.getByGroupWithDependencies(viewGroup);
    }

    /**
     * 判断当前设置项是否支持指定的生效作用域
     *
     * @param scope 作用域（全局、书架、单本）
     * @return true 若受支持
     */
    public boolean supportsScope(SettingScope scope) {
        return supportedScopes.contains(scope);
    }

    /**
     * 判断当前设置项是否仅在全局生效
     */
    public boolean isGlobalOnly() {
        return supportedScopes.size() == 1 && supportedScopes.contains(SettingScope.GLOBAL);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SettingDefinition<?> that = (SettingDefinition<?>) o;
        return Objects.equals(key, that.key);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key);
    }

    @Override
    public String toString() {
        return "SettingDefinition{" +
                "key=" + key +
                ", group=" + viewGroup +
                ", viewType=" + viewType +
                ", supportedScopes=" + supportedScopes +
                ", dependency=" + dependency +
                '}';
    }

    // ==================== Builder ====================

    public static <T> Builder<T> builder(SettingKey key) {
        return new Builder<>(key);
    }

    public static <T> Builder<T> builder(String keyStr) {
        SettingKey resolved = SettingKey.fromKey(keyStr);
        if (resolved == null) {
            throw new IllegalArgumentException("Unknown setting key: " + keyStr);
        }
        return new Builder<>(resolved);
    }

    public static class Builder<T> {
        private final SettingKey key;
        private ViewGroup viewGroup;
        private ViewType viewType;
        private ViewTemplate viewTemplate;
        private T defaultValue;
        @Nullable
        private Supplier<T> defaultValueProvider;
        private Class<T> valueType;
        private final Set<SettingScope> supportedScopes = EnumSet.noneOf(SettingScope.class);
        private SettingDependency dependency;

        public Builder(SettingKey key) {
            this.key = Objects.requireNonNull(key, "key must not be null");
        }

        public Builder<T> group(ViewGroup viewGroup) {
            this.viewGroup = viewGroup;
            return this;
        }

        public Builder<T> viewType(ViewType viewType) {
            this.viewType = viewType;
            return this;
        }

        public Builder<T> viewTemplate(ViewTemplate viewTemplate) {
            this.viewTemplate = viewTemplate;
            if (this.viewType == null && viewTemplate != null) {
                this.viewType = viewTemplate.getViewType();
            }
            return this;
        }

        public Builder<T> valueType(Class<T> valueType) {
            this.valueType = valueType;
            return this;
        }

        public Builder<T> defaultValue(T defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }

        public Builder<T> defaultValueProvider(@Nullable Supplier<T> defaultValueProvider) {
            this.defaultValueProvider = defaultValueProvider;
            return this;
        }

        public Builder<T> supportedScopes(Set<SettingScope> scopes) {
            this.supportedScopes.clear();
            if (scopes != null) {
                this.supportedScopes.addAll(scopes);
            }
            return this;
        }

        public Builder<T> addScope(SettingScope scope) {
            if (scope != null) {
                this.supportedScopes.add(scope);
            }
            return this;
        }

        public Builder<T> allScopes() {
            this.supportedScopes.clear();
            this.supportedScopes.addAll(EnumSet.allOf(SettingScope.class));
            return this;
        }

        public Builder<T> readerScopes() {
            this.supportedScopes.clear();
            this.supportedScopes.add(SettingScope.GLOBAL);
            this.supportedScopes.add(SettingScope.SHELF);
            this.supportedScopes.add(SettingScope.SINGLE_BOOK);
            return this;
        }

        public Builder<T> workInfoScopes() {
            this.supportedScopes.clear();
            this.supportedScopes.add(SettingScope.GLOBAL);
            this.supportedScopes.add(SettingScope.WORK_INFO);
            return this;
        }

        public Builder<T> globalOnly() {
            this.supportedScopes.clear();
            this.supportedScopes.add(SettingScope.GLOBAL);
            return this;
        }

        /**
         * 0 参数依赖（无目标设置项，直接根据当前环境或自定义断言返回 ViewStatus）
         */
        public Builder<T> addDependency(@NonNull SettingDependency.DependencyEvaluator0 evaluator) {
            this.dependency = SettingDependency.of(evaluator);
            return this;
        }

        /**
         * 1 参数依赖（依赖 1 个设置项并接收其当前值返回 ViewStatus）
         */
        public <D1> Builder<T> addDependency(@NonNull SettingDefinition<D1> d1,
                                             @NonNull SettingDependency.DependencyEvaluator1<D1> evaluator) {
            this.dependency = SettingDependency.of(d1, evaluator);
            return this;
        }

        /**
         * 2 参数依赖（依赖 2 个设置项并接收其当前值返回 ViewStatus）
         */
        public <D1, D2> Builder<T> addDependency(@NonNull SettingDefinition<D1> d1,
                                                 @NonNull SettingDefinition<D2> d2,
                                                 @NonNull SettingDependency.DependencyEvaluator2<D1, D2> evaluator) {
            this.dependency = SettingDependency.of(d1, d2, evaluator);
            return this;
        }

        /**
         * 3 参数依赖（依赖 3 个设置项并接收其当前值返回 ViewStatus）
         */
        public <D1, D2, D3> Builder<T> addDependency(@NonNull SettingDefinition<D1> d1,
                                                     @NonNull SettingDefinition<D2> d2,
                                                     @NonNull SettingDefinition<D3> d3,
                                                     @NonNull SettingDependency.DependencyEvaluator3<D1, D2, D3> evaluator) {
            this.dependency = SettingDependency.of(d1, d2, d3, evaluator);
            return this;
        }

        /**
         * 4 参数依赖（依赖 4 个设置项并接收其当前值返回 ViewStatus）
         */
        public <D1, D2, D3, D4> Builder<T> addDependency(@NonNull SettingDefinition<D1> d1,
                                                         @NonNull SettingDefinition<D2> d2,
                                                         @NonNull SettingDefinition<D3> d3,
                                                         @NonNull SettingDefinition<D4> d4,
                                                         @NonNull SettingDependency.DependencyEvaluator4<D1, D2, D3, D4> evaluator) {
            this.dependency = SettingDependency.of(d1, d2, d3, d4, evaluator);
            return this;
        }

        /**
         * 5 参数依赖（依赖 5 个设置项并接收其当前值返回 ViewStatus）
         */
        public <D1, D2, D3, D4, D5> Builder<T> addDependency(@NonNull SettingDefinition<D1> d1,
                                                             @NonNull SettingDefinition<D2> d2,
                                                             @NonNull SettingDefinition<D3> d3,
                                                             @NonNull SettingDefinition<D4> d4,
                                                             @NonNull SettingDefinition<D5> d5,
                                                             @NonNull SettingDependency.DependencyEvaluator5<D1, D2, D3, D4, D5> evaluator) {
            this.dependency = SettingDependency.of(d1, d2, d3, d4, d5, evaluator);
            return this;
        }

        /**
         * 6 参数依赖（依赖 6 个设置项并接收其当前值返回 ViewStatus）
         */
        public <D1, D2, D3, D4, D5, D6> Builder<T> addDependency(@NonNull SettingDefinition<D1> d1,
                                                                 @NonNull SettingDefinition<D2> d2,
                                                                 @NonNull SettingDefinition<D3> d3,
                                                                 @NonNull SettingDefinition<D4> d4,
                                                                 @NonNull SettingDefinition<D5> d5,
                                                                 @NonNull SettingDefinition<D6> d6,
                                                                 @NonNull SettingDependency.DependencyEvaluator6<D1, D2, D3, D4, D5, D6> evaluator) {
            this.dependency = SettingDependency.of(d1, d2, d3, d4, d5, d6, evaluator);
            return this;
        }

        /**
         * 传入完整 SettingDependency 对象（覆盖之前设置的依赖）
         */
        public Builder<T> addDependency(@Nullable SettingDependency dependency) {
            this.dependency = dependency;
            return this;
        }

        /**
         * 语义化设置依赖（覆盖之前设置的依赖）
         */
        public Builder<T> dependency(@Nullable SettingDependency dependency) {
            this.dependency = dependency;
            return this;
        }

        public SettingDefinition<T> build() {
            return new SettingDefinition<>(key, viewGroup, viewType, viewTemplate, defaultValue, defaultValueProvider, supportedScopes, valueType, dependency);
        }
    }
}
