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

package com.adeptj.modules.commons.jdbc.internal;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link DataSourceWrapper}: it must forward everything and hide the real pool.
 */
@DisplayName("DataSourceWrapper")
class DataSourceWrapperTest {

    private final DataSource target = mock(DataSource.class);

    private final DataSourceWrapper wrapper = new DataSourceWrapper(target);

    @Nested
    @DisplayName("connection acquisition")
    class Connections {

        @Test
        void delegatesGetConnection() throws SQLException {
            Connection connection = mock(Connection.class);
            when(target.getConnection()).thenReturn(connection);
            assertSame(connection, wrapper.getConnection());
            verify(target).getConnection();
        }

        @Test
        void delegatesGetConnectionWithCredentials() throws SQLException {
            Connection connection = mock(Connection.class);
            when(target.getConnection("sa", "secret")).thenReturn(connection);
            assertSame(connection, wrapper.getConnection("sa", "secret"));
            verify(target).getConnection("sa", "secret");
        }

        @Test
        @DisplayName("a SQLException from the pool is propagated unchanged")
        void propagatesSQLException() throws SQLException {
            SQLException failure = new SQLException("pool exhausted");
            when(target.getConnection()).thenThrow(failure);
            assertSame(failure, assertThrows(SQLException.class, () -> wrapper.getConnection()));
        }

        @Test
        void propagatesCredentialsSQLException() throws SQLException {
            SQLException failure = new SQLException("invalid credentials");
            when(target.getConnection("sa", "bad")).thenThrow(failure);
            assertSame(failure, assertThrows(SQLException.class, () -> wrapper.getConnection("sa", "bad")));
        }
    }

    @Nested
    @DisplayName("wrapper contract")
    class Wrapping {

        @Test
        void forwardsUnwrap() throws SQLException {
            when(target.unwrap(String.class)).thenReturn("payload");
            assertEquals("payload", wrapper.unwrap(String.class));
            verify(target).unwrap(String.class);
        }

        @Test
        void forwardsIsWrapperFor() throws SQLException {
            when(target.isWrapperFor(String.class)).thenReturn(true);
            assertTrue(wrapper.isWrapperFor(String.class));
            verify(target).isWrapperFor(String.class);
        }

        @Test
        @DisplayName("a negative answer from the delegate is not turned into true")
        void isWrapperForFalseIsForwarded() throws SQLException {
            when(target.isWrapperFor(DataSourceWrapper.class)).thenReturn(false);
            assertFalse(wrapper.isWrapperFor(DataSourceWrapper.class));
            verify(target).isWrapperFor(DataSourceWrapper.class);
        }

        @Test
        @DisplayName("unwrap is a plain delegation, it never hands back the wrapped DataSource")
        void unwrapDelegatesForThePoolType() throws SQLException {
            when(target.unwrap(DataSource.class)).thenReturn(null);
            assertNull(wrapper.unwrap(DataSource.class));
            verify(target).unwrap(DataSource.class);
        }
    }

    @Nested
    @DisplayName("log and login configuration")
    class Configuration {

        @Test
        void forwardsLogWriterGetter() throws SQLException {
            PrintWriter writer = new PrintWriter(new StringWriter());
            when(target.getLogWriter()).thenReturn(writer);
            assertSame(writer, wrapper.getLogWriter());
        }

        @Test
        void forwardsLogWriterSetter() throws SQLException {
            PrintWriter writer = new PrintWriter(new StringWriter());
            wrapper.setLogWriter(writer);
            verify(target).setLogWriter(writer);
        }

        @Test
        void forwardsLoginTimeoutSetter() throws SQLException {
            wrapper.setLoginTimeout(42);
            verify(target).setLoginTimeout(42);
        }

        @Test
        void forwardsLoginTimeoutGetter() throws SQLException {
            when(target.getLoginTimeout()).thenReturn(7);
            assertEquals(7, wrapper.getLoginTimeout());
        }

        @Test
        void forwardsParentLogger() throws SQLFeatureNotSupportedException {
            Logger logger = Logger.getLogger("adeptj-test");
            when(target.getParentLogger()).thenReturn(logger);
            assertSame(logger, wrapper.getParentLogger());
        }

        @Test
        @DisplayName("an unsupported parent logger is propagated")
        void parentLoggerFailurePropagates() throws SQLFeatureNotSupportedException {
            SQLFeatureNotSupportedException failure = new SQLFeatureNotSupportedException("no parent logger");
            when(target.getParentLogger()).thenThrow(failure);
            assertSame(failure, assertThrows(SQLFeatureNotSupportedException.class, () -> wrapper.getParentLogger()));
        }
    }

    @Test
    @DisplayName("the wrapper is a DataSource but is not the Hikari pool")
    void hidesTheRealPoolType() {
        assertNotNull(wrapper);
        assertTrue(DataSource.class.isAssignableFrom(DataSourceWrapper.class));
        assertFalse(HikariDataSource.class.isAssignableFrom(DataSourceWrapper.class));
    }

    @Test
    @DisplayName("one wrapper call produces exactly one delegate call")
    void doesNotDuplicateCalls() throws SQLException {
        when(target.getLoginTimeout()).thenReturn(1);
        wrapper.getLoginTimeout();
        wrapper.getLoginTimeout();
        verify(target, times(2)).getLoginTimeout();
    }
}
