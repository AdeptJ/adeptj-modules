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

package com.adeptj.modules.commons.logging;

import com.adeptj.modules.commons.logging.support.RecordingLogger;
import com.adeptj.modules.commons.logging.support.RecordingLoggerFactory;
import com.adeptj.modules.commons.logging.support.StubLogEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.service.log.LogEntry;
import org.osgi.service.log.LogLevel;
import org.osgi.service.log.LogListener;
import org.slf4j.event.Level;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link LogEntryConsumer}, the {@link LogListener} that forwards framework log entries to
 * SLF4J.
 *
 * <p>The tests run against a recording SLF4J backend (see
 * {@link com.adeptj.modules.commons.logging.support.RecordingServiceProvider}), so every assertion is
 * about what the consumer actually asked the logging framework to do: which level, which message and
 * which exception.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LogEntryConsumer")
class LogEntryConsumerTest {

    /**
     * The fixed logger name the consumer writes to, not its own class name.
     */
    private static final String LOGGER_NAME = "com.adeptj.modules.commons.logging.OsgiToSlf4jLogger";

    private final LogEntryConsumer consumer = new LogEntryConsumer();

    @Mock
    private LogEntry entry;

    private RecordingLogger logger;

    @BeforeEach
    void selectRecordingLogger() {
        logger = RecordingLoggerFactory.forName(LOGGER_NAME);
        logger.reset();
    }

    private RecordingLogger.Event onlyEvent() {
        assertEquals(1, logger.events().size(), () -> "recordings: " + logger.events());
        return logger.events().get(0);
    }

    @Nested
    @DisplayName("#logged(LogEntry)")
    class Logged {

        @Test
        @DisplayName("an ERROR entry is logged with its message and its exception")
        void errorKeepsException() {
            RuntimeException boom = new IllegalStateException("Could not start bundle");
            when(entry.getLogLevel()).thenReturn(LogLevel.ERROR);
            when(entry.getMessage()).thenReturn("Could not start bundle");
            when(entry.getException()).thenReturn(boom);

            consumer.logged(entry);

            RecordingLogger.Event event = onlyEvent();
            assertEquals(Level.ERROR, event.level());
            assertEquals("Could not start bundle", event.message());
            assertSame(boom, event.throwable());
            assertNull(event.marker());
            assertTrue(event.arguments().isEmpty(), "the message is passed as it is, nothing to format");
        }

        @Test
        @DisplayName("an ERROR entry without an exception still logs the message")
        void errorWithoutException() {
            when(entry.getLogLevel()).thenReturn(LogLevel.ERROR);
            when(entry.getMessage()).thenReturn("Something went wrong");

            consumer.logged(entry);

            RecordingLogger.Event event = onlyEvent();
            assertEquals(Level.ERROR, event.level());
            assertEquals("Something went wrong", event.message());
            assertNull(event.throwable());
            verify(entry).getException();
        }

        @Test
        @DisplayName("an ERROR entry with a null message is logged anyway")
        void errorWithNullMessage() {
            when(entry.getLogLevel()).thenReturn(LogLevel.ERROR);
            when(entry.getMessage()).thenReturn(null);

            consumer.logged(entry);

            RecordingLogger.Event event = onlyEvent();
            assertEquals(Level.ERROR, event.level());
            assertNull(event.message());
        }

        @Test
        @DisplayName("a WARN entry is logged as a warning and its exception is dropped")
        void warnDropsException() {
            when(entry.getLogLevel()).thenReturn(LogLevel.WARN);
            when(entry.getMessage()).thenReturn("Bundle is slow");

            consumer.logged(entry);

            RecordingLogger.Event event = onlyEvent();
            assertEquals(Level.WARN, event.level());
            assertEquals("Bundle is slow", event.message());
            assertNull(event.throwable(), "warn(msg) is called without the exception");
            verify(entry, never()).getException();
        }

        @ParameterizedTest(name = "[{index}] a {0} entry is not interesting enough to be logged")
        @EnumSource(value = LogLevel.class, names = {"INFO", "AUDIT", "TRACE"})
        @DisplayName("everything except ERROR, WARN and DEBUG is ignored")
        void otherLevelsAreIgnored(LogLevel level) {
            when(entry.getLogLevel()).thenReturn(level);

            consumer.logged(entry);

            assertTrue(logger.events().isEmpty(), () -> "recordings: " + logger.events());
            verify(entry, never()).getMessage();
            verify(entry, never()).getException();
        }

        @Test
        @DisplayName("a DEBUG entry is dropped while the framework keeps DEBUG off")
        void debugStaysSilentAboveDebugThreshold() {
            StubLogEntry debugEntry = new StubLogEntry(LogLevel.DEBUG, "resolving bundles", null,
                    "LogEntry[DEBUG] resolving bundles");

            consumer.logged(debugEntry);

            assertTrue(logger.events().isEmpty(), () -> "recordings: " + logger.events());
            assertEquals(1, debugEntry.timesCalled("getLogLevel"));
            assertEquals(0, debugEntry.timesCalled("toString"),
                    "the isDebugEnabled guard means the entry is not even rendered");
        }

        @Test
        @DisplayName("a DEBUG entry logs the whole entry, not just its message")
        void debugLogsTheEntryItself() {
            logger.setThreshold(Level.DEBUG);
            StubLogEntry debugEntry = new StubLogEntry(LogLevel.DEBUG, "resolving bundles", null,
                    "LogEntry[DEBUG] resolving bundles from bundle 12");

            consumer.logged(debugEntry);

            RecordingLogger.Event event = onlyEvent();
            assertEquals(Level.DEBUG, event.level());
            assertEquals("LogEntry[DEBUG] resolving bundles from bundle 12", event.message());
            assertEquals(0, debugEntry.timesCalled("getMessage"), "toString() is logged, getMessage() is not");
            assertEquals(1, debugEntry.timesCalled("toString"));
        }

        @Test
        @DisplayName("an entry whose level is unknown to the framework fails the listener")
        void nullLevelIsNotTolerated() {
            when(entry.getLogLevel()).thenReturn(null);

            assertThrows(NullPointerException.class, () -> consumer.logged(entry));
            assertTrue(logger.events().isEmpty());
        }

        @Test
        @DisplayName("a null entry is rejected with a NullPointerException")
        void nullEntryIsRejected() {
            assertThrows(NullPointerException.class, () -> consumer.logged(null));
            assertTrue(logger.events().isEmpty());
        }

        @Test
        @DisplayName("entries are logged in the order they arrive, the consumer keeps no state")
        void keepsNoState() {
            logger.setThreshold(Level.DEBUG);
            StubLogEntry error = new StubLogEntry(LogLevel.ERROR, "boom", new RuntimeException("boom"), "e");
            StubLogEntry debug = new StubLogEntry(LogLevel.DEBUG, "detail", null, "d");
            StubLogEntry warn = new StubLogEntry(LogLevel.WARN, "careful", null, "w");

            consumer.logged(warn);
            consumer.logged(error);
            consumer.logged(debug);

            assertEquals(List.of(Level.WARN, Level.ERROR, Level.DEBUG),
                    logger.events().stream().map(RecordingLogger.Event::level).toList());
        }

        @Test
        @DisplayName("a second entry at the same level is logged again")
        void repeatedEntriesAreNotDeduplicated() {
            when(entry.getLogLevel()).thenReturn(LogLevel.WARN);
            when(entry.getMessage()).thenReturn("careful");

            consumer.logged(entry);
            consumer.logged(entry);

            assertEquals(2, logger.events().size());
        }
    }

    @Nested
    @DisplayName("the logger it writes to")
    class TargetLogger {

        @Test
        @DisplayName("is the dedicated OsgiToSlf4jLogger, so framework logs stay recognisable")
        void usesTheFixedLoggerName() {
            when(entry.getLogLevel()).thenReturn(LogLevel.ERROR);
            when(entry.getMessage()).thenReturn("boom");

            consumer.logged(entry);

            assertTrue(RecordingLoggerFactory.loggerNames().contains(LOGGER_NAME),
                    RecordingLoggerFactory.loggerNames().toString());
        }

        @Test
        @DisplayName("is not named after the consumer class itself")
        void doesNotUseItsOwnClassName() {
            assertFalse(RecordingLoggerFactory.loggerNames().contains(LogEntryConsumer.class.getName()),
                    "the class deliberately uses a name of its own");
            assertEquals("com.adeptj.modules.commons.logging.OsgiToSlf4jLogger", LOGGER_NAME);
        }

        @Test
        @DisplayName("one consumer instance shares the logger with every other instance")
        void loggerIsShared() {
            when(entry.getLogLevel()).thenReturn(LogLevel.ERROR);
            when(entry.getMessage()).thenReturn("first");
            consumer.logged(entry);

            new LogEntryConsumer().logged(entryWithMessage("second"));

            assertEquals(2, logger.events().size());
            assertEquals(List.of("first", "second"),
                    logger.events().stream().map(RecordingLogger.Event::message).toList());
        }

        private LogEntry entryWithMessage(String message) {
            return new StubLogEntry(LogLevel.ERROR, message, null, message);
        }
    }

    @Nested
    @DisplayName("contract")
    class Contract {

        @Test
        @DisplayName("is an OSGi LogListener, which is how the framework finds it")
        void isALogListener() {
            assertInstanceOf(LogListener.class, consumer);
            assertTrue(Modifier.isPublic(LogEntryConsumer.class.getModifiers()));
        }

        @Test
        @DisplayName("has a public no-arg constructor for LogListenerManager to call")
        void isInstantiable() throws Exception {
            Constructor<LogEntryConsumer> constructor = LogEntryConsumer.class.getDeclaredConstructor();
            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertInstanceOf(LogEntryConsumer.class, constructor.newInstance());
        }

        @Test
        @DisplayName("logged(LogEntry) is public and is the only listener method it adds")
        void declaresTheListenerMethod() throws Exception {
            Method logged = LogEntryConsumer.class.getDeclaredMethod("logged", LogEntry.class);
            assertTrue(Modifier.isPublic(logged.getModifiers()));
            assertEquals(1, Arrays.stream(LogEntryConsumer.class.getDeclaredMethods())
                    .filter(method -> !method.isSynthetic()).count());
        }

        @Test
        @DisplayName("holds no instance state, so one listener can serve the whole framework")
        void isStateless() {
            var fields = LogEntryConsumer.class.getDeclaredFields();
            assertEquals(Set.of("LOGGER_NAME", "LOGGER"),
                    Arrays.stream(fields).map(Field::getName)
                            .collect(Collectors.toSet()));
            for (var field : fields) {
                assertTrue(Modifier.isPrivate(field.getModifiers()), field.getName());
                assertTrue(Modifier.isStatic(field.getModifiers()), field.getName());
                assertTrue(Modifier.isFinal(field.getModifiers()), field.getName());
            }
        }
    }
}
