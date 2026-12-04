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
package com.flowlogix.demo.jeedao;

import com.flowlogix.api.dao.CriteriaExtensions;
import com.flowlogix.api.dao.JPANativeQuery;
import com.flowlogix.api.dao.JPAFinder.QueryEnhancement;
import com.flowlogix.demo.jeedao.entities.UserEntity;
import com.flowlogix.demo.jeedao.entities.UserEntity_;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import lombok.experimental.Delegate;
import lombok.experimental.ExtensionMethod;
import org.eclipse.persistence.annotations.BatchFetchType;
import org.eclipse.persistence.config.QueryHints;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Demonstrates enhanced queries.
 */
@Stateless
@ExtensionMethod(CriteriaExtensions.class)
public class UserDAO {
    @Inject
    @Delegate
    JPANativeQuery<UserEntity> jpaFinder;
    // @start region="daoParameters"
    // tag::daoParameters[] // @replace regex='.*\n' replacement=""
    public record CountAndList(long count, List<UserEntity> list) { }
    public CountAndList countAndList(String userName) {
        // add "where fullName = 'userName'" clause
        QueryEnhancement<UserEntity> enhancement = (partial, criteria) -> criteria
                .where(partial.builder().equal(partial.root()
                        .get(UserEntity_.fullName), userName));

        return new CountAndList(jpaFinder.count(enhancement::accept),
                jpaFinder.findAll(enhancement::accept)
                .setHint(QueryHints.BATCH_TYPE, BatchFetchType.IN)
                .getResultList());
    }
    // end::daoParameters[] // @replace regex='.*\n' replacement=""
    // @end

    // @start region="daoExtractedParameters"
    // tag::daoExtractedParameters[] // @replace regex='.*\n' replacement=""
    public CountAndList extractedCountAndList(String userName) {
        // add "where fullName = 'userName'" clause
        QueryEnhancement<UserEntity> enhancement = (partial, criteria) -> criteria
                .where(partial.builder().equal(partial.root()
                        .get(UserEntity_.fullName), userName));
        // descending order for queries
        QueryEnhancement<UserEntity> orderBy = (partial, criteria) -> criteria
                .orderBy(partial.builder().desc(partial.root().get(UserEntity_.fullName)));

        return new CountAndList(jpaFinder.count(enhancement::accept),
                jpaFinder.findAll(enhancement.andThen(orderBy)::accept)
                .getResultList());
    }
    // end::daoExtractedParameters[] // @replace regex='.*\n' replacement=""
    // @end

    // @start region="daoComposableFilters"
    // tag::daoComposableFilters[] // @replace regex='.*\n' replacement=""
    public CountAndList filteredCountAndList(String fullNamePattern, int zipCode) {
        // add "where fullName like 'fullNamePattern'" clause
        QueryEnhancement<UserEntity> byName = QueryEnhancement.filter((cb, user) ->
                cb.like(user.get(UserEntity_.fullName), fullNamePattern));
        // add "and zipCode = 'zipCode'" clause, combined with any other filters
        QueryEnhancement<UserEntity> byZipCode = QueryEnhancement.filter((cb, user) ->
                cb.equal(user.get(UserEntity_.zipCode), zipCode));

        var filters = byName.andThen(byZipCode);
        return new CountAndList(jpaFinder.count(filters::accept),
                jpaFinder.findAll(filters::accept).getResultList());
    }
    // end::daoComposableFilters[] // @replace regex='.*\n' replacement=""
    // @end

    // @start region="daoRestrict"
    // tag::daoRestrict[] // @replace regex='.*\n' replacement=""
    public List<UserEntity> filteredList(String fullNamePattern, int zipCode) {
        return jpaFinder.findAll(qc -> qc.query()
                        // "where fullName like 'fullNamePattern' and zipCode = 'zipCode'"
                        .restrict(qc.builder().like(qc.root().get(UserEntity_.fullName), fullNamePattern))
                        .restrict(qc.builder().equal(qc.root().get(UserEntity_.zipCode), zipCode)))
                .getResultList();
    }
    // end::daoRestrict[] // @replace regex='.*\n' replacement=""
    // @end

    // @start region="daoCreateQuery"
    // tag::daoCreateQuery[] // @replace regex='.*\n' replacement=""
    public CountAndList countAndPage(String userName, int first, int pageSize) {
        // add "where fullName = 'userName'" clause
        BiConsumer<CriteriaQuery<?>, Root<UserEntity>> filter = (query, user) -> query
                .where(user.get(UserEntity_.fullName).equalTo(userName));
        // descending order for queries
        BiConsumer<CriteriaQuery<?>, Root<UserEntity>> orderBy = (query, user) -> query
                .orderBy(jpaFinder.getEntityManager().get().getCriteriaBuilder()
                        .desc(user.get(UserEntity_.userId)));

        return new CountAndList(jpaFinder.getResultCount(filter),
                jpaFinder.createQuery(filter.andThen(orderBy))
                        .setFirstResult(first).setMaxResults(pageSize)
                        .getResultList());
    }
    // end::daoCreateQuery[] // @replace regex='.*\n' replacement=""
    // @end

    // @start region="daoExecuteIn"
    // tag::daoExecuteIn[] // @replace regex='.*\n' replacement=""
    public List<UserEntity> findByName(String userName) {
        var em = jpaFinder.getEntityManager().get();
        return em.getCriteriaBuilder().createQuery(UserEntity.class, (query, user) -> query
                        .where(user.get(UserEntity_.fullName).equalTo(userName)))
                .executeIn(em)
                .getResultList();
    }
    // end::daoExecuteIn[] // @replace regex='.*\n' replacement=""
    // @end

    // @start region="nativeQuery"
    // tag::nativeQuery[] // @replace regex='.*\n' replacement=""
    public List<UserEntity> findByNative(String sql) {
        return jpaFinder.createNativeQuery(sql, jpaFinder.getEntityClass()).getResultList();
    }
    // end::nativeQuery[] // @replace regex='.*\n' replacement=""
    // @end
}
