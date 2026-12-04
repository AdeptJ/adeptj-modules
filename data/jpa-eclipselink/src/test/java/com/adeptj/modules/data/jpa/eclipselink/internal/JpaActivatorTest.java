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

import org.eclipse.persistence.logging.AbstractSessionLog;
import org.eclipse.persistence.logging.DefaultSessionLog;
import org.eclipse.persistence.logging.SessionLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.framework.BundleContext;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests for {@link JpaActivator}.
 *
 * <p>No OSGi framework is started: {@link BundleContext} is mocked. The interesting behaviour is the
 * static-EclipseLink-state cleanup, which is asserted by reading the private static
 * {@code AbstractSessionLog.defaultLog} field directly. The original field value is captured before
 * every test and restored afterwards so the global EclipseLink logging state does not leak into other
 * tests in this module.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JpaActivator")
class JpaActivatorTest {

    private static final String DEFAULT_LOG_FIELD = "defaultLog";

    @Mock
    private BundleContext bundleContext;

    /**
     * The EclipseLink session log as it was before the test ran.
     */
    private SessionLog originalLog;

    @BeforeEach
    void captureStaticState() throws Exception {
        this.originalLog = (SessionLog) defaultLogField().get(null);
    }

    @AfterEach
    void restoreStaticState() throws Exception {
        defaultLogField().set(null, this.originalLog);
    }

    @Nested
    @DisplayName("#start(BundleContext)")
    class Start {

        @Test
        @DisplayName("start is intentionally a no-op")
        void doesNothing() {
            assertDoesNotThrow(() -> new JpaActivator().start(bundleContext));
            verifyNoInteractions(bundleContext);
        }

        @Test
        @DisplayName("start does not touch the EclipseLink session log")
        void leavesTheSessionLogAlone() throws Exception {
            defaultLogField().set(null, new DefaultSessionLog());

            new JpaActivator().start(bundleContext);

            assertNotNull(defaultLogField().get(null));
        }

        @Test
        @DisplayName("a null BundleContext is tolerated because it is never dereferenced")
        void toleratesNullContext() {
            assertDoesNotThrow(() -> new JpaActivator().start(null));
        }
    }

    @Nested
    @DisplayName("#stop(BundleContext)")
    class Stop {

        @Test
        void unsetsTheEclipseLinkSessionLog() throws Exception {
            defaultLogField().set(null, new DefaultSessionLog());
            assertNotNull(defaultLogField().get(null));

            new JpaActivator().stop(bundleContext);

            assertNull(defaultLogField().get(null));
        }

        @Test
        @DisplayName("the OSGi context is never dereferenced")
        void doesNotTouchTheContext() {
            new JpaActivator().stop(bundleContext);
            verifyNoInteractions(bundleContext);
        }

        @Test
        @DisplayName("stop is safe when the log was already unset")
        void isSafeWhenAlreadyUnset() throws Exception {
            defaultLogField().set(null, null);

            assertDoesNotThrow(() -> new JpaActivator().stop(bundleContext));

            assertNull(defaultLogField().get(null));
        }

        @Test
        void toleratesNullContext() throws Exception {
            defaultLogField().set(null, new DefaultSessionLog());

            assertDoesNotThrow(() -> new JpaActivator().stop(null));

            assertNull(defaultLogField().get(null));
        }

        @Test
        @DisplayName("stop is idempotent")
        void isIdempotent() throws Exception {
            defaultLogField().set(null, new DefaultSessionLog());
            JpaActivator activator = new JpaActivator();

            activator.stop(bundleContext);
            activator.stop(bundleContext);

            assertNull(defaultLogField().get(null));
        }
    }

    @Nested
    @DisplayName("#unsetEclipseLinkSessionLog()")
    class UnsetEclipseLinkSessionLog {

        @Test
        @DisplayName("a SessionLog held in the static field is nulled out")
        void nullsOutAnInstalledLog() throws Exception {
            defaultLogField().set(null, new DefaultSessionLog());

            JpaActivator.unsetEclipseLinkSessionLog();

            assertNull(defaultLogField().get(null));
        }

        @ParameterizedTest(name = "logger={0}")
        @ValueSource(classes = {DefaultSessionLog.class, CustomSessionLog.class})
        @DisplayName("any SessionLog implementation is removed, not just the default one")
        void removesAnySessionLogImplementation(Class<? extends SessionLog> type) throws Exception {
            defaultLogField().set(null, type.getDeclaredConstructor().newInstance());

            JpaActivator.unsetEclipseLinkSessionLog();

            assertNull(defaultLogField().get(null));
        }

        @Test
        @DisplayName("when the field is empty nothing happens and nothing is thrown")
        void leavesAnEmptyFieldAlone() throws Exception {
            defaultLogField().set(null, null);

            assertDoesNotThrow(JpaActivator::unsetEclipseLinkSessionLog);

            assertNull(defaultLogField().get(null));
        }

        @Test
        @DisplayName("the field's declared type makes the instanceof guard purely defensive")
        void theFieldCannotHoldANonSessionLog() throws Exception {
            // AbstractSessionLog#defaultLog is statically typed SessionLog, so a non-SessionLog value
            // can never reach the guard; attempting it is rejected by reflection itself.
            Field field = defaultLogField();
            assertEquals(SessionLog.class, field.getType());
            assertThrows(IllegalArgumentException.class, () -> field.set(null, "not-a-session-log"));
        }

        @Test
        @DisplayName("EclipseLink re-creates a log on demand, so the JVM stays usable afterwards")
        void loggingStillWorksWithoutTheStaticLog() {
            JpaActivator.unsetEclipseLinkSessionLog();

            assertInstanceOf(SessionLog.class, AbstractSessionLog.getLog());
        }

        @Test
        @DisplayName("repeated calls are harmless")
        void repeatedCallsAreHarmless() throws Exception {
            for (int i = 0; i < 5; i++) {
                assertDoesNotThrow(JpaActivator::unsetEclipseLinkSessionLog);
            }
            assertNull(defaultLogField().get(null));
        }
    }

    @Nested
    @DisplayName("the reflective contract with EclipseLink")
    class ReflectiveContract {

        @Test
        @DisplayName("EclipseLink still exposes the 'defaultLog' field the activator depends on")
        void defaultLogFieldExists() {
            Field field = defaultLogFieldOrNull();
            assertNotNull(field, "EclipseLink renamed or removed AbstractSessionLog#defaultLog");
            assertEquals("defaultLog", field.getName());
            assertEquals(SessionLog.class, field.getType());
        }

        @Test
        @DisplayName("the field is static, protected and non-final, which is what makes the reflective reset possible")
        void defaultLogFieldIsStaticAndNonFinal() {
            Field field = defaultLogField();
            int modifiers = field.getModifiers();
            assertTrue(java.lang.reflect.Modifier.isStatic(modifiers));
            assertTrue(java.lang.reflect.Modifier.isProtected(modifiers));
            assertFalse(java.lang.reflect.Modifier.isFinal(modifiers),
                    "a final defaultLog would make the activator's reflective reset impossible");
        }

        @Test
        @DisplayName("the activator is a BundleActivator, which is what the bnd header points at")
        void implementsBundleActivator() {
            assertInstanceOf(org.osgi.framework.BundleActivator.class, new JpaActivator());
        }
    }

    /**
     * EclipseLink 5 keeps the process wide session log in this protected static field and offers no
     * public way to clear it, which is exactly the situation {@link JpaActivator} works around.
     */
    private static Field defaultLogField() {
        Field field = defaultLogFieldOrNull();
        assertNotNull(field, "AbstractSessionLog#" + DEFAULT_LOG_FIELD + " is unavailable");
        field.setAccessible(true);
        return field;
    }

    private static Field defaultLogFieldOrNull() {
        try {
            return AbstractSessionLog.class.getDeclaredField(DEFAULT_LOG_FIELD);
        } catch (NoSuchFieldException e) {
            return null;
        }
    }

    /**
     * A minimal third-party {@link SessionLog} so the tests can prove the reset is not
     * {@code DefaultSessionLog} specific. It mirrors what the
     * {@code adeptj-modules-data-jpa-eclipselink-extension} fragment installs at runtime.
     */
    public static class CustomSessionLog extends DefaultSessionLog {
        public CustomSessionLog() {
            super();
        }
    }
}
