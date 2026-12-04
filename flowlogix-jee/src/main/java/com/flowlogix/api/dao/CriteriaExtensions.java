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

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;

/**
 * Extension methods for the Jakarta Persistence Criteria API.
 * <p>
 * Can be called as static methods, or as if they were declared by {@link CriteriaBuilder}
 * and {@link CriteriaQuery}, when used with {@link lombok.experimental.ExtensionMethod}
 * <p>
 * {@snippet class = "com.flowlogix.demo.jeedao.UserDAO" region = "daoRestrict"}
 *
 * @author lprimak
 */
public final class CriteriaExtensions {
    private CriteriaExtensions() { }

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
