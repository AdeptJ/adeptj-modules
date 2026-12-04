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

package com.adeptj.modules.commons.validator.internal;

import jakarta.validation.ClockProvider;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.MessageInterpolator;
import jakarta.validation.ParameterNameProvider;
import jakarta.validation.TraversableResolver;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorContext;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link ValidatorFactoryWrapper}, the shield that keeps consumer code from closing the
 * factory owned by the bundle.
 *
 * <p>The delegate is a Mockito mock, so the tests see exactly which calls reach the real factory.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ValidatorFactoryWrapper")
class ValidatorFactoryWrapperTest {

    @Mock
    private ValidatorFactory delegate;

    @Mock
    private Validator validator;

    @Mock
    private ValidatorContext validatorContext;

    @Mock
    private MessageInterpolator messageInterpolator;

    @Mock
    private TraversableResolver traversableResolver;

    @Mock
    private ConstraintValidatorFactory constraintValidatorFactory;

    @Mock
    private ParameterNameProvider parameterNameProvider;

    @Mock
    private ClockProvider clockProvider;

    private ValidatorFactoryWrapper wrapper() {
        return new ValidatorFactoryWrapper(delegate);
    }

    @Nested
    @DisplayName("delegation")
    class Delegation {

        @Test
        @DisplayName("getValidator comes from the delegate")
        void getValidator() {
            when(delegate.getValidator()).thenReturn(validator);

            assertSame(validator, wrapper().getValidator());

            verify(delegate).getValidator();
        }

        @Test
        @DisplayName("usingContext comes from the delegate")
        void usingContext() {
            when(delegate.usingContext()).thenReturn(validatorContext);

            assertSame(validatorContext, wrapper().usingContext());

            verify(delegate).usingContext();
        }

        @Test
        @DisplayName("getMessageInterpolator comes from the delegate")
        void getMessageInterpolator() {
            when(delegate.getMessageInterpolator()).thenReturn(messageInterpolator);

            assertSame(messageInterpolator, wrapper().getMessageInterpolator());

            verify(delegate).getMessageInterpolator();
        }

        @Test
        @DisplayName("getTraversableResolver comes from the delegate")
        void getTraversableResolver() {
            when(delegate.getTraversableResolver()).thenReturn(traversableResolver);

            assertSame(traversableResolver, wrapper().getTraversableResolver());

            verify(delegate).getTraversableResolver();
        }

        @Test
        @DisplayName("getConstraintValidatorFactory comes from the delegate")
        void getConstraintValidatorFactory() {
            when(delegate.getConstraintValidatorFactory()).thenReturn(constraintValidatorFactory);

            assertSame(constraintValidatorFactory, wrapper().getConstraintValidatorFactory());

            verify(delegate).getConstraintValidatorFactory();
        }

        @Test
        @DisplayName("getParameterNameProvider comes from the delegate")
        void getParameterNameProvider() {
            when(delegate.getParameterNameProvider()).thenReturn(parameterNameProvider);

            assertSame(parameterNameProvider, wrapper().getParameterNameProvider());

            verify(delegate).getParameterNameProvider();
        }

        @Test
        @DisplayName("getClockProvider comes from the delegate")
        void getClockProvider() {
            when(delegate.getClockProvider()).thenReturn(clockProvider);

            assertSame(clockProvider, wrapper().getClockProvider());

            verify(delegate).getClockProvider();
        }

        @Test
        @DisplayName("unwrap is passed through with the requested type")
        void unwrap() {
            when(delegate.unwrap(String.class)).thenReturn("unwrapped");

            assertEquals("unwrapped", wrapper().unwrap(String.class));

            verify(delegate).unwrap(String.class);
        }

        @Test
        @DisplayName("a delegate that returns null is not turned into an error")
        void nullResultsArePassedThrough() {
            assertNull(wrapper().getValidator());
            assertNull(wrapper().usingContext());
            assertNull(wrapper().getMessageInterpolator());
            assertNull(wrapper().getTraversableResolver());
            assertNull(wrapper().getConstraintValidatorFactory());
            assertNull(wrapper().getParameterNameProvider());
            assertNull(wrapper().getClockProvider());
            assertNull(wrapper().unwrap(Object.class));
        }

        @Test
        @DisplayName("every accessor reaches the delegate once per call, results are not cached")
        void doesNotCacheDelegateResults() {
            when(delegate.getValidator()).thenReturn(validator);

            assertSame(validator, wrapper().getValidator());
            assertSame(validator, wrapper().getValidator());
            assertSame(validator, wrapper().getValidator());

            verify(delegate, times(3)).getValidator();
        }
    }

    @Nested
    @DisplayName("#close()")
    class Close {

        @Test
        @DisplayName("is refused so consumers can not shut the bundle's factory down")
        void isRefused() {
            UnsupportedOperationException thrown = assertThrows(UnsupportedOperationException.class,
                    wrapper()::close);
            assertEquals("Caller is not supposed to close ValidatorFactory!!", thrown.getMessage());
        }

        @Test
        @DisplayName("the delegate is never closed")
        void delegateStaysOpen() {
            assertThrows(UnsupportedOperationException.class, wrapper()::close);

            verify(delegate, never()).close();
            verifyNoInteractions(delegate);
        }

        @Test
        @DisplayName("repeated attempts keep failing, the wrapper is stateless")
        void repeatedAttemptsFail() {
            ValidatorFactory wrapper = wrapper();

            assertThrows(UnsupportedOperationException.class, wrapper::close);
            assertThrows(UnsupportedOperationException.class, wrapper::close);

            verifyNoInteractions(delegate);
        }

        @Test
        @DisplayName("other operations still work after a refused close")
        void otherOperationsStillWork() {
            ValidatorFactory wrapper = wrapper();
            when(delegate.getValidator()).thenReturn(validator);

            assertThrows(UnsupportedOperationException.class, wrapper::close);

            assertSame(validator, wrapper.getValidator());
        }

        @Test
        @DisplayName("the failure is not caused by a delegate problem")
        void hasNoCause() {
            assertThrows(UnsupportedOperationException.class, wrapper()::close);

            UnsupportedOperationException thrown = assertThrows(UnsupportedOperationException.class,
                    wrapper()::close);
            assertNull(thrown.getCause());
        }
    }

    @Nested
    @DisplayName("type shape")
    class TypeShape {

        @Test
        @DisplayName("is itself a ValidatorFactory, so it can be handed out transparently")
        void implementsTheContract() {
            assertInstanceOf(ValidatorFactory.class, wrapper());
        }

        @Test
        @DisplayName("is package private, only the service hands one out")
        void isPackagePrivate() {
            int modifiers = ValidatorFactoryWrapper.class.getModifiers();
            assertFalse(Modifier.isPublic(modifiers));
            assertFalse(Modifier.isProtected(modifiers));
            assertFalse(Modifier.isPrivate(modifiers));
        }

        @Test
        @DisplayName("holds no mutable state: one final delegate field only")
        void holdsOnlyTheDelegate() {
            var fields = ValidatorFactoryWrapper.class.getDeclaredFields();
            assertEquals(1, fields.length);
            assertTrue(Modifier.isPrivate(fields[0].getModifiers()));
            assertTrue(Modifier.isFinal(fields[0].getModifiers()));
            assertEquals(ValidatorFactory.class, fields[0].getType());
        }

        @Test
        @DisplayName("overrides every ValidatorFactory method, nothing falls through to Object")
        void overridesEveryFactoryMethod() {
            for (Method method : ValidatorFactory.class.getDeclaredMethods()) {
                assertDoesNotThrowWrapperMethod(method);
            }
        }

        private void assertDoesNotThrowWrapperMethod(Method method) {
            try {
                Method override = ValidatorFactoryWrapper.class.getDeclaredMethod(method.getName(),
                        method.getParameterTypes());
                assertTrue(Modifier.isPublic(override.getModifiers()), method.getName() + " must stay public");
            } catch (NoSuchMethodException e) {
                throw new AssertionError("ValidatorFactoryWrapper does not implement " + method, e);
            }
        }
    }

    @Test
    @DisplayName("the mock stays untouched until the wrapper acts on it")
    void noInteractionsBeforeTheCall() {
        verifyNoInteractions(delegate, validator, validatorContext, messageInterpolator, traversableResolver,
                constraintValidatorFactory, parameterNameProvider, clockProvider);
    }
}
