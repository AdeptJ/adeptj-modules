/*
###############################################################################
#                                                                             #
#    Copyright 2016, AdeptJ (http://www.adeptj.com)                           #
#                                                                             #
#    Licensed under the Apache License, Version 2.0 (the "License");          #
#    you may not use this file except in compliance with the License.         #
#    You may obtain a copy of the License at                                  #
#                                                                             #
#        http://www.apache.org/licenses/LICENSE-2.0                           #
#                                                                             #
#    Unless required by applicable law or agreed to in writing, software      #
#    distributed under the License is distributed on an "AS IS" BASIS,        #
#    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. #
#    See the License for the specific language governing permissions and      #
#    limitations under the License.                                           #
#                                                                             #
###############################################################################
*/

package com.adeptj.modules.jaxrs.resteasy.contextresolver;

import com.adeptj.modules.commons.validator.ValidatorService;
import jakarta.annotation.Priority;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.executable.ExecutableType;
import jakarta.ws.rs.ext.Provider;
import org.jboss.resteasy.plugins.validation.GeneralValidatorImpl;
import org.jboss.resteasy.spi.validation.GeneralValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ValidatorContextResolver}.
 *
 * <p>The {@link ValidatorService} and its {@link ValidatorFactory} are mocked, only the arguments
 * handed over to RESTEasy's {@link GeneralValidatorImpl} are of interest here.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ValidatorContextResolver")
class ValidatorContextResolverTest {

    @Mock
    private ValidatorFactory validatorFactory;

    private static ValidatorService service(ValidatorFactory factory, boolean executableValidation,
                                            Set<ExecutableType> executableTypes) {
        ValidatorService validatorService = mock(ValidatorService.class);
        when(validatorService.getValidatorFactory()).thenReturn(factory);
        when(validatorService.isExecutableValidationEnabled()).thenReturn(executableValidation);
        when(validatorService.getDefaultValidatedExecutableTypes()).thenReturn(executableTypes);
        return validatorService;
    }

    private static ValidatorService defaultService() {
        return service(mock(ValidatorFactory.class), true, EnumSet.of(ExecutableType.NON_GETTER_METHODS));
    }

    @Nested
    @DisplayName("#getContext(Class)")
    class GetContext {

        @ParameterizedTest(name = "type {0} resolves the cached validator")
        @ValueSource(classes = {String.class, Object.class, GeneralValidator.class, int.class})
        void alwaysReturnsTheSameValidator(Class<?> type) {
            ValidatorContextResolver resolver = new ValidatorContextResolver(defaultService());
            GeneralValidator validator = resolver.getContext(type);
            assertNotNull(validator);
            assertSame(validator, resolver.getContext(type));
        }

        @Test
        @DisplayName("RESTEasy passes null while processing resource methods at bootstrap time")
        void nullTypeStillReturnsTheValidator() {
            ValidatorContextResolver resolver = new ValidatorContextResolver(defaultService());
            assertSame(resolver.getContext(String.class), resolver.getContext(null));
        }

        @Test
        @DisplayName("the resolved validator is RESTEasy's own GeneralValidatorImpl")
        void resolvesTheResteasyValidatorImplementation() {
            GeneralValidator validator = new ValidatorContextResolver(defaultService()).getContext(Object.class);
            assertInstanceOf(GeneralValidatorImpl.class, validator);
        }

        @Test
        @DisplayName("the validator is created once in the constructor and reused for every lookup")
        void validatorIsBuiltOnce() {
            ValidatorContextResolver resolver = new ValidatorContextResolver(defaultService());
            assertSame(resolver.getContext(String.class), resolver.getContext(Long.class));
        }

        @Test
        @DisplayName("the injected service is consulted exactly once per setting")
        void readsTheValidatorSettingsOnce() {
            ValidatorService validatorService = defaultService();
            new ValidatorContextResolver(validatorService);
            verify(validatorService).getValidatorFactory();
            verify(validatorService).isExecutableValidationEnabled();
            verify(validatorService).getDefaultValidatedExecutableTypes();
        }
    }

    @Nested
    @DisplayName("#ValidatorContextResolver(ValidatorService)")
    class Construction {

        @Test
        @DisplayName("the mock ValidatorFactory is accepted untouched")
        void mockFactoryIsAccepted() {
            assertNotNull(new ValidatorContextResolver(service(validatorFactory, false,
                    EnumSet.noneOf(ExecutableType.class))).getContext(Object.class));
        }

        @Test
        @DisplayName("a missing ValidatorService fails with NullPointerException")
        void nullValidatorServiceThrows() {
            assertThrows(NullPointerException.class, () -> new ValidatorContextResolver(null));
        }

        @Test
        @DisplayName("RESTEasy rejects a ValidatorService without default validated executable types")
        void nullExecutableTypesAreRejectedByResteasy() {
            ValidatorService validatorService = service(mock(ValidatorFactory.class), true, null);
            assertThrows(NullPointerException.class, () -> new ValidatorContextResolver(validatorService));
        }

        @Test
        @DisplayName("executable validation switched off is accepted")
        void disabledExecutableValidation() {
            ValidatorService validatorService = service(mock(ValidatorFactory.class), false,
                    EnumSet.allOf(ExecutableType.class));
            assertNotNull(new ValidatorContextResolver(validatorService).getContext(Object.class));
        }
    }

    @Nested
    @DisplayName("provider annotations")
    class Annotations {

        @Test
        void priorityIsFourThousandFiveHundred() {
            Priority priority = ValidatorContextResolver.class.getAnnotation(Priority.class);
            assertNotNull(priority);
            assertEquals(4500, ValidatorContextResolver.PRIORITY);
            assertEquals(4500, priority.value());
        }

        @Test
        @DisplayName("it is a provider but declares no media types, validation is not media bound")
        void isAProviderWithoutProduces() {
            assertNotNull(ValidatorContextResolver.class.getAnnotation(Provider.class));
            org.junit.jupiter.api.Assertions.assertNull(ValidatorContextResolver.class.getAnnotation(
                    jakarta.ws.rs.Produces.class));
        }
    }
}
