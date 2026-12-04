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

package com.adeptj.modules.commons.logging.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.event.Level;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link LoggerConfigFactory}, the factory configuration administrators use to give
 * loggers a level.
 *
 * <p>The DS and metatype annotations themselves have {@code CLASS} retention - bnd turns them into the
 * OCD XML at build time and runtime reflection cannot see them. What reflection does see are the
 * annotation member <em>default values</em>: those are the values a configuration created in the
 * WebConsole starts out with, and the keys administrators end up typing.</p>
 */
@DisplayName("LoggerConfigFactory")
class LoggerConfigFactoryTest {

    private static final String EXPECTED_PID = "com.adeptj.modules.commons.logging.LoggerConfig.factory";

    private static final String LOCALIZATION_RESOURCE = "OSGI-INF/l10n/metatype.properties";

    private static Method attribute(String name) throws NoSuchMethodException {
        return LoggerConfigFactory.LoggerConfig.class.getDeclaredMethod(name);
    }

    /**
     * The OSGi metatype convention: the attribute id is the member name with underscores turned into
     * dots.
     */
    private static String attributeId(String memberName) {
        return memberName.replace('_', '.');
    }

    private static Properties localization() {
        Properties properties = new Properties();
        try (InputStream in = LoggerConfigFactoryTest.class.getClassLoader()
                .getResourceAsStream(LOCALIZATION_RESOURCE)) {
            assertNotNull(in, LOCALIZATION_RESOURCE + " must be on the classpath, the OCD refers to it");
            properties.load(in);
        } catch (IOException e) {
            throw new AssertionError("could not read " + LOCALIZATION_RESOURCE, e);
        }
        return properties;
    }

    @Nested
    @DisplayName("the factory component")
    class FactoryComponent {

        @Test
        @DisplayName("the factory PID is what ConfigAdmin and the WebConsole show")
        void declaresTheFactoryPid() {
            assertEquals(EXPECTED_PID, LoggerConfigFactory.PID);
        }

        @Test
        @DisplayName("the PID is a well formed, space free reverse domain identifier")
        void pidIsWellFormed() {
            assertTrue(LoggerConfigFactory.PID.startsWith("com.adeptj.modules.commons.logging."));
            assertFalse(LoggerConfigFactory.PID.contains(" "));
            assertTrue(LoggerConfigFactory.PID.endsWith(".factory"), "it is a factory pid");
        }

        @Test
        @DisplayName("is a publicly instantiable class with no state and no behaviour")
        void isAnEmptyHolder() throws Exception {
            var fields = LoggerConfigFactory.class.getDeclaredFields();
            assertEquals(1, fields.length);
            assertEquals("PID", fields[0].getName());
            assertTrue(Modifier.isStatic(fields[0].getModifiers()));
            assertTrue(Modifier.isFinal(fields[0].getModifiers()));
            assertEquals(0, LoggerConfigFactory.class.getDeclaredMethods().length);

            var constructor = LoggerConfigFactory.class.getDeclaredConstructor();
            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertInstanceOf(LoggerConfigFactory.class, assertDoesNotThrow(() -> constructor.newInstance()));
        }

        @Test
        @DisplayName("the PID is package private, other bundles address the factory by its published name")
        void pidIsNotPublicApi() {
            var pid = LoggerConfigFactory.class.getDeclaredFields()[0];
            assertFalse(Modifier.isPublic(pid.getModifiers()));
            assertFalse(Modifier.isPrivate(pid.getModifiers()));
            assertTrue(Modifier.isStatic(pid.getModifiers()));
        }

        @Test
        @DisplayName("the configuration type is a public nested annotation")
        void configurationIsAnAnnotation() {
            Class<?> ocd = LoggerConfigFactory.LoggerConfig.class;
            assertTrue(ocd.isAnnotation());
            assertTrue(ocd.isInterface());
            assertTrue(Modifier.isPublic(ocd.getModifiers()));
            assertTrue(Modifier.isStatic(ocd.getModifiers()), "nested in the factory class");
        }
    }

    @Nested
    @DisplayName("the LoggerConfig attributes")
    class LoggerConfigAttributes {

        @Test
        @DisplayName("declares the logger names, the logger level and the WebConsole name hint")
        void declaresThreeAttributes() {
            assertArrayEquals(
                    new String[]{"logger_level", "logger_names", "webconsole_configurationFactory_nameHint"},
                    Arrays.stream(LoggerConfigFactory.LoggerConfig.class.getDeclaredMethods())
                            .map(Method::getName)
                            .sorted()
                            .toArray(String[]::new));
        }

        @Test
        @DisplayName("logger.names is a multi valued String attribute")
        void loggerNamesIsAStringArray() throws Exception {
            assertEquals(String[].class, attribute("logger_names").getReturnType());
            assertNull(attribute("logger_names").getDefaultValue(),
                    "an administrator has to say which loggers the configuration is for");
        }

        @Test
        @DisplayName("logger.level is a single String defaulting to INFO")
        void loggerLevelDefaultsToInfo() throws Exception {
            assertEquals(String.class, attribute("logger_level").getReturnType());
            assertEquals("INFO", attribute("logger_level").getDefaultValue());
        }

        @Test
        @DisplayName("the name hint interpolates both attributes so the WebConsole list stays readable")
        void declaresTheNameHint() throws Exception {
            assertEquals("Logger ({logger.names}: {logger.level})",
                    attribute("webconsole_configurationFactory_nameHint").getDefaultValue());
        }

        @Test
        @DisplayName("attribute ids are dot separated and free of underscores")
        void attributeIdsFollowTheConvention() {
            for (Method attribute : LoggerConfigFactory.LoggerConfig.class.getDeclaredMethods()) {
                String id = attributeId(attribute.getName());
                assertFalse(id.contains("_"), attribute.getName() + " -> " + id);
                assertTrue(id.startsWith("logger.") || id.startsWith("webconsole."), id);
            }
            assertEquals("logger.names", attributeId("logger_names"));
            assertEquals("logger.level", attributeId("logger_level"));
        }

        @Test
        @DisplayName("the interpolated ids of the name hint are the real attribute ids")
        void nameHintRefersToRealAttributes() throws Exception {
            String hint = (String) attribute("webconsole_configurationFactory_nameHint").getDefaultValue();
            assertTrue(hint.contains("{" + attributeId("logger_names") + "}"), hint);
            assertTrue(hint.contains("{" + attributeId("logger_level") + "}"), hint);
        }
    }

    @Nested
    @DisplayName("the logger level")
    class LoggerLevel {

        @Test
        @DisplayName("the default is a level SLF4J knows")
        void defaultIsAnSlf4jLevel() throws Exception {
            assertEquals(Level.INFO, Level.valueOf(attribute("logger_level").getDefaultValue().toString()));
        }

        @ParameterizedTest(name = "[{index}] {0} is offered to administrators and understood by SLF4J")
        @ValueSource(strings = {"ERROR", "WARN", "INFO", "DEBUG", "TRACE"})
        @DisplayName("every level the configuration offers really exists")
        void everyOfferedLevelIsValid(String level) {
            assertNotNull(Level.valueOf(level));
        }

        @Test
        @DisplayName("SLF4J offers exactly the five levels the configuration lists")
        void offeredLevelsAreAllSlf4jLevels() {
            assertArrayEquals(new String[]{"ERROR", "WARN", "INFO", "DEBUG", "TRACE"},
                    Arrays.stream(Level.values()).map(Enum::name).toArray(String[]::new));
        }

        @Test
        @DisplayName("a level typed in lower case is not an SLF4J level, so configurations must be exact")
        void levelsAreCaseSensitive() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> Level.valueOf("info"));
            assertTrue(thrown.getMessage().contains("Level.info"), thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("the WebConsole texts")
    class Localization {

        @Test
        @DisplayName("the OCD localization resource of the module is packaged")
        void localizationResourceIsPresent() {
            assertNotNull(LoggerConfigFactoryTest.class.getClassLoader().getResource(LOCALIZATION_RESOURCE));
        }

        @Test
        @DisplayName("it explains what the logger names attribute means")
        void explainsTheLoggerNamesAttribute() {
            String description = localization().getProperty("logger.names.desc");
            assertNotNull(description, "the OCD looks up %logger.names.desc");
            assertTrue(description.toLowerCase().contains("logger name"), description);
        }

        @Test
        @DisplayName("it documents that a logger name also covers its children")
        void explainsTheHierarchyRule() {
            assertTrue(localization().getProperty("logger.names.desc").contains("child"),
                    "the text has to tell administrators about child categories");
        }

        @Test
        @DisplayName("every key it defines is used by the configuration, so nothing rots")
        void definesNoUnusedKeys() {
            assertEquals(1, localization().size(), localization().toString());
        }
    }
}
