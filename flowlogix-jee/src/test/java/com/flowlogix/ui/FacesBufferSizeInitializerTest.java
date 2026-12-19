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
package com.flowlogix.ui;

import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ViewHandler;
import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import javax.naming.InitialContext;
import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import java.util.Set;
import static com.flowlogix.ui.FacesBufferSizeInitializer.COM_FLOWLOGIX_SET_FACELET_BUFFER_SIZE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FacesBufferSizeInitializerTest {
    @Mock
    ServletContext context;
    private final FacesBufferSizeInitializer initializer = new FacesBufferSizeInitializer();

    private void startup(Class<? extends NamingException> lookupFailure) {
        try (MockedConstruction<InitialContext> mocked = mockConstruction(InitialContext.class,
                (initialContext, settings) -> when(initialContext.lookup(anyString())).thenThrow(lookupFailure))) {
            initializer.onStartup(Set.of(), context);
        }
    }

    private void startupWithStage(String stage) {
        try (MockedConstruction<InitialContext> mocked = mockConstruction(InitialContext.class,
                (initialContext, settings) -> when(initialContext.lookup(ProjectStage.PROJECT_STAGE_JNDI_NAME))
                        .thenReturn(stage))) {
            initializer.onStartup(Set.of(), context);
        }
    }

    /// Payara and GlassFish say that the name is not found, and Open Liberty that it could not be instantiated
    @ParameterizedTest
    @ValueSource(classes = {NameNotFoundException.class, NamingException.class})
    void usesContextParameterWhenServerDoesNotOverrideStage(Class<? extends NamingException> lookupFailure) {
        when(context.getInitParameter(COM_FLOWLOGIX_SET_FACELET_BUFFER_SIZE)).thenReturn(" 64 ");
        when(context.getInitParameter(ProjectStage.PROJECT_STAGE_PARAM_NAME)).thenReturn("Development");
        startup(lookupFailure);
        verify(context).setInitParameter(ViewHandler.FACELETS_BUFFER_SIZE_PARAM_NAME, "65536");
    }

    /// The stage that the server sets wins over the one in web.xml
    @Test
    void serverStageOverridesContextParameter() {
        when(context.getInitParameter(COM_FLOWLOGIX_SET_FACELET_BUFFER_SIZE)).thenReturn("64");
        startupWithStage("Production");
        verify(context, never()).setInitParameter(any(), any());
    }
}
