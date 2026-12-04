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

package com.adeptj.modules.commons.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link Loggers}.
 */
@DisplayName("Loggers")
class LoggersTest {

    /**
     * Captured in the outer class body, so this lookup binds to {@link LoggersTest} itself.
     */
    private static final MethodHandles.Lookup LOOKUP_FROM_OUTER = MethodHandles.lookup();

    @Nested
    @DisplayName("#of(Class)")
    class OfClass {

        @Test
        void namesTheLoggerAfterTheGivenClass() {
            assertEquals(LoggersTest.class.getName(), Loggers.of(LoggersTest.class).getName());
        }

        @Test
        void worksForAnyTypeIncludingInterfaces() {
            assertEquals(Runnable.class.getName(), Loggers.of(Runnable.class).getName());
        }

        @Test
        void returnsTheSameLoggerForTheSameClass() {
            assertSame(Loggers.of(LoggersTest.class), Loggers.of(LoggersTest.class));
        }

        @Test
        void differentClassesGetDifferentLoggers() {
            assertNotEquals(Loggers.of(LoggersTest.class).getName(), Loggers.of(String.class).getName());
        }
    }

    @Nested
    @DisplayName("#of(String)")
    class OfString {

        @ParameterizedTest(name = "logger named {0}")
        @ValueSource(strings = {"com.adeptj.test.Logger", "root", "a.b.c.d"})
        void usesTheGivenNameVerbatim(String name) {
            assertEquals(name, Loggers.of(name).getName());
        }

        @Test
        void returnsTheSameInstanceForTheSameName() {
            assertSame(Loggers.of("shared.name"), Loggers.of("shared.name"));
        }
    }

    @Nested
    @DisplayName("#of(MethodHandles.Lookup)")
    class OfLookup {

        @Test
        @DisplayName("the logger is named after the class the lookup was created in")
        void namesTheLoggerAfterTheLookupClass() {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            Logger logger = Loggers.of(lookup);
            assertEquals(lookup.lookupClass().getName(), logger.getName());
            // MethodHandles.lookup() binds to the enclosing (nested) class of the call site
            assertEquals(OfLookup.class.getName(), logger.getName());
        }

        @Test
        @DisplayName("a lookup taken in the outer class names the outer class")
        void outerClassLookupNamesTheOuterClass() {
            assertEquals(LoggersTest.class.getName(), Loggers.of(LOOKUP_FROM_OUTER).getName());
        }
    }

    @Test
    @DisplayName("a logger obtained from Loggers is usable")
    void returnedLoggerIsUsable() {
        Logger logger = Loggers.of(LoggersTest.class);
        assertNotNull(logger);
        assertInstanceOf(Logger.class, logger);
        logger.info("logging from LoggersTest");
        logger.debug("debug level from LoggersTest");
    }

    @Test
    @DisplayName("all three factory methods agree when they refer to the same class")
    void allThreeMethodsResolveToTheSameLogger() {
        assertSame(Loggers.of(LoggersTest.class), Loggers.of(LoggersTest.class.getName()));
        assertSame(Loggers.of(MethodHandles.lookup()), Loggers.of(LoggersTest.class));
    }
}
