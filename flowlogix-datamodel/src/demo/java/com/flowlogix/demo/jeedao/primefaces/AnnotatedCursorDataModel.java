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
package com.flowlogix.demo.jeedao.primefaces;

import com.flowlogix.demo.jeedao.entities.UserEntity;
import com.flowlogix.demo.jeedao.entities.UserEntity_;
import com.flowlogix.demo.viewscoped.ViewScoped;
import com.flowlogix.jeedao.primefaces.CursorPagination;
import com.flowlogix.jeedao.primefaces.CursorPagination.Field;
import com.flowlogix.jeedao.primefaces.JPALazyDataModel;
import com.flowlogix.jeedao.primefaces.LazyModelConfig;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import lombok.Getter;
import java.io.Serializable;

@Named
@ViewScoped
@Getter
public class AnnotatedCursorDataModel implements Serializable {
    // @start region="annotation"
    // tag::annotation[] // @replace regex='.*\n' replacement=""
    // by @Id
    @Inject
    @LazyModelConfig(cursorPagination = true)
    JPALazyDataModel<UserEntity> idCursorModel;

    // by id (descending by default) or zipCode, named via static metamodel constants
    @Inject
    @LazyModelConfig(cursorFields = {UserEntity_.ID, UserEntity_.ZIP_CODE}, cursorDescending = true)
    JPALazyDataModel<UserEntity> fieldsCursorModel;
    // end::annotation[] // @replace regex='.*\n' replacement=""
    // @end

    @Inject
    JPALazyDataModel<UserEntity> namedCursorModel;

    @PostConstruct
    void initialize() {
        // @start region="named"
        // tag::named[] // @replace regex='.*\n' replacement=""
        namedCursorModel.initialize(builder -> builder
                .cursor(CursorPagination.create(Field.named(UserEntity_.ID)))
                .build());
        // end::named[] // @replace regex='.*\n' replacement=""
        // @end
    }
}
