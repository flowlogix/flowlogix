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
package com.flowlogix.examples.ui;

import static java.util.Objects.requireNonNullElseGet;
import static java.util.function.Predicate.not;
import static java.util.stream.Collectors.joining;
import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.stream.Stream;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import lombok.Cleanup;
import lombok.Getter;
import lombok.SneakyThrows;

@Named
@Getter
@ApplicationScoped
public class EnvironmentInfo {
    /// Project version without `-SNAPSHOT`, and commit, such as `11.x-58e70e2`.
    /// Blank when built outside of git.
    private final String version;

    @SneakyThrows(IOException.class)
    public EnvironmentInfo() {
        @Cleanup InputStream is = requireNonNullElseGet(
                getClass().getClassLoader().getResourceAsStream("git.properties"),
                InputStream::nullInputStream);
        Properties props = new Properties();
        props.load(is);

        version = Stream.of(props.getProperty("git.build.version", "").replace("-SNAPSHOT", ""),
                props.getProperty("git.commit.id.abbrev", "")).filter(not(String::isEmpty)).collect(joining("-"));
    }
}
