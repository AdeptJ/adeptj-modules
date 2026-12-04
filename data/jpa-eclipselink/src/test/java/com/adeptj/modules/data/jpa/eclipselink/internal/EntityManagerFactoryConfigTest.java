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

package com.adeptj.modules.data.jpa.eclipselink.internal;

import jakarta.persistence.ValidationMode;
import org.eclipse.persistence.config.PersistenceUnitProperties;
import org.eclipse.persistence.logging.SessionLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link EntityManagerFactoryConfig}, the OSGi metatype that drives
 * {@code EntityManagerFactoryLifecycle}.
 *
 * <p>The interesting contract of a metatype is its set of defaults, because that is what an
 * administrator gets before touching the console. Defaults are declared on the annotation members, so
 * they are read through {@link Method#getDefaultValue()} - this does not require the annotation to be
 * retained at runtime. The behaviour that consumes these values lives in
 * {@code EntityManagerFactoryLifecycleTest}.</p>
 */
@DisplayName("EntityManagerFactoryConfig")
class EntityManagerFactoryConfigTest {

    private static Object defaultOf(String member) throws Exception {
        Method method = EntityManagerFactoryConfig.class.getDeclaredMethod(member);
        return method.getDefaultValue();
    }

    @Nested
    @DisplayName("annotation shape")
    class Shape {

        @Test
        @DisplayName("it is an annotation type, which is what @Designate(ocd = ...) requires")
        void isAnAnnotationType() {
            assertTrue(EntityManagerFactoryConfig.class.isAnnotation());
            assertTrue(EntityManagerFactoryConfig.class.isInterface());
        }

        @Test
        @DisplayName("every member is a zero-argument method, as metatype generation expects")
        void everyMemberIsAMemberMethod() {
            for (Method method : EntityManagerFactoryConfig.class.getDeclaredMethods()) {
                assertEquals(0, method.getParameterCount(), method.getName());
            }
        }

        @Test
        @DisplayName("the members the lifecycle actually reads all exist")
        void declaresEveryMemberTheLifecycleReads() {
            List<String> read = List.of("ddl_generation", "ddl_generation_output_mode",
                    "query_retry_attempt_count", "deploy_on_startup", "logging_level",
                    "eclipselink_slf4j_logger_fqcn", "log_query_parameters", "eclipselink_loggers",
                    "persistence_unit_transaction_type", "shared_cache_mode", "validation_mode",
                    "use_exception_handler", "exception_handler_fqcn", "jpa_properties");
            read.forEach(member -> assertDoesNotThrow(() -> defaultOf(member),
                    "missing metatype member " + member));
        }
    }

    @Nested
    @DisplayName("declared defaults")
    class Defaults {

        @ParameterizedTest(name = "{0} = {1}")
        @CsvSource(delimiter = '|', value = {
                "deploy_on_startup|true",
                "exception_handler_fqcn|com.adeptj.modules.data.jpa.eclipselink.extension.JpaExceptionHandler",
                "persistence_unit_transaction_type|RESOURCE_LOCAL",
                "shared_cache_mode|ENABLE_SELECTIVE",
                "validation_mode|NONE",
                "logging_level|FINE",
                "eclipselink_slf4j_logger_fqcn|com.adeptj.modules.data.jpa.eclipselink.extension.SLF4JLogger",
                "ddl_generation_output_mode|both",
                "ddl_generation|create-or-extend-tables"
        })
        void stringDefaults(String member, String expected) throws Exception {
            assertEquals(expected, defaultOf(member));
        }

        @Test
        void exceptionHandlerIsEnabledByDefault() throws Exception {
            assertEquals(Boolean.TRUE, defaultOf("use_exception_handler"));
        }

        @Test
        @DisplayName("members an administrator must supply deliberately have no default")
        void mandatoryMembersHaveNoDefault() throws Exception {
            assertNull(defaultOf("log_query_parameters"));
            assertNull(defaultOf("query_retry_attempt_count"));
            assertNull(defaultOf("jpa_properties"));
        }

        @Test
        @DisplayName("the default DDL mode and strategy are the EclipseLink constants")
        void ddlDefaultsMatchEclipseLink() throws Exception {
            assertEquals(PersistenceUnitProperties.DDL_BOTH_GENERATION, defaultOf("ddl_generation_output_mode"));
            assertEquals(PersistenceUnitProperties.CREATE_OR_EXTEND, defaultOf("ddl_generation"));
        }

        @Test
        @DisplayName("the default logger list is the full set of EclipseLink log categories")
        void defaultLoggerList() throws Exception {
            String[] expected = Arrays.stream(new String[]{
                            SessionLog.CONNECTION, SessionLog.JPA, SessionLog.SEQUENCING, SessionLog.SQL,
                            SessionLog.QUERY, SessionLog.CACHE, SessionLog.TRANSACTION, SessionLog.WEAVER,
                            SessionLog.METADATA, SessionLog.METAMODEL, SessionLog.PROPERTIES, SessionLog.DDL,
                            SessionLog.SERVER, SessionLog.EVENT, SessionLog.MISC})
                    .map(category -> PersistenceUnitProperties.CATEGORY_LOGGING_LEVEL_ + category)
                    .toArray(String[]::new);

            assertArrayEquals(expected, (String[]) defaultOf("eclipselink_loggers"));
        }

        @Test
        @DisplayName("no default logger entry is blank, so none is filtered out by the lifecycle")
        void defaultLoggerEntriesAreAllNonBlank() throws Exception {
            String[] loggers = (String[]) defaultOf("eclipselink_loggers");
            assertEquals(15, loggers.length);
            for (String logger : loggers) {
                assertNotNull(logger);
                assertTrue(logger.startsWith(PersistenceUnitProperties.CATEGORY_LOGGING_LEVEL_), logger);
                assertTrue(logger.length() > PersistenceUnitProperties.CATEGORY_LOGGING_LEVEL_.length(), logger);
            }
        }

        @ParameterizedTest(name = "the default {0} survives the enum the lifecycle parses it with")
        @ValueSource(strings = {"validation_mode", "shared_cache_mode", "persistence_unit_transaction_type"})
        void defaultsAreParsableByTheEnumsTheLifecycleUses(String member) throws Exception {
            String value = (String) defaultOf(member);
            assertNotNull(value);
            if ("validation_mode".equals(member)) {
                assertSame(ValidationMode.NONE, ValidationMode.valueOf(value));
            } else if ("shared_cache_mode".equals(member)) {
                assertSame(jakarta.persistence.SharedCacheMode.ENABLE_SELECTIVE,
                        jakarta.persistence.SharedCacheMode.valueOf(value));
            } else {
                assertSame(jakarta.persistence.PersistenceUnitTransactionType.RESOURCE_LOCAL,
                        jakarta.persistence.PersistenceUnitTransactionType.valueOf(value));
            }
        }

        @Test
        @DisplayName("the default logging level is the EclipseLink 'FINE' category name")
        void defaultLoggingLevelIsAnEclipseLinkLevel() throws Exception {
            // note: SessionLog.FINE is the numeric level (3); the metatype default is its name
            assertEquals("FINE", defaultOf("logging_level"));
            assertEquals(EntityManagerFactoryConfig.FINE, defaultOf("logging_level"));
        }
    }

    @Nested
    @DisplayName("declared constants")
    class Constants {

        @ParameterizedTest(name = "{0} == \"{1}\"")
        @CsvSource({
                "OFF, OFF",
                "SEVERE, SEVERE",
                "WARNING, WARNING",
                "INFO, INFO",
                "CONFIG, CONFIG",
                "FINE, FINE",
                "FINER, FINER",
                "FINEST, FINEST",
                "ALL, ALL"
        })
        @DisplayName("the EclipseLink logging level constants are their own names")
        void loggingLevelConstants(String field, String expected) throws Exception {
            assertEquals(expected, EntityManagerFactoryConfig.class.getDeclaredField(field).get(null));
        }

        @Test
        @DisplayName("the transaction type constant is RESOURCE_LOCAL, the only supported one")
        void transactionTypeConstant() {
            assertEquals("RESOURCE_LOCAL", EntityManagerFactoryConfig.JPA_TRANSACTION_TYPE);
        }

        @ParameterizedTest(name = "{0} is a public static final String")
        @ValueSource(strings = {"OFF", "SEVERE", "WARNING", "INFO", "CONFIG", "FINE", "FINER", "FINEST", "ALL",
                "JPA_TRANSACTION_TYPE"})
        void constantsArePublicStaticFinalStrings(String field) throws Exception {
            java.lang.reflect.Field f = EntityManagerFactoryConfig.class.getDeclaredField(field);
            assertEquals(String.class, f.getType());
            assertTrue(java.lang.reflect.Modifier.isPublic(f.getModifiers())
                    && java.lang.reflect.Modifier.isStatic(f.getModifiers())
                    && java.lang.reflect.Modifier.isFinal(f.getModifiers()));
        }
    }
}
