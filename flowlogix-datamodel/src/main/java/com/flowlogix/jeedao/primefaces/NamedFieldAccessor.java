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
package com.flowlogix.jeedao.primefaces;

import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.SingularAttribute;
import jakarta.persistence.metamodel.Type.PersistenceType;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.apache.commons.lang3.ClassUtils;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.apache.commons.lang3.reflect.MethodUtils;
import org.omnifaces.util.FunctionalInterfaces.SerializableFunction;
import java.io.Serial;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/// Reads an attribute value via its JPA metamodel member,
/// for {@link CursorPagination.Field#named(String)} and {@link CursorPagination.Field#id()}.
/// @param <TT> entity type
@RequiredArgsConstructor
class NamedFieldAccessor<TT> implements SerializableFunction<TT, Comparable<?>> {
    @Serial
    private static final long serialVersionUID = 1L;

    private final SerializableFunction<EntityType<TT>, String> attributeNameResolver;
    private @Getter String attributeName;
    private transient volatile Resolved resolved;

    private record Resolved(List<SingularAttribute<?, ?>> path, PersistenceUnitUtil persistenceUnitUtil) { }

    boolean isResolved() {
        return resolved != null;
    }

    void resolve(EntityType<TT> entityType, PersistenceUnitUtil persistenceUnitUtil) {
        if (!isResolved()) {
            attributeName = attributeNameResolver.apply(entityType);
            resolved = new Resolved(resolvePath(entityType, attributeName), persistenceUnitUtil);
        }
    }

    @Override
    public Comparable<?> apply(TT entity) {
        var current = Objects.requireNonNull(resolved, "Cursor field is not resolved via the JPA metamodel");
        return (Comparable<?>) current.path().stream().reduce(Optional.<Object>of(entity),
                (value, attribute) -> value.map(instance -> read(attribute, instance, current.persistenceUnitUtil())),
                (first, second) -> second).orElse(null);
    }

    static <TT> String idAttributeName(EntityType<TT> entityType) {
        return Optional.of(entityType).filter(EntityType::hasSingleIdAttribute)
                .flatMap(type -> type.getSingularAttributes().stream().filter(SingularAttribute::isId).findFirst())
                .filter(id -> id.getType().getPersistenceType() == PersistenceType.BASIC)
                .map(Attribute::getName)
                .orElseThrow(() -> new IllegalArgumentException(("Cursor pagination by id: %s does not have "
                        + "a single basic @Id, composite keys are not supported, specify cursor fields instead")
                        .formatted(entityType.getJavaType().getName())));
    }

    /// Resolves a dotted path, i.e. `address.city`, through embeddables and to-one associations
    private static List<SingularAttribute<?, ?>> resolvePath(ManagedType<?> type, String path) {
        String[] parts = path.split("\\.", 2);
        var attribute = singularAttribute(type, parts[0]);
        if (parts.length == 1) {
            return List.of(requireComparable(attribute));
        }
        if (!(attribute.getType() instanceof ManagedType<?> nested)) {
            throw new IllegalArgumentException("Cursor field '%s' must be an embedded or to-one association"
                    .formatted(attribute.getName()));
        }
        return Stream.concat(Stream.of(attribute), resolvePath(nested, parts[1]).stream()).toList();
    }

    private static SingularAttribute<?, ?> singularAttribute(ManagedType<?> type, String name) {
        return type.getSingularAttributes().stream().filter(attribute -> attribute.getName().equals(name))
                .findFirst().orElseThrow(() -> new IllegalArgumentException(
                        "Cursor field '%s' is not a single-valued attribute of %s"
                                .formatted(name, type.getJavaType().getName())));
    }

    private static SingularAttribute<?, ?> requireComparable(SingularAttribute<?, ?> attribute) {
        if (attribute.getType().getPersistenceType() != PersistenceType.BASIC
                || !Comparable.class.isAssignableFrom(ClassUtils.primitiveToWrapper(attribute.getJavaType()))) {
            throw new IllegalArgumentException("Cursor field '%s' must be a basic Comparable attribute"
                    .formatted(attribute.getName()));
        }
        return attribute;
    }

    @SneakyThrows(ReflectiveOperationException.class)
    private static Object read(SingularAttribute<?, ?> attribute, Object instance, PersistenceUnitUtil util) {
        if (attribute.getDeclaringType().getPersistenceType() != PersistenceType.EMBEDDABLE
                && !util.isLoaded(instance, attribute.getName())) {
            throw new IllegalStateException("Cursor field '%s' of %s is not loaded, cursor fields must be eagerly fetched"
                    .formatted(attribute.getName(), instance.getClass().getName()));
        }
        return attribute.getJavaMember() instanceof Field field ? FieldUtils.readField(field, instance, true)
                : MethodUtils.invokeMethod(instance, true, attribute.getJavaMember().getName());
    }
}
