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

import org.eclipse.persistence.sessions.DatabaseLogin;
import org.eclipse.persistence.sessions.Login;
import org.eclipse.persistence.sessions.Session;
import org.eclipse.persistence.sessions.SessionCustomizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link QueryRetryCustomizer}.
 *
 * <p>The customizer is a single-purpose {@link SessionCustomizer}: it casts the session's datasource
 * login to {@link DatabaseLogin} and pushes the configured retry attempt count onto it. A real
 * {@code DatabaseLogin} is used for the happy path so the effect is observable; the session itself is
 * mocked because building a real EclipseLink session would require a database.</p>
 */
@DisplayName("QueryRetryCustomizer")
class QueryRetryCustomizerTest {

    @Nested
    @DisplayName("#customize(Session)")
    class Customize {

        @ParameterizedTest(name = "retryCount={0} lands on the DatabaseLogin (was {1} before)")
        @CsvSource({
                "0, 3",
                "1, 0",
                "7, 2",
                "100, 7"
        })
        void pushesTheConfiguredCountOntoTheLogin(int retryCount, int initialCount) {
            DatabaseLogin login = new DatabaseLogin();
            login.setQueryRetryAttemptCount(initialCount);
            assertEquals(initialCount, login.getQueryRetryAttemptCount());

            Session session = mock(Session.class);
            when(session.getDatasourceLogin()).thenReturn(login);

            new QueryRetryCustomizer(retryCount).customize(session);

            assertEquals(retryCount, login.getQueryRetryAttemptCount());
        }

        @Test
        void readsTheLoginExactlyOnceFromTheSession() {
            DatabaseLogin login = new DatabaseLogin();
            Session session = mock(Session.class);
            when(session.getDatasourceLogin()).thenReturn(login);

            new QueryRetryCustomizer(5).customize(session);

            verify(session).getDatasourceLogin();
            verifyNoMoreInteractions(session);
        }

        @Test
        @DisplayName("re-applying the customizer is idempotent")
        void isIdempotent() {
            DatabaseLogin login = new DatabaseLogin();
            Session session = mock(Session.class);
            when(session.getDatasourceLogin()).thenReturn(login);
            QueryRetryCustomizer customizer = new QueryRetryCustomizer(9);

            customizer.customize(session);
            customizer.customize(session);

            assertEquals(9, login.getQueryRetryAttemptCount());
            verify(session, times(2)).getDatasourceLogin();
        }

        @Test
        @DisplayName("a login that is not a DatabaseLogin fails with ClassCastException")
        void nonDatabaseLoginIsRejectedByTheCast() {
            Login plainLogin = mock(Login.class);
            Session session = mock(Session.class);
            when(session.getDatasourceLogin()).thenReturn(plainLogin);

            assertThrows(ClassCastException.class, () -> new QueryRetryCustomizer(3).customize(session));
        }

        @Test
        @DisplayName("a null login is a legal cast, so it surfaces as NullPointerException on use")
        void nullLoginSurfacesAsNpe() {
            // (DatabaseLogin) null is a valid cast; the failure happens when the setter is invoked
            Session session = mock(Session.class);
            when(session.getDatasourceLogin()).thenReturn(null);

            assertThrows(NullPointerException.class, () -> new QueryRetryCustomizer(3).customize(session));
        }

        @Test
        @DisplayName("a null session fails with NullPointerException")
        void nullSessionIsRejected() {
            assertThrows(NullPointerException.class, () -> new QueryRetryCustomizer(3).customize(null));
        }
    }

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        void isASessionCustomizer() {
            assertInstanceOf(SessionCustomizer.class, new QueryRetryCustomizer(1));
        }

        @ParameterizedTest(name = "attemptCount={0} is retained")
        @CsvSource({
                "0",
                "1",
                "13",
                "-1",
                "2147483647",
                "-2147483648"
        })
        void retainsTheConfiguredCountRegardlessOfItsValue(int attemptCount) throws Exception {
            QueryRetryCustomizer customizer = new QueryRetryCustomizer(attemptCount);

            Field field = QueryRetryCustomizer.class.getDeclaredField("queryRetryAttemptCount");
            field.setAccessible(true);

            assertEquals(attemptCount, field.getInt(customizer));
        }

        @Test
        @DisplayName("the retained count is the one that reaches the login, not the constructor argument's default")
        void theRetainedCountIsWhatGetsApplied() throws Exception {
            QueryRetryCustomizer customizer = new QueryRetryCustomizer(42);
            DatabaseLogin login = new DatabaseLogin();
            Session session = mock(Session.class);
            when(session.getDatasourceLogin()).thenReturn(login);

            customizer.customize(session);

            Field field = QueryRetryCustomizer.class.getDeclaredField("queryRetryAttemptCount");
            field.setAccessible(true);
            assertEquals(field.getInt(customizer), login.getQueryRetryAttemptCount());
        }

        @Test
        @DisplayName("two customizers built from different counts stay independent")
        void instancesAreIndependent() {
            DatabaseLogin first = new DatabaseLogin();
            DatabaseLogin second = new DatabaseLogin();
            Session session = mock(Session.class);
            // the session hands out a different login per call so each customizer touches its own login
            when(session.getDatasourceLogin()).thenReturn(first, second);

            new QueryRetryCustomizer(4).customize(session);
            new QueryRetryCustomizer(6).customize(session);

            assertEquals(4, first.getQueryRetryAttemptCount());
            assertEquals(6, second.getQueryRetryAttemptCount());
        }
    }
}
