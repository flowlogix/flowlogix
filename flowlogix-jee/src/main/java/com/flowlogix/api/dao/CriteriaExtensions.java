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

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.Objects;
import java.util.function.BiConsumer;

/**
 * Extension methods for the Jakarta Persistence Criteria API.
 * <p>
 * Can be called as static methods, or as if they were declared by {@link CriteriaBuilder}
 * and {@link CriteriaQuery}, when used with {@link lombok.experimental.ExtensionMethod}
 * <p>
 * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoExecuteIn"}
 * <p>
 * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoRestrict"}
 *
 * @author lprimak
 */
public final class CriteriaExtensions {
    private CriteriaExtensions() { }

    /**
     * Creates a criteria query that selects the entity, customized by the given function.
     * <p>
     * Implementation of the API proposed for Jakarta Persistence,
     * {@code CriteriaBuilder.createQuery(Class, BiConsumer)}.
     * The function is called exactly once with a new {@link CriteriaQuery},
     * whose only root and selection is the entity, and with that {@link Root}.
     *
     * @param builder criteria builder
     * @param entityClass root and result of the query
     * @param criteria customizes the query, i.e. adds restrictions and ordering
     * @param <T> Entity Type
     * @return criteria query
     */
    public static <T> CriteriaQuery<T> createQuery(CriteriaBuilder builder, Class<T> entityClass,
            BiConsumer<? super CriteriaQuery<T>, ? super Root<T>> criteria) {
        Objects.requireNonNull(criteria, "criteria");
        CriteriaQuery<T> query = builder.createQuery(entityClass);
        Root<T> root = query.from(entityClass);
        criteria.accept(query.select(root), root);
        return query;
    }

    /**
     * Creates an executable query from the criteria query.
     *
     * @param query criteria query
     * @param entityManager entity manager to execute the query in
     * @param <T> result type
     * @return query
     */
    public static <T> TypedQuery<T> executeIn(CriteriaQuery<T> query, EntityManager entityManager) {
        return entityManager.createQuery(query);
    }

    /**
     * Adds a restriction to the query.
     * <p>
     * Unlike {@link CriteriaQuery#where(Predicate...)}, which replaces any existing restriction,
     * the restriction is combined with the existing restrictions via {@code AND}.
     *
     * @param query criteria query
     * @param restriction restriction to add
     * @param <T> result type
     * @return the modified query
     */
    public static <T> CriteriaQuery<T> restrict(CriteriaQuery<T> query, Predicate restriction) {
        Predicate existing = query.getRestriction();
        return existing == null ? query.where(restriction) : query.where(existing, restriction);
    }
}
