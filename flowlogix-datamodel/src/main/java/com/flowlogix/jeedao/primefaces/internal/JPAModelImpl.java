/*
 * Copyright (C) 2011-2026 Flow Logix, Inc. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.flowlogix.jeedao.primefaces.internal;

import com.flowlogix.api.dao.JPAFinder.QueryCriteria;
import com.flowlogix.api.dao.JPAFinder.QueryEnhancement;
import com.flowlogix.api.dao.JPAFinderHelper;
import com.flowlogix.jeedao.DaoHelper;
import com.flowlogix.jeedao.primefaces.CursorPagination;
import com.flowlogix.jeedao.primefaces.Filter;
import com.flowlogix.jeedao.primefaces.Filter.FilterData;
import com.flowlogix.jeedao.primefaces.Filter.FilterColumnData;
import com.flowlogix.jeedao.primefaces.JPALazyDataModel;
import com.flowlogix.jeedao.primefaces.JPALazyDataModel.BuilderFunction;
import com.flowlogix.jeedao.primefaces.JPALazyDataModel.FilterCaseConversion;
import com.flowlogix.jeedao.primefaces.Sorter;
import com.flowlogix.jeedao.primefaces.Sorter.MergedSortOrder;
import com.flowlogix.jeedao.primefaces.Sorter.SortData;
import com.flowlogix.jeedao.primefaces.internal.JoinResolver.ResolverException;
import com.flowlogix.util.TypeConverter;
import jakarta.persistence.criteria.JoinType;
import java.io.ObjectStreamException;
import java.io.Serial;
import java.io.Serializable;
import java.lang.annotation.Annotation;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import jakarta.faces.component.UIComponent;
import jakarta.faces.convert.Converter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.Generated;
import lombok.Getter;
import lombok.NonNull;
import lombok.Builder;
import static com.flowlogix.jeedao.DaoHelper.findEntityManager;
import static com.flowlogix.jeedao.primefaces.JPALazyDataModel.PartialBuilderConsumer;
import static java.lang.Math.toIntExact;
import static java.util.function.UnaryOperator.identity;
import static lombok.Builder.Default;
import lombok.Setter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.reflect.ConstructorUtils;
import org.omnifaces.util.Faces;
import org.omnifaces.util.Lazy;
import org.omnifaces.util.Lazy.SerializableSupplier;
import org.primefaces.model.FilterMeta;
import org.primefaces.model.SortMeta;
import org.primefaces.model.SortOrder;
import org.primefaces.util.Constants;

/**
 * JPA DAO facade implementation for the PrimeFaces lazy table model.
 * @author lprimak
 * @hidden
 * @param <TT>
 */
@Slf4j
@Builder
@SuppressWarnings({"checkstyle:ClassFanOutComplexity", "checkstyle:MethodCount"})
public class JPAModelImpl<TT> implements Serializable {
    @Serial
    private static final long serialVersionUID = 7L;

    private CachedQuery cachedQuery;
    private transient boolean deserializedButNotInitialized;

    private record CachedQuery(int first, Map<String, SortMeta> sortBy, Map<String, FilterMeta> filterBy)
            implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
    }

    /**
     * Return entity manager to operate on.
     */
    private final transient SerializableSupplier<EntityManager> entityManager;
    /**
     * List of qualifiers to use when finding {@link EntityManager via CDI} (optional).
     */
    @Default
    @Getter
    private final List<Class<? extends Annotation>> entityManagerQualifiers = List.of();
    /**
     * entity class.
     */
    private final @NonNull @Getter Class<TT> entityClass;
    private final Lazy<JPAFinderHelper<TT>> jpaFinder = new Lazy<>(this::createJPAFinder);
    /**
     * convert String key into key object.
     */
    private final transient Function<String, ?> converter;
    /**
     * convert typed key to String.
     */
    private final transient Function<TT, String> keyConverter;
    /**
     * adds {@link Filter} object.
     */
    @Default
    private final transient @Getter @NonNull Filter<TT> filter = (a, b, c) -> { };
    /**
     * adds {@link Sorter} object.
     */
    @Default
    private final transient @Getter @NonNull Sorter<TT> sorter = (a, b, c) -> { };
    /**
     * add optimizer hints here.
     * <p>
     * <em>Example:</em>
     * {@snippet class = "com.flowlogix.demo.jeedao.primefaces.OptimizingDataModel" region = "optimizing"}
     */
    @Default
    private final transient @Getter @NonNull UnaryOperator<TypedQuery<TT>> optimizer = identity();

    /**
     * enriches the resulting model, by adding rows or post-processing columns.
     */
    @Default
    private final transient @Getter @NonNull UnaryOperator<List<TT>> resultEnricher = identity();

    /// Adds cursor pagination support.
    @Default
    private final @Getter @NonNull Lazy<CursorPagination<TT>> cursor = CursorPagination.noop();

    /**
     * Specifies whether String filters are case-sensitive.
     */
    @Default
    private final @Getter boolean caseSensitiveFilter = true;

    /**
     * to which case (upper / lower) to convert during case-insensitive query.
     */
    @Default
    private final @Getter FilterCaseConversion filterCaseConversion = FilterCaseConversion.UPPER;

    /**
     * Specifies whether wild cards are supported in string filters.
     */
    @Default
    private final @Getter boolean wildcardSupport = false;

    /**
     * Join type used when resolving dotted (nested) field references for
     * filters, sort criteria and cursor predicates. Defaults to {@link JoinType#LEFT}
     * so that entities with null to-one associations are not silently dropped
     * when filtering or sorting on columns of those associations.
     * Set to {@link JoinType#INNER} to restore the legacy behavior.
     */
    @Default
    private final @Getter @NonNull JoinType joinType = JoinType.LEFT;

    private final Lazy<Function<String, ?>> defaultConverter = new Lazy<>(this::createConverter);
    private final Lazy<Function<TT, String>> defaultKeyConverter = new Lazy<>(this::createKeyConverter);

    /**
     * Internal record, do not use.
     * @hidden
     * @param builder
     * @param partialBuilder
     * @param <TT>
     */
    public record BuilderInitializer<TT>(@NonNull BuilderFunction<TT> builder,
                                         PartialBuilderConsumer<TT> partialBuilder) implements Serializable { }

    /**
     * Internal variable, do not use in builder.
     * @hidden
     */
    @SuppressWarnings({"DeclarationOrder", "MemberName"})
    @Setter
    private BuilderInitializer<TT> x_do_not_use_in_builder;

    private static final class FilterDataMap extends HashMap<String, FilterColumnData> implements FilterData { }

    /**
     * Private - do not use.
     *
     * @hidden
     * @param initializer
     * @return
     * @param <TT>
     */
    public static <TT> JPAModelImpl<TT> create(@NonNull BuilderInitializer<TT> initializer) {
        var builderInstance = JPAModelImpl.<TT>builder();
        if (initializer.partialBuilder != null) {
            initializer.partialBuilder.accept(builderInstance);
        }
        return initializer.builder.apply(builderInstance);
    }

    /**
     * partial builder, just for Javadoc.
     * @hidden
     * @param <TT>
     */
    public static class JPAModelImplBuilder<TT> { }

    public int count(Map<String, FilterMeta> filters) {
        return toIntExact(jpaFinder.get().count(cqc -> {
            var resolver = JoinResolver.of(cqc.root(), joinType);
            filterEnhancement(filters, resolver, false, 0, null).accept(cqc);
            if (resolver.isPluralJoin()) {
                cqc.query().select(cqc.builder().countDistinct(cqc.root()));
            }
        }));
    }

    public List<TT> findRows(int first, int pageSize, Map<String, FilterMeta> filters, Map<String, SortMeta> sortMeta) {
        int sanitizedFirst = Integer.max(first, 0);
        boolean cursorSupported = cursor.get().isSupported(filters, sortMeta);
        int cursorFirst = cursorSupported ? cursor.get().cursorOffset(sanitizedFirst) : sanitizedFirst;
        List<TT> result = resultEnricher.apply(optimizer.apply(
                jpaFinder.get().findRange(cursorFirst, Integer.max(cursorFirst + pageSize, 1),
                        qc -> addToCriteria(qc, filters, sortMeta,
                                cursorSupported, sanitizedFirst))).getResultList());
        if (cursorSupported && !result.isEmpty()) {
            cursor.get().save(sanitizedFirst + result.size(), result.get(result.size() - 1), sortMeta);
        }
        cachedQuery = new CachedQuery(first, sortMeta, filters);
        return result;
    }

    public Supplier<EntityManager> getEntityManager() {
        return jpaFinder.get().getEntityManager();
    }

    @SuppressWarnings("unchecked")
    public <KK> Function<String, KK> getStringToKeyConverter() {
        return (Function<String, KK>) (converter != null ? converter : defaultConverter.get());
    }

    public Function<TT, String> getKeyConverter() {
        return keyConverter != null ? keyConverter : defaultKeyConverter.get();
    }

    private JPAFinderHelper<TT> createJPAFinder() {
        return new DaoHelper<>(Objects.requireNonNullElseGet(entityManager,
                () -> findEntityManager(entityManagerQualifiers)), entityClass);
    }

    private Function<String, ?> createConverter() {
        return keyValue -> TypeConverter.valueOf(keyValue, getPrimaryKeyClass());
    }

    private Function<TT, String> createKeyConverter() {
        return entry -> getPrimaryKey(Optional.of(entry)).toString();
    }

    private void addToCriteria(QueryCriteria<TT> qc, Map<String, FilterMeta> filters, Map<String, SortMeta> sortMeta,
                               boolean cursorSupported, int offset) {
        var resolver = JoinResolver.of(qc.root(), joinType);
        filterEnhancement(filters, resolver, cursorSupported, offset, sortMeta).accept(qc);
        qc.query().orderBy(getSort(sortMeta, qc.builder(), qc.root(), resolver, cursorSupported));
        if (resolver.isPluralJoin()) {
            qc.query().distinct(true);
        }
        qc.root().alias(JPALazyDataModel.RESULT);
    }

    /**
     * Filters are added to, and not replace, any restrictions already present in the query.
     */
    private QueryEnhancement<TT> filterEnhancement(Map<String, FilterMeta> filters, JoinResolver<TT> resolver,
                                                   boolean cursorSupported, int offset,
                                                   Map<String, SortMeta> sortMeta) {
        return QueryEnhancement.filter((cb, root) ->
                getFilters(filters, cb, root, resolver, cursorSupported, offset, sortMeta));
    }

    public Predicate getFilters(Map<String, FilterMeta> filters, CriteriaBuilder cb, Root<TT> root,
                                boolean cursorSupported, int offset, Map<String, SortMeta> sortMeta) {
        return getFilters(filters, cb, root, JoinResolver.of(root, joinType), cursorSupported, offset, sortMeta);
    }

    Predicate getFilters(Map<String, FilterMeta> filters, CriteriaBuilder cb, Root<TT> root,
                         JoinResolver<TT> resolver, boolean cursorSupported, int offset,
                         Map<String, SortMeta> sortMeta) {
        FilterData predicates = new FilterDataMap();
        filters.values().forEach(filterMeta -> {
            if (filterMeta.isGlobalFilter()) {
                predicates.put(filterMeta.getField(), new FilterColumnData(filterMeta.getFilterValue(), null));
            } else {
                if (filterMeta.getFilterValue() != null) {
                    var filterMetas = processFilterMeta(cb, resolver, filterMeta.getField(), filterMeta);
                    predicates.put(filterMeta.getField(), new FilterColumnData(filterMetas.value(), filterMetas.cond()));
                }
            }
        });
        filter.filter(predicates, cb, root);
        Stream<Predicate> filterPredicates = predicates.values().stream()
                .map(FilterColumnData::getPredicate);
        return cb.and(Stream.concat(filterPredicates, offset != 0 && cursorSupported
                        ? Stream.of(cursor.get().cursorPredicate(offset, cb, root, sortMeta))
                        : Stream.empty())
                .filter(Objects::nonNull).toArray(Predicate[]::new));
    }

    /// @deprecated
    /// Use {@link #getFilters(Map, CriteriaBuilder, Root, boolean, int, Map)} instead, which supports cursor pagination.
    @Generated
    @Deprecated(since = "11.2")
    public Predicate getFilters(Map<String, FilterMeta> filters, CriteriaBuilder cb, Root<TT> root) {
        return getFilters(filters, cb, root, false, 0, null);
    }

    public List<Order> getSort(Map<String, SortMeta> sortCriteria, CriteriaBuilder cb, Root<TT> root,
                               boolean cursorSupported) {
        return getSort(sortCriteria, cb, root, JoinResolver.of(root, joinType), cursorSupported);
    }

    List<Order> getSort(Map<String, SortMeta> sortCriteria, CriteriaBuilder cb, Root<TT> root,
                        JoinResolver<TT> resolver, boolean cursorSupported) {
        var sortData = new SortData(sortCriteria);
        sorter.sort(sortData, cb, root);
        return processSortOrder(sortData.getSortOrder(), cb, root, resolver, cursorSupported);
    }

    /// @deprecated
    /// Use {@link #getSort(Map, CriteriaBuilder, Root, boolean)} instead, which supports cursor pagination.
    @Generated
    @Deprecated(since = "11.2")
    public List<Order> getSort(Map<String, SortMeta> sortCriteria, CriteriaBuilder cb, Root<TT> root) {
        return getSort(sortCriteria, cb, root, false);
    }

    /**
     * Recursively resolve field name, possibly by joining other tables,
     * based on a dotted notation of the field.
     * Uses the {@link #getJoinType() configured join type} for created joins.
     *
     * @param root Criteria root
     * @param fieldName field name
     * @return expression
     * @param <YY> expression type
     */
    public <YY> Expression<YY> resolveField(Root<TT> root, String fieldName) {
        return resolveField0(root, fieldName, joinType);
    }

    /**
     * static version of {@link #resolveField}, using inner joins for backwards compatibility.
     *
     * @param root Criteria root
     * @param fieldName field name
     * @return expression
     * @param <YY> expression type
     * @param <TT> entity type
     */
    public static <YY, TT> Expression<YY> resolveField0(Root<TT> root, String fieldName) {
        return resolveField0(root, fieldName, JoinType.INNER);
    }

    /**
     * static version of {@link #resolveField}, using the given join type.
     *
     * @param root Criteria root
     * @param fieldName field name
     * @param joinType join type to use for created joins
     * @return expression
     * @param <YY> expression type
     * @param <TT> entity type
     */
    public static <YY, TT> Expression<YY> resolveField0(Root<TT> root, String fieldName, JoinType joinType) {
        return resolveField0(JoinResolver.of(root, joinType), fieldName);
    }

    /**
     * static version of {@link #resolveField}, using the given per-query join resolver,
     * so that joins are shared between all dotted field references of the same query.
     *
     * @param resolver per-query join resolver
     * @param fieldName field name
     * @return expression
     * @param <YY> expression type
     * @param <TT> entity type
     */
    @SneakyThrows(ResolverException.class)
    public static <YY, TT> Expression<YY> resolveField0(JoinResolver<TT> resolver, String fieldName) {
        return resolver.resolve(fieldName);
    }

    /**
     * Resolves field name using the given per-query join resolver, so that joins
     * are shared between filters, sort criteria and cursor predicates of the same query.
     *
     * @param resolver per-query join resolver
     * @param fieldName field name
     * @return expression
     * @param <YY> expression type
     */
    @SneakyThrows(ResolverException.class)
    public <YY> Expression<YY> resolveField(JoinResolver<TT> resolver, String fieldName) {
        return resolver.resolve(fieldName);
    }

    /// internal method for initializing data after deserialization.
    public void initializeData(int pageSize, JPALazyDataModel<TT> model, List<TT> data) {
        if (deserializedButNotInitialized) {
            if (cachedQuery != null && data == null) {
                model.setWrappedData(findRows(cachedQuery.first, pageSize, cachedQuery.filterBy, cachedQuery.sortBy));
            }
            deserializedButNotInitialized = false;
        }
    }

    private FilterMetaResult processFilterMeta(CriteriaBuilder cb, JoinResolver<TT> resolver,
                                               String key, FilterMeta filterMeta) {
        Predicate cond = null;
        Object value = Objects.requireNonNullElse(filterMeta.getFilterValue(), Constants.EMPTY_STRING);
        try {
            var field = resolver.resolve(key);
            Class<?> fieldType = field.getJavaType();
            Class<?> filterType = value.getClass();
            boolean compositeFilterType = filterType.isArray() || Collection.class.isAssignableFrom(filterType);
            if (fieldType == String.class) {
                value = value.toString();
                cond = predicateFromFilter(cb, field, filterMeta, value);
            } else if (fieldType.equals(filterType) || compositeFilterType) {
                cond = predicateFromFilterOrComparable(cb, field, filterMeta, value, fieldType, compositeFilterType);
            } else {
                value = convert(value, fieldType);
                if (value != null) {
                    cond = predicateFromFilterOrComparable(cb, field, filterMeta, value, fieldType, false);
                }
            }
        } catch (IllegalArgumentException e) {
            // unconvertible filter value: match nothing instead of silently dropping the restriction
            log.debug("unable to convert filter value {} for field {}", value, key, e);
            cond = cb.disjunction();
        } catch (ResolverException e) {
            // ignore possibly extra filter columns, cond = null already (we want this)
            log.debug("unable to resolve field {} for filter", key, e);
        }
        return new FilterMetaResult(cond, value);
    }

    private Object convert(Object value, Class<?> fieldType) {
        Object convertedValue = null;
        var checkedConvertedValue = TypeConverter.checkAndConvert(value.toString(), fieldType);
        if (checkedConvertedValue.isValid()) {
            convertedValue = checkedConvertedValue.getValue();
        } else {
            try {
                Converter<?> valueConverter = Faces.getApplication().createConverter(fieldType);
                if (valueConverter != null) {
                    convertedValue = valueConverter.getAsObject(Faces.getContext(),
                            UIComponent.getCurrentComponent(Faces.getContext()), value.toString());
                }
            } catch (Exception e) {
                log.debug("unable to convert via Faces", e);
            }
        }
        return convertedValue;
    }

    private record FilterMetaResult(Predicate cond, Object value) { }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Predicate predicateFromFilterOrComparable(CriteriaBuilder cb, Expression<?> field,
                                                      FilterMeta filterMeta, Object value, Class<?> fieldType,
                                                      boolean compositeFilterType) {
        Predicate cond;
        if (compositeFilterType) {
            if (value.getClass().isArray()) {
                value = Arrays.asList((Object[]) value);
            }
            List<?> listValue = (List<?>) value;
            value = listValue.stream().map(raw -> raw == null || fieldType.isAssignableFrom(raw.getClass())
                    ? raw : Optional.ofNullable(convert(raw, fieldType)).orElseThrow(() ->
                    new IllegalArgumentException(String.format("Can't convert filter: %s to %s",
                            raw, fieldType)))).toList();
        }
        cond = predicateFromFilter(cb, field, filterMeta, value);
        if (cond == null && Comparable.class.isAssignableFrom(fieldType)) {
            Comparable<? super Comparable> cv = null;
            if (value instanceof Comparable<?>) {
                cv = (Comparable) value;
            }
            Expression<Comparable<? super Comparable>> comparableField = (Expression<Comparable<? super Comparable>>) field;
            cond = predicateFromFilterComparable(cb, comparableField, filterMeta, cv, value);
        }
        return cond;
    }

    private class ExpressionEvaluator {
        private final Expression<String> expression;
        private final String value;
        private final boolean hasWildcards;

        private record WildcardValue(boolean hasWildcards, String value) { }

        ExpressionEvaluator(CriteriaBuilder cb, Expression<?> expression, Object value) {
            WildcardValue wildcardValue = replaceWildcards(wildcardSupport, value.toString());
            hasWildcards = wildcardValue.hasWildcards;
            Expression<String> stringExpression = expression.as(String.class);
            if (caseSensitiveFilter) {
                this.expression = stringExpression;
                this.value = wildcardValue.value;
            } else {
                this.expression = switch (filterCaseConversion) {
                    case LOWER -> cb.lower(stringExpression);
                    case UPPER -> cb.upper(stringExpression);
                };
                var locale = Faces.getLocale();
                this.value = switch (filterCaseConversion) {
                    case LOWER -> wildcardValue.value.toLowerCase(locale);
                    case UPPER -> wildcardValue.value.toUpperCase(locale);
                };
            }
        }

        private static WildcardValue replaceWildcards(boolean wildcardSupport, String value) {
            return wildcardSupport ? new WildcardValue(value.contains("*") || value.contains("?"),
                    value.replace("*", "%").replace("?", "_"))
                    : new WildcardValue(false, value);
        }
    }

    @SuppressWarnings({"CyclomaticComplexity", "ReturnCount", "MissingSwitchDefault"})
    Predicate predicateFromFilter(CriteriaBuilder cb, Expression<?> expression,
            FilterMeta filter, Object filterValue) {
        var stringExpression = new Lazy<>(() -> new ExpressionEvaluator(cb, expression, filterValue));
        Lazy<Collection<?>> filterValueAsCollection = new Lazy<>(() -> (Collection<?>) filterValue);
        switch (filter.getMatchMode()) {
            case STARTS_WITH:
                return cb.like(stringExpression.get().expression, stringExpression.get().value + "%");
            case NOT_STARTS_WITH:
                return cb.notLike(stringExpression.get().expression, stringExpression.get().value + "%");
            case ENDS_WITH:
                return cb.like(stringExpression.get().expression, "%" + stringExpression.get().value);
            case NOT_ENDS_WITH:
                return cb.notLike(stringExpression.get().expression, "%" + stringExpression.get().value);
            case CONTAINS:
                return cb.like(stringExpression.get().expression, "%" + stringExpression.get().value + "%");
            case NOT_CONTAINS:
                return cb.notLike(stringExpression.get().expression, "%" + stringExpression.get().value + "%");
            case EXACT:
                if (wildcardSupport && stringExpression.get().hasWildcards) {
                    return cb.like(stringExpression.get().expression, stringExpression.get().value);
                } else {
                    return cb.equal(expression, filterValue);
                }
            case EQUALS:
                return cb.equal(expression, filterValue);
            case NOT_EXACT, NOT_EQUALS:
                return cb.notEqual(expression, filterValue);
            case IN:
                return filterValueAsCollection.get().size() == 1
                        ? cb.equal(expression, filterValueAsCollection.get().iterator().next())
                        : expression.in(filterValueAsCollection.get());
            case NOT_IN:
                return filterValueAsCollection.get().size() == 1
                        ? cb.notEqual(expression, filterValueAsCollection.get().iterator().next())
                        : expression.in(filterValueAsCollection.get()).not();
            case GLOBAL:
                throw new UnsupportedOperationException("MatchMode.GLOBAL currently not supported!");
        }
        return null;
    }

    <TC extends Comparable<? super TC>> Predicate predicateFromFilterComparable(CriteriaBuilder cb,
            Expression<TC> objectExpression, FilterMeta filter, TC filterValue, Object filterValueCollection) {
        @SuppressWarnings("unchecked")
        Lazy<Collection<TC>> filterValueAsCollection = new Lazy<>(() -> (Collection<TC>) filterValueCollection);
        return switch (filter.getMatchMode()) {
            case LESS_THAN -> cb.lessThan(objectExpression, filterValue);
            case LESS_THAN_EQUALS -> cb.lessThanOrEqualTo(objectExpression, filterValue);
            case GREATER_THAN -> cb.greaterThan(objectExpression, filterValue);
            case GREATER_THAN_EQUALS -> cb.greaterThanOrEqualTo(objectExpression, filterValue);
            case BETWEEN -> between(cb, objectExpression, filterValueAsCollection);
            case NOT_BETWEEN -> Optional.ofNullable(between(cb, objectExpression, filterValueAsCollection))
                    .map(Predicate::not).orElse(null);
            default -> null;
        };
    }

    private <TC extends Comparable<? super TC>> Predicate between(CriteriaBuilder cb,
            Expression<TC> objectExpression, Lazy<Collection<TC>> filterValueAsCollection) {
        Iterator<TC> iterBetween = filterValueAsCollection.get().iterator();
        TC lower = iterBetween.hasNext() ? iterBetween.next() : null;
        TC upper = iterBetween.hasNext() ? iterBetween.next() : null;
        return Stream.of(Optional.ofNullable(lower).map(l -> cb.greaterThanOrEqualTo(objectExpression, l)),
                Optional.ofNullable(upper).map(u -> cb.lessThanOrEqualTo(objectExpression, u)))
                .flatMap(Optional::stream).reduce(cb::and).orElse(null);
    }

    List<Order> processSortOrder(Map<String, MergedSortOrder> sortMeta,
                                 CriteriaBuilder cb, Root<TT> root,
                                 JoinResolver<TT> resolver, boolean cursorSupported) {
        Deque<Order> sortMetaOrdering = new ArrayDeque<>();
        AtomicBoolean userSortRequested = new AtomicBoolean();
        sortMeta.values().forEach(order -> {
            if (order.getRequestedSortMeta() != null) {
                processUserSortOrder(cb, resolver, order).ifPresent(sortOrder -> {
                    userSortRequested.set(true);
                    sortMetaOrdering.add(sortOrder);
                });
            } else if (order.getApplicationSort() != null) {
                processApplicationSortOrder(cursorSupported, order, sortMetaOrdering);
            } else {
                throw new IllegalStateException("Neither application sort request, nor UI sort request is available");
            }
        });
        if (cursorSupported && !userSortRequested.get()) {
            // default sort must lead the ordering, ahead of any application sorts,
            // because the cursor predicate is built on the default column
            var defaultOrders = cursor.get().defaultSort(cb, root);
            for (var it = defaultOrders.listIterator(defaultOrders.size()); it.hasPrevious(); ) {
                sortMetaOrdering.addFirst(it.previous());
            }
        }
        if (cursorSupported) {
            // append the unique tiebreaker column so the ordering is total,
            // otherwise rows whose sort value equals the cursor boundary value would be skipped or repeated
            Optional.ofNullable(cursor.get().tiebreakerSort(cb, root)).ifPresent(sortMetaOrdering::addLast);
        }
        return sortMetaOrdering.stream().toList();
    }

    static void processApplicationSortOrder(boolean cursorSupported, MergedSortOrder order,
                                            Deque<Order> sortMetaOrdering) {
        if (order.isHighPriority()) {
            if (cursorSupported) {
                log.warn("""
                        High priority application sort {} is not supported with cursor pagination,
                        ignoring application sort for this query""",
                        order.getApplicationSort());
            } else {
                sortMetaOrdering.addFirst(order.getApplicationSort());
            }
        } else {
            sortMetaOrdering.add(order.getApplicationSort());
        }
    }

    @SneakyThrows(ResolverException.class)
    private Optional<Order> processUserSortOrder(CriteriaBuilder cb, JoinResolver<TT> resolver,
                                                 MergedSortOrder order) {
        if (order.getRequestedSortMeta().getOrder() == SortOrder.ASCENDING) {
            return Optional.of(cb.asc(resolver.resolve(order.getRequestedSortMeta().getField())));
        } else if (order.getRequestedSortMeta().getOrder() == SortOrder.DESCENDING) {
            return Optional.of(cb.desc(resolver.resolve(order.getRequestedSortMeta().getField())));
        }
        return Optional.empty();
    }

    @SneakyThrows(ReflectiveOperationException.class)
    Object getPrimaryKey(Optional<TT> entry) {
        return jpaFinder.get().getEntityManager().get().getEntityManagerFactory().getPersistenceUnitUtil()
                .getIdentifier(entry.orElse(ConstructorUtils.invokeConstructor(getEntityClass())));
    }

    private Class<?> getPrimaryKeyClass() {
        return Optional.ofNullable(jpaFinder.get().getEntityManager().get().getMetamodel().entity(getEntityClass())
                        .getIdType()).orElseThrow(() ->
                        new IllegalStateException("Unable to determine primary key type from metamodel for " + getEntityClass()))
                .getJavaType();
    }

    /**
     * Unfortunately, CDI beans like {@link JPALazyDataModel} cannot contain serialization-related methods
     * as Weld doesn't handle that well. We have to put all those methods here and make this class truly Serializable
     *
     * @return new, corrected object
     * @throws ObjectStreamException
     */
    @Serial
    Object readResolve() throws ObjectStreamException {
        var corrected = create(x_do_not_use_in_builder);
        corrected.x_do_not_use_in_builder = x_do_not_use_in_builder;
        corrected.cachedQuery = cachedQuery;
        corrected.deserializedButNotInitialized = true;
        return corrected;
    }
}
