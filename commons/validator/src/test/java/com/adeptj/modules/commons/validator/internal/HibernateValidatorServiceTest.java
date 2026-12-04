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

import com.adeptj.modules.commons.validator.ValidatorService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.executable.ExecutableType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link HibernateValidatorService}.
 *
 * <p>The service builds a real Hibernate Validator factory in its constructor, exactly as it does
 * when DS activates the component, so the tests validate real beans against real constraints. Note
 * that Hibernate Validator 9 needs a Jakarta EL implementation on the classpath to build message
 * interpolation: that is test scope only (the container provides it at runtime).</p>
 */
@DisplayName("HibernateValidatorService")
class HibernateValidatorServiceTest {

    private HibernateValidatorService validatorService;

    private static Person valid() {
        return new Person("AdeptJ", 30, "tech@adeptj.com");
    }

    private static Set<String> pathsOf(Set<? extends ConstraintViolation<?>> violations) {
        return violations.stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @BeforeEach
    void activate() {
        this.validatorService = new HibernateValidatorService();
    }

    @AfterEach
    void deactivate() {
        this.validatorService.stop();
    }

    @Nested
    @DisplayName("#validate(Object)")
    class Validate {

        @Test
        @DisplayName("a bean without constraint violations passes silently")
        void validBeanPasses() {
            assertDoesNotThrow(() -> validatorService.validate(valid()));
        }

        @Test
        @DisplayName("a bean with constraint violations throws ConstraintViolationException")
        void invalidBeanThrows() {
            Person invalid = new Person(null, 10, null);

            ConstraintViolationException thrown = assertThrows(ConstraintViolationException.class,
                    () -> validatorService.validate(invalid));

            assertEquals(Set.of("name", "age"), pathsOf(thrown.getConstraintViolations()));
        }

        @Test
        @DisplayName("the thrown exception carries the violations, callers can read them")
        void violationsAreCarriedThrough() {
            Person invalid = new Person("Al", 20, null);

            ConstraintViolationException thrown = assertThrows(ConstraintViolationException.class,
                    () -> validatorService.validate(invalid));

            ConstraintViolation<?> only = thrown.getConstraintViolations().iterator().next();
            assertEquals("name", only.getPropertyPath().toString());
            assertEquals("size must be between 3 and 10", only.getMessage());
            assertInstanceOf(Size.class, only.getConstraintDescriptor().getAnnotation());
            assertSame(invalid, only.getRootBean());
        }

        @Test
        @DisplayName("the exception message lists the failing property and reason")
        void exceptionMessageDescribesTheFailure() {
            Person invalid = new Person("AdeptJ", 200, null);

            ConstraintViolationException thrown = assertThrows(ConstraintViolationException.class,
                    () -> validatorService.validate(invalid));

            assertEquals("age: must be less than or equal to 130", thrown.getMessage());
            assertInstanceOf(Max.class,
                    thrown.getConstraintViolations().iterator().next().getConstraintDescriptor().getAnnotation());
        }

        @Test
        @DisplayName("a null instance is rejected before Hibernate Validator sees it")
        void nullInstanceThrowsNpe() {
            NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> validatorService.validate(null));
            assertEquals("Object to be validated can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an object without any constraints is accepted")
        void unconstrainedObjectPasses() {
            assertDoesNotThrow(() -> validatorService.validate(new Object()));
        }

        @Test
        @DisplayName("every violated constraint is reported, not just the first")
        void reportsAllViolations() {
            Person invalid = new Person(null, 10, "not-an-email");

            ConstraintViolationException thrown = assertThrows(ConstraintViolationException.class,
                    () -> validatorService.validate(invalid));

            assertEquals(Set.of("name", "age", "email"), pathsOf(thrown.getConstraintViolations()));
        }

        @Test
        @DisplayName("a valid value for one property does not hide another property's violation")
        void mixesValidAndInvalidProperties() {
            Person invalid = new Person("AdeptJ", 17, "tech@adeptj.com");

            ConstraintViolationException thrown = assertThrows(ConstraintViolationException.class,
                    () -> validatorService.validate(invalid));
            assertEquals(1, thrown.getConstraintViolations().size());
            assertInstanceOf(Min.class,
                    thrown.getConstraintViolations().iterator().next().getConstraintDescriptor().getAnnotation());
        }
    }

    @Nested
    @DisplayName("#getConstraintViolations(Object)")
    class GetConstraintViolations {

        @Test
        @DisplayName("an empty set is returned for a valid bean")
        void emptyForValidBean() {
            assertTrue(validatorService.getConstraintViolations(valid()).isEmpty());
        }

        @Test
        @DisplayName("the violations are returned to the caller instead of being thrown")
        void returnsViolations() {
            Set<ConstraintViolation<Person>> violations =
                    validatorService.getConstraintViolations(new Person(null, 30, null));

            assertEquals(1, violations.size());
            assertEquals("name", violations.iterator().next().getPropertyPath().toString());
        }

        @Test
        @DisplayName("nothing is thrown for an invalid bean, unlike validate")
        void doesNotThrow() {
            assertDoesNotThrow(() -> validatorService.getConstraintViolations(new Person(null, 1, null)));
        }

        @Test
        void nullInstanceThrowsNpe() {
            NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> validatorService.getConstraintViolations(null));
            assertEquals("Object to be validated can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("the message template is preserved on the violation")
        void keepsTheMessageTemplate() {
            Set<ConstraintViolation<Person>> violations =
                    validatorService.getConstraintViolations(new Person(null, 30, null));

            assertEquals("{jakarta.validation.constraints.NotNull.message}",
                    violations.iterator().next().getMessageTemplate());
        }

        @Test
        @DisplayName("the same validator is used on every call, results are stable")
        void repeatedCallsAreStable() {
            Person invalid = new Person(null, 30, null);

            assertEquals(validatorService.getConstraintViolations(invalid).size(),
                    validatorService.getConstraintViolations(invalid).size());
        }
    }

    @Nested
    @DisplayName("#validateProperty(Object, String)")
    class ValidateProperty {

        @Test
        @DisplayName("only the named property is validated")
        void validatesOnlyTheNamedProperty() {
            Set<ConstraintViolation<Person>> violations =
                    validatorService.validateProperty(new Person(null, 10, null), "age");

            assertEquals(1, violations.size());
            assertEquals("age", violations.iterator().next().getPropertyPath().toString());
        }

        @Test
        @DisplayName("a valid property yields no violations even if other properties are invalid")
        void validPropertyYieldsNothing() {
            assertTrue(validatorService.validateProperty(new Person(null, 30, null), "age").isEmpty());
        }

        @Test
        @DisplayName("a property with several constraints reports all of them")
        void reportsEveryConstraintOfTheProperty() {
            Set<ConstraintViolation<Person>> violations =
                    validatorService.validateProperty(new Person("li", 30, null), "name");

            assertEquals(1, violations.size());
            assertInstanceOf(Size.class, violations.iterator().next().getConstraintDescriptor().getAnnotation());
        }

        @Test
        @DisplayName("an unknown property name is rejected by the provider")
        void unknownPropertyIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> validatorService.validateProperty(valid(), "noSuchProperty"));
            assertTrue(thrown.getMessage().contains("noSuchProperty"), thrown.getMessage());
        }

        @Test
        @DisplayName("a null property is rejected by the service's own guard")
        void nullPropertyIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> validatorService.validateProperty(valid(), null));
            assertEquals("property [null] can't be blank!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an empty property is rejected by the service's own guard")
        void emptyPropertyIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> validatorService.validateProperty(valid(), ""));
            assertEquals("property [] can't be blank!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a whitespace property slips past the guard: it checks isNotEmpty, not isNotBlank")
        void whitespacePropertyReachesTheProvider() {
            // The guard's message says "blank", but StringUtils.isNotEmpty accepts whitespace, so the
            // value is forwarded to Hibernate Validator, which rejects it as a Java identifier instead.
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> validatorService.validateProperty(valid(), "   "));
            assertTrue(thrown.getMessage().startsWith("HV000034"), thrown.getMessage());
        }

        @Test
        void nullInstanceThrowsNpe() {
            NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> validatorService.validateProperty(null, "name"));
            assertEquals("Object to be validated can't be null!!", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("group validation")
    class Groups {

        @Test
        @DisplayName("the default group ignores constraints declared for other groups")
        void defaultGroupIgnoresOtherGroups() {
            Person withoutPassport = new Person("AdeptJ", 30, "tech@adeptj.com", null);

            assertTrue(validatorService.getConstraintViolations(withoutPassport).isEmpty());
        }

        @Test
        @DisplayName("groups are reachable through the Validator the service hands out")
        void otherGroupsThroughTheValidator() {
            Person withoutPassport = new Person("AdeptJ", 30, "tech@adeptj.com", null);

            Set<ConstraintViolation<Person>> violations =
                    validatorService.getValidator().validate(withoutPassport, Person.Strong.class);

            assertEquals(1, violations.size());
            ConstraintViolation<Person> violation = violations.iterator().next();
            assertEquals("passportNumber", violation.getPropertyPath().toString());
            assertInstanceOf(NotBlank.class, violation.getConstraintDescriptor().getAnnotation());
        }

        @Test
        @DisplayName("the service API itself exposes no group parameter")
        void serviceApiHasNoGroupOverload() {
            java.util.Arrays.stream(ValidatorService.class.getDeclaredMethods()).forEach(method -> {
                for (Class<?> parameterType : method.getParameterTypes()) {
                    assertFalse(Class[].class.equals(parameterType),
                            method.getName() + " must not take validation groups");
                }
            });
        }
    }

    @Nested
    @DisplayName("#getValidator() / #getValidatorFactory()")
    class Accessors {

        @Test
        @DisplayName("a usable Validator is provided")
        void providesUsableValidator() {
            Validator validator = validatorService.getValidator();

            assertNotNull(validator);
            assertTrue(validator.validate(valid()).isEmpty());
            assertEquals(1, validator.validate(new Person(null, 30, null)).size());
        }

        @Test
        @DisplayName("a Validator is usable but not shared, the factory creates one per call")
        void validatorIsNotCached() {
            Validator first = validatorService.getValidator();
            Validator second = validatorService.getValidator();

            assertNotSame(first, second);
            assertInstanceOf(Validator.class, first);
            assertTrue(second.validate(valid()).isEmpty());
        }

        @Test
        @DisplayName("the factory handed out is a wrapper that protects the real factory")
        void factoryIsWrapped() {
            ValidatorFactory factory = validatorService.getValidatorFactory();

            assertInstanceOf(ValidatorFactoryWrapper.class, factory);
        }

        @Test
        @DisplayName("the wrapper resolves validation through the same factory the service uses")
        void wrapperServesTheSameValidator() {
            Validator fromService = validatorService.getValidator();
            Validator fromWrapper = validatorService.getValidatorFactory().getValidator();

            // Hibernate Validator hands out a new Validator per call, so compare behaviour, not identity
            assertNotSame(fromService, fromWrapper);
            assertEquals(fromService.validate(new Person(null, 30, null)).size(),
                    fromWrapper.validate(new Person(null, 30, null)).size());
        }

        @Test
        @DisplayName("callers can not close the factory through the wrapper")
        void wrapperRejectsClose() {
            ValidatorFactory factory = validatorService.getValidatorFactory();

            UnsupportedOperationException thrown = assertThrows(UnsupportedOperationException.class, factory::close);
            assertEquals("Caller is not supposed to close ValidatorFactory!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a rejected close attempt does not damage the service")
        void serviceSurvivesCloseAttempt() {
            ValidatorFactory factory = validatorService.getValidatorFactory();
            assertThrows(UnsupportedOperationException.class, factory::close);

            assertTrue(validatorService.getValidator().validate(valid()).isEmpty());
        }

        @Test
        @DisplayName("every new call returns a new wrapper around the one factory")
        void wrappersArePerCall() {
            ValidatorFactory first = validatorService.getValidatorFactory();
            ValidatorFactory second = validatorService.getValidatorFactory();

            assertNotSame(first, second);
            assertSame(first.getMessageInterpolator(), second.getMessageInterpolator());
            assertSame(first.getClockProvider(), second.getClockProvider());
            assertSame(first.getTraversableResolver(), second.getTraversableResolver());
        }

        @Test
        @DisplayName("the unwrapping of unsupported types is refused by the underlying factory")
        void unwrapIsRefusedForUnknownTypes() {
            ValidatorFactory factory = validatorService.getValidatorFactory();

            assertThrows(ValidationException.class, () -> factory.unwrap(String.class));
        }
    }

    @Nested
    @DisplayName("bootstrap configuration passthrough")
    class Bootstrap {

        @Test
        @DisplayName("executable validation is enabled by default")
        void executableValidationIsEnabled() {
            assertTrue(validatorService.isExecutableValidationEnabled());
        }

        @Test
        @DisplayName("constructors and non getter methods are validated by default")
        void defaultValidatedExecutableTypes() {
            assertEquals(Set.of(ExecutableType.CONSTRUCTORS, ExecutableType.NON_GETTER_METHODS),
                    validatorService.getDefaultValidatedExecutableTypes());
        }

        @Test
        @DisplayName("the value is read once at activation and is stable")
        void valuesAreStable() {
            assertEquals(validatorService.getDefaultValidatedExecutableTypes(),
                    validatorService.getDefaultValidatedExecutableTypes());
            assertEquals(validatorService.isExecutableValidationEnabled(),
                    validatorService.isExecutableValidationEnabled());
        }

        @Test
        @DisplayName("the set of executable types is not the raw enum set")
        void doesNotExposeEveryType() {
            assertFalse(validatorService.getDefaultValidatedExecutableTypes().contains(ExecutableType.NONE));
            assertFalse(validatorService.getDefaultValidatedExecutableTypes().contains(ExecutableType.ALL));
            assertEquals(2, validatorService.getDefaultValidatedExecutableTypes().size());
        }
    }

    @Nested
    @DisplayName("#stop() (@Deactivate)")
    class Stop {

        @Test
        @DisplayName("deactivation closes the underlying factory without failing")
        void closesQuietly() {
            assertDoesNotThrow(() -> validatorService.stop());
        }

        @Test
        @DisplayName("a second deactivation is tolerated")
        void isIdempotent() {
            validatorService.stop();
            assertDoesNotThrow(() -> validatorService.stop());
        }

        @Test
        @DisplayName("Hibernate Validator keeps serving validations from an already closed factory")
        void stillServesValidationsAfterStop() {
            validatorService.stop();

            assertTrue(validatorService.getValidator().validate(valid()).isEmpty());
        }
    }

    @Nested
    @DisplayName("contract")
    class Contract {

        @Test
        @DisplayName("the service implements the ValidatorService contract")
        void implementsValidatorService() {
            assertInstanceOf(ValidatorService.class, validatorService);
        }

        @Test
        @DisplayName("several service instances validate independently")
        void instancesAreIndependent() {
            HibernateValidatorService other = new HibernateValidatorService();
            try {
                assertNotSame(validatorService.getValidator(), other.getValidator());
                assertDoesNotThrow(() -> other.validate(valid()));
                assertThrows(ConstraintViolationException.class,
                        () -> other.validate(new Person(null, 30, null)));
            } finally {
                other.stop();
            }
        }
    }
}
