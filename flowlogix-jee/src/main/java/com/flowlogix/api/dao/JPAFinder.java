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
package com.flowlogix.api.dao;

import com.flowlogix.jeedao.InheritableDaoHelper;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Easily add a composable query enhancement criteria to
 * {@link #findAll()} and {@link #findRange(long, long)} methods,
 * as well as {@link #count()} methods.
 * <p>
 * Another differentiator is that this class doesn't require inheritance,
 * although some use cases could inherit from {@link InheritableDaoHelper} class.
 * <p>
 * <em>Simple Example:</em>
 * {@snippet class="com.flowlogix.demo.jeedao.ExampleDAO" region="simpleExampleDAO"}
 * <p>
 * <em>Injected Example:</em>
 * {@snippet class="com.flowlogix.demo.jeedao.InjectedDAO" region="injectedExampleDAO"}
 * <p>
 * <em>Injected Example with non-default EntityManager:</em>
 * {@snippet class="com.flowlogix.demo.jeedao.InjectedNonDefaultDAO" region="injectedNonDefaultExampleDAO"}
 *
 * @param <TT> Entity Type
 *
 * @author lprimak
 */
public interface JPAFinder<TT> {
    /**
     * finds all entities.
     *
     * @return query
     */
    TypedQuery<TT> findAll();

    /**
     * find all entities with enriched, composable criteria.
     * <p>
     * Example:
     * <p>
     * {@code findAll(enhancement::accept)}
     * <p>
     * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoParameters"}
     *
     * @param queryCriteria
     * @return query
     */
    TypedQuery<TT> findAll(Consumer<QueryCriteria<TT>> queryCriteria);

    /**
     * find entities given a specified range.
     *
     * @param min minimum index, starting with zero
     * @param max maximum index
     * @return query
     */
    TypedQuery<TT> findRange(long min, long max);

    /**
     * find entities with enriched, composable criteria given a specified range.
     *
     * @param min minimum index, starting with zero
     * @param max maximum index
     * @param queryCriteria
     * @return query
     */
    TypedQuery<TT> findRange(long min, long max, Consumer<QueryCriteria<TT>> queryCriteria);

    /**
     * count rows.
     * @return row count
     */
    long count();

    /**
     * count with enriched, composable criteria.
     *
     * @param countQueryCriteria
     * @return row count
     */
    long count(Consumer<CountQueryCriteria<TT>> countQueryCriteria);

    /**
     * Creates a query that selects the entity, customized by the given function.
     * <p>
     * Short form of {@link CriteriaExtensions#createQuery(CriteriaBuilder, Class, BiConsumer)},
     * which is the implementation of the API proposed for Jakarta Persistence, followed by
     * {@link CriteriaExtensions#executeIn(CriteriaQuery, jakarta.persistence.EntityManager)},
     * bound to the entity type and the entity manager of this finder.
     * The function is called exactly once with a new {@link CriteriaQuery},
     * whose only root and selection is the entity, and with that {@link Root}.
     * <p>
     * The same function can be passed to {@link #getResultCount(BiConsumer)} when declared as
     * {@code BiConsumer<CriteriaQuery<?>, Root<TT>>}, and functions can be combined via
     * {@link BiConsumer#andThen(BiConsumer)}. {@link QueryEnhancement} shares a function
     * between find and count queries without the wildcard type.
     * <p>
     * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoCreateQuery"}
     *
     * @param criteria customizes the query, i.e. adds restrictions and ordering
     * @return query
     */
    default TypedQuery<TT> createQuery(BiConsumer<? super CriteriaQuery<TT>, ? super Root<TT>> criteria) {
        Objects.requireNonNull(criteria, "criteria");
        return findAll(qc -> criteria.accept(qc.query(), qc.root()));
    }

    /**
     * Counts the results of the query customized by the given function.
     * <p>
     * Stand-in for {@code TypedQuery.getResultCount()}, which is available starting with Jakarta Persistence 4.0
     *
     * @see #createQuery(BiConsumer)
     * @param criteria customizes the query, i.e. adds restrictions
     * @return row count
     */
    default long getResultCount(BiConsumer<? super CriteriaQuery<Long>, ? super Root<TT>> criteria) {
        Objects.requireNonNull(criteria, "criteria");
        return count(cqc -> criteria.accept(cqc.query(), cqc.root()));
    }

    /**
     * QueryCriteria record contains {@link CriteriaBuilder}, {@link Root} and {@link CriteriaQuery}.
     * @param <TT> Entity Type of Criteria
     * @param builder
     * @param root
     * @param query
     */
    record QueryCriteria<TT>(CriteriaBuilder builder, Root<TT> root, CriteriaQuery<TT> query) {
        /**
         * Creates a partial builder.
         * @return query criteria builder and root, without the JPA {@link CriteriaQuery} object
         */
        public CriteriaBuilderAndRoot<TT> partial() {
            return new CriteriaBuilderAndRoot<>(builder, root);
        }
    }

    /**
     * Specialized <b>Count</b>QueryCriteria record contains.
     * {@link CriteriaBuilder}, {@link Root} and {@link CriteriaQuery}{@code <Long>}
     * @param <TT> Entity Type of Criteria
     * @param builder
     * @param root
     * @param query
     */
    record CountQueryCriteria<TT>(CriteriaBuilder builder, Root<TT> root, CriteriaQuery<Long> query) {
        /**
         * Creates a wrapper object for builder and root.
         * @return query criteria builder and root, without the JPA {@link CriteriaQuery} object
         */
        public CriteriaBuilderAndRoot<TT> partial() {
            return new CriteriaBuilderAndRoot<>(builder, root);
        }
    }

    /**
     * Partial query criteria, only {@link CriteriaBuilder} and {@link Root}.
     * Used by enriched count and find query methods / lambdas
     * <p>
     * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoParameters"}
     *
     * @param builder
     * @param root
     * @param <TT>
     */
    record CriteriaBuilderAndRoot<TT>(CriteriaBuilder builder, Root<TT> root) { }

    /**
     * Convenience interface for use with {@link CriteriaBuilderAndRoot} and {@link QueryCriteria}
     * and is able to compose many enhanced query lambdas together.
     * <p>
     * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoParameters"}

     * @param <TT> Entity Type
     */
    interface QueryEnhancement<TT> extends BiConsumer<CriteriaBuilderAndRoot<TT>, CriteriaQuery<?>> {
        /**
         * Creates an enhancement that adds a filter (restriction) to the query.
         * <p>
         * Unlike calling {@link CriteriaQuery#where} directly, which replaces any existing restriction,
         * filters created by this method are combined with existing restrictions via {@code AND}.
         * This allows independent filters to be composed via {@link #andThen(QueryEnhancement)}
         * <p>
         * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoComposableFilters"}
         *
         * @param predicate creates the filter from {@link CriteriaBuilder} and {@link Root}
         * @return enhancement that adds the filter to the query
         * @param <TT> Entity Type
         */
        static <TT> QueryEnhancement<TT> filter(BiFunction<CriteriaBuilder, Root<TT>, Predicate> predicate) {
            Objects.requireNonNull(predicate, "predicate");
            return (partial, query) -> CriteriaExtensions.restrict(query,
                    predicate.apply(partial.builder(), partial.root()));
        }

        /**
         * Convenience method reference for use in {@link JPAFinder#findAll(Consumer)}
         * and {@link JPAFinder#findRange(long, long, Consumer)} parameters.
         *
         * @param criteria
         */
        default void accept(QueryCriteria<TT> criteria) {
            accept(criteria.partial(), criteria.query());
        }

        /**
         * Convenience method reference for use in {@link JPAFinder#count(Consumer)} parameters.
         * @param criteria
         */
        default void accept(CountQueryCriteria<TT> criteria) {
            accept(criteria.partial(), criteria.query());
        }

        /**
         * Allows for composition of enhancements via method references.
         * @see BiConsumer#andThen(BiConsumer)
         *
         * @param after
         * @return combination lambda
         */
        default QueryEnhancement<TT> andThen(QueryEnhancement<TT> after) {
            return (l, r) -> BiConsumer.super.andThen(after).accept(l, r);
        }
    }
}
