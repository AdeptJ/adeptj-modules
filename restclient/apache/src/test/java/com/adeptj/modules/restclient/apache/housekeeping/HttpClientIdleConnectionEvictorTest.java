/*
###############################################################################
#                                                                             #
#    Copyright 2016-2024, AdeptJ (http://www.adeptj.com)                      #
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

package com.adeptj.modules.restclient.apache.housekeeping;

import org.apache.http.conn.HttpClientConnectionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Tests for {@link HttpClientIdleConnectionEvictor}.
 *
 * <p>The evictor is a plain {@link Runnable}; the connection manager is mocked, so no connection pool
 * and no socket are involved and nothing sleeps.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("HttpClientIdleConnectionEvictor")
class HttpClientIdleConnectionEvictorTest {

    @Mock
    private HttpClientConnectionManager connectionManager;

    @Nested
    @DisplayName("#run")
    class Run {

        @Test
        @DisplayName("the configured idle timeout in seconds is handed to the connection manager")
        void closesIdleConnections() {
            new HttpClientIdleConnectionEvictor(45, connectionManager).run();
            verify(connectionManager).closeIdleConnections(45L, TimeUnit.SECONDS);
        }

        @ParameterizedTest(name = "idleTimeout {0}")
        @ValueSource(ints = {0, 1, 60, 86_400, -1})
        @DisplayName("whatever the timeout is, it is passed through unchanged")
        void passesTheTimeoutThrough(int idleTimeout) {
            new HttpClientIdleConnectionEvictor(idleTimeout, connectionManager).run();
            verify(connectionManager).closeIdleConnections(idleTimeout, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("every run closes the connections again")
        void everyRunEvicts() {
            HttpClientIdleConnectionEvictor evictor =
                    new HttpClientIdleConnectionEvictor(10, connectionManager);
            evictor.run();
            evictor.run();
            evictor.run();
            verify(connectionManager, times(3)).closeIdleConnections(10L, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("nothing else is asked of the connection manager")
        void nothingElseIsAsked() {
            new HttpClientIdleConnectionEvictor(10, connectionManager).run();
            verify(connectionManager).closeIdleConnections(10L, TimeUnit.SECONDS);
            verifyNoMoreInteractions(connectionManager);
        }

        @Test
        @DisplayName("a connection manager that throws lets the failure escape to the scheduler")
        void managerFailureEscapesToTheCaller() {
            HttpClientIdleConnectionEvictor evictor =
                    new HttpClientIdleConnectionEvictor(10, connectionManager);
            doThrow(new IllegalStateException("pool gone")).when(connectionManager)
                    .closeIdleConnections(anyLong(), eq(TimeUnit.SECONDS));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, evictor::run);
        }

        @Test
        @DisplayName("a null connection manager makes the run a silent no-op")
        void nullConnectionManager() {
            HttpClientIdleConnectionEvictor evictor = new HttpClientIdleConnectionEvictor(10, null);
            assertDoesNotThrow(evictor::run);
            verifyNoInteractions(connectionManager);
        }
    }

    @Nested
    @DisplayName("#unsetConnectionManager")
    class UnsetConnectionManager {

        @Test
        @DisplayName("after unsetting, a run does nothing at all")
        void stopsEvicting() {
            HttpClientIdleConnectionEvictor evictor =
                    new HttpClientIdleConnectionEvictor(10, connectionManager);
            evictor.run();
            evictor.unsetConnectionManager();
            evictor.run();
            verify(connectionManager, times(1)).closeIdleConnections(10L, TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("unsetting twice is harmless")
        void unsetIsIdempotent() {
            HttpClientIdleConnectionEvictor evictor =
                    new HttpClientIdleConnectionEvictor(10, connectionManager);
            evictor.unsetConnectionManager();
            assertDoesNotThrow(evictor::unsetConnectionManager);
            evictor.run();
            verifyNoInteractions(connectionManager);
        }

        @Test
        @DisplayName("unsetting does not close the connection manager itself")
        void doesNotCloseTheManager() {
            HttpClientConnectionManager manager = mock(HttpClientConnectionManager.class);
            HttpClientIdleConnectionEvictor evictor = new HttpClientIdleConnectionEvictor(5, manager);
            evictor.unsetConnectionManager();
            verifyNoInteractions(manager);
        }

        @Test
        @DisplayName("each evictor only knows its own connection manager")
        void managersArePerInstance() {
            HttpClientConnectionManager other = mock(HttpClientConnectionManager.class);
            new HttpClientIdleConnectionEvictor(7, connectionManager).run();
            new HttpClientIdleConnectionEvictor(7, other).run();
            verify(connectionManager).closeIdleConnections(7L, TimeUnit.SECONDS);
            verify(other).closeIdleConnections(7L, TimeUnit.SECONDS);
        }
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("it is a Runnable, which is what a TaskScheduler needs")
        void isRunnable() {
            assertInstanceOf(Runnable.class, new HttpClientIdleConnectionEvictor(1, null));
        }
    }
}
