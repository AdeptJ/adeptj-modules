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

import com.adeptj.modules.commons.logging.support.StubLogEntry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.osgi.service.log.LogEntry;
import org.osgi.service.log.LogLevel;
import org.osgi.service.log.LogListener;
import org.osgi.service.log.LogReaderService;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link LogListenerManager}, the immediate component that puts a {@link LogEntryConsumer}
 * on the framework's {@link LogReaderService} for as long as it is active.
 *
 * <p>The DS annotations of the class have {@code CLASS} retention, so they are read by bnd from the
 * class file and are invisible here; what can be tested is what the component does to the service it
 * is wired to.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LogListenerManager")
class LogListenerManagerTest {

    @Mock
    private LogReaderService logReaderService;

    @Nested
    @DisplayName("on activation")
    class OnActivate {

        @Test
        @DisplayName("registers a LogEntryConsumer with the reader service")
        void registersAConsumer() {
            new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            ArgumentCaptor<LogListener> registered = ArgumentCaptor.forClass(LogListener.class);
            verify(LogListenerManagerTest.this.logReaderService).addLogListener(registered.capture());
            assertInstanceOf(LogEntryConsumer.class, registered.getValue());
        }

        @Test
        @DisplayName("registers exactly once and does nothing else with the service")
        void registersExactlyOnce() {
            new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            verify(LogListenerManagerTest.this.logReaderService, times(1))
                    .addLogListener(any(LogListener.class));
            verify(LogListenerManagerTest.this.logReaderService, never()).removeLogListener(any());
            verify(LogListenerManagerTest.this.logReaderService, never()).getLog();
        }

        @Test
        @DisplayName("each component instance registers a listener of its own")
        void listenersArePerComponentInstance() {
            new LogListenerManager(LogListenerManagerTest.this.logReaderService);
            new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            ArgumentCaptor<LogListener> registered = ArgumentCaptor.forClass(LogListener.class);
            verify(LogListenerManagerTest.this.logReaderService, times(2)).addLogListener(registered.capture());
            assertEquals(2, registered.getAllValues().size());
            assertNotSame(registered.getAllValues().get(0), registered.getAllValues().get(1));
        }

        @Test
        @DisplayName("a reader service that refuses the listener fails activation, the component does not catch it")
        void activationFailuresPropagate() {
            doThrow(new IllegalStateException("no reader service"))
                    .when(LogListenerManagerTest.this.logReaderService).addLogListener(any(LogListener.class));

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> new LogListenerManager(LogListenerManagerTest.this.logReaderService));
            assertEquals("no reader service", thrown.getMessage());
        }

        @Test
        @DisplayName("the past is not replayed, only new entries will reach the consumer")
        void doesNotReplayExistingEntries() {
            new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            verify(LogListenerManagerTest.this.logReaderService, never()).getLog();
        }
    }

    @Nested
    @DisplayName("#stop() on deactivation")
    class OnStop {

        @Test
        @DisplayName("removes the very listener that activation registered")
        void removesTheRegisteredListener() {
            LogListenerManager manager = new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            manager.stop();

            ArgumentCaptor<LogListener> added = ArgumentCaptor.forClass(LogListener.class);
            ArgumentCaptor<LogListener> removed = ArgumentCaptor.forClass(LogListener.class);
            verify(LogListenerManagerTest.this.logReaderService).addLogListener(added.capture());
            verify(LogListenerManagerTest.this.logReaderService).removeLogListener(removed.capture());
            assertSame(added.getValue(), removed.getValue(),
                    "any other instance would leave the registered listener behind for ever");
        }

        @Test
        @DisplayName("deactivation only removes, it never registers again")
        void removesOnly() {
            LogListenerManager manager = new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            manager.stop();

            verify(LogListenerManagerTest.this.logReaderService, times(1))
                    .removeLogListener(any(LogListener.class));
            verify(LogListenerManagerTest.this.logReaderService, times(1))
                    .addLogListener(any(LogListener.class));
        }

        @Test
        @DisplayName("deactivating twice asks for removal twice, there is no guard against it")
        void isNotIdempotent() {
            LogListenerManager manager = new LogListenerManager(LogListenerManagerTest.this.logReaderService);

            manager.stop();
            manager.stop();

            verify(LogListenerManagerTest.this.logReaderService, times(2))
                    .removeLogListener(any(LogListener.class));
        }

        @Test
        @DisplayName("after deactivation nothing more is asked of the reader service")
        void leavesTheServiceAlone() {
            new LogListenerManager(LogListenerManagerTest.this.logReaderService).stop();

            verify(LogListenerManagerTest.this.logReaderService, never()).getLog();
        }
    }

    @Nested
    @DisplayName("contract")
    class Contract {

        @Test
        @DisplayName("is a public class with a public constructor taking the referenced service")
        void isInstantiableByDs() throws Exception {
            Constructor<LogListenerManager> constructor =
                    LogListenerManager.class.getDeclaredConstructor(LogReaderService.class);
            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertTrue(Modifier.isPublic(LogListenerManager.class.getModifiers()));
        }

        @Test
        @DisplayName("stop is protected, a deactivate callback and not part of any contract")
        void stopIsProtected() throws Exception {
            Method stop = LogListenerManager.class.getDeclaredMethod("stop");
            assertTrue(Modifier.isProtected(stop.getModifiers()));
            assertEquals(0, stop.getParameterCount());
        }

        @Test
        @DisplayName("keeps the reader service and the listener as private final state")
        void keepsItsCollaborators() {
            Field[] fields = LogListenerManager.class.getDeclaredFields();
            assertEquals(2, fields.length);
            for (Field field : fields) {
                assertTrue(Modifier.isPrivate(field.getModifiers()), field.getName());
                assertTrue(Modifier.isFinal(field.getModifiers()), field.getName());
            }
            assertEquals(java.util.Set.of("org.osgi.service.log.LogReaderService", "org.osgi.service.log.LogListener"),
                    Arrays.stream(fields).map(field -> field.getType().getName())
                            .collect(java.util.stream.Collectors.toSet()));
        }

        @Test
        @DisplayName("adds no methods beyond the deactivate callback")
        void hasNoOtherMethods() {
            assertEquals(1, Arrays.stream(LogListenerManager.class.getDeclaredMethods())
                    .filter(method -> !method.isSynthetic()).count());
        }

        @Test
        @DisplayName("a framework LogEntry carries the level, message and exception the consumer reads")
        void entryContractIsWhatTheConsumerReads() {
            StubLogEntry entry = new StubLogEntry(LogLevel.WARN, "careful", null, "entry");

            assertEquals(LogLevel.WARN, entry.getLogLevel());
            assertEquals("careful", entry.getMessage());
            assertEquals(1, entry.timesCalled("getLogLevel"));
        }
    }
}
