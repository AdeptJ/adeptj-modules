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

import com.adeptj.modules.commons.jdbc.internal.HikariDataSourceService.DataSourceConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link HikariDataSourceService}.
 *
 * <p>The pool is exercised against an embedded H2 in-memory database: no external server, no files,
 * fully offline. The OSGi metatype {@link DataSourceConfig} is mocked; every attribute the service
 * reads is stubbed because annotation defaults are not applied to mocks.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("HikariDataSourceService")
class HikariDataSourceServiceTest {

    private static final String H2_DRIVER = "org.h2.Driver";

    /**
     * {@code DB_CLOSE_DELAY=-1} keeps the in-memory database alive for the whole JVM so that
     * separate pools pointed at the same URL see the same data.
     */
    private static final String H2_URL = "jdbc:h2:mem:adeptj-jdbc-test;DB_CLOSE_DELAY=-1";

    private static final AtomicInteger POOL_COUNTER = new AtomicInteger();

    @Mock
    private DataSourceConfig config;

    /**
     * Wires the mock with values Hikari accepts. Every attribute is stubbed because a mock of an
     * annotation interface returns {@code null}/zero rather than the declared defaults.
     */
    private DataSourceConfig configure(String poolName) {
        when(config.pool_name()).thenReturn(poolName);
        when(config.jdbc_url()).thenReturn(H2_URL);
        when(config.driver_class_name()).thenReturn(H2_DRIVER);
        when(config.db_username()).thenReturn("sa");
        when(config.db_password()).thenReturn("");
        when(config.auto_commit()).thenReturn(false);
        when(config.connection_timeout()).thenReturn(5_000L);
        when(config.idle_timeout()).thenReturn(600_000L);
        when(config.max_lifetime()).thenReturn(1_800_000L);
        when(config.minimum_idle()).thenReturn(1);
        when(config.maximum_pool_size()).thenReturn(2);
        when(config.datasource_properties()).thenReturn(new String[]{"useSSL=false"});
        return config;
    }

    private HikariDataSourceService start(String poolName) {
        return new HikariDataSourceService(configure(poolName));
    }

    private static String nextPoolName() {
        return "adeptj-test-pool-" + POOL_COUNTER.incrementAndGet();
    }

    @Nested
    @DisplayName("activation")
    class Activation {

        @Test
        void activatesAgainstTheEmbeddedDriver() {
            assertNotNull(start(nextPoolName()));
        }

        @Test
        @DisplayName("an empty pool name fails before Hikari is touched")
        void emptyPoolNameRejected() {
            configure("");
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new HikariDataSourceService(config));
            assertEquals("JDBC Pool Name can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a null pool name is rejected")
        void nullPoolNameRejected() {
            configure(null);
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new HikariDataSourceService(config));
            assertEquals("JDBC Pool Name can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a blank pool name slips past the guard: it checks isNotEmpty, not isNotBlank")
        void blankPoolNameReachesHikari() {
            // StringUtils.isNotEmpty(" ") is true, so the validation passes and Hikari accepts the name
            assertNotNull(start(" "));
        }

        @Test
        @DisplayName("an unusable driver class fails activation with DataSourceConfigurationException")
        void unknownDriverClassFailsActivation() {
            configure(nextPoolName());
            when(config.driver_class_name()).thenReturn("com.adeptj.modules.NoSuchDriver");
            DataSourceConfigurationException thrown = assertThrows(DataSourceConfigurationException.class,
                    () -> new HikariDataSourceService(config));
            assertNotNull(thrown.getCause());
            assertTrue(thrown.getCause().getMessage().contains("Failed to load driver class"),
                    "cause message was " + thrown.getCause().getMessage());
        }

        @Test
        @DisplayName("a JDBC URL no driver accepts fails activation")
        void unusableJdbcUrlFailsActivation() {
            configure(nextPoolName());
            when(config.jdbc_url()).thenReturn("jdbc:h2:file:/proc/definitely-not-writable/db");
            assertThrows(DataSourceConfigurationException.class, () -> new HikariDataSourceService(config));
        }

        @Test
        @DisplayName("a duplicated pool name is accepted because JMX registration is off by default")
        void duplicatePoolNameIsAccepted() {
            String poolName = nextPoolName();
            assertNotNull(start(poolName));
            // Hikari only rejects a repeated pool name when registerMbeans is true, which this
            // component never turns on, so a second service with the same name still activates.
            assertNotNull(start(poolName));
        }

        @Test
        @DisplayName("malformed extra DataSource properties are filtered out, not fatal")
        void malformedDataSourcePropertiesAreIgnored() {
            configure(nextPoolName());
            when(config.datasource_properties()).thenReturn(new String[]{
                    "",                                    // empty -> filtered
                    "noSeparatorHere",                       // one part -> filtered
                    "a=b=c",                                // three parts -> filtered
                    "   ",                                  // blank -> filtered
                    " prepStmtCacheSize = 250 "             // valid -> trimmed and applied
            });
            assertNotNull(new HikariDataSourceService(config));
        }

        @Test
        @DisplayName("a null extra-properties array is not tolerated by the stream")
        void nullDataSourcePropertiesArrayFailsActivation() {
            configure(nextPoolName());
            when(config.datasource_properties()).thenReturn(null);
            assertThrows(DataSourceConfigurationException.class, () -> new HikariDataSourceService(config));
        }
    }

    @Nested
    @DisplayName("#getDataSource")
    class GetDataSource {

        @Test
        @DisplayName("returns the wrapper, never the HikariDataSource itself")
        void returnsWrapperNotRawPool() {
            DataSource dataSource = start(nextPoolName()).getDataSource();
            assertInstanceOf(DataSourceWrapper.class, dataSource);
        }

        @Test
        @DisplayName("a fresh wrapper is produced on every call")
        void returnsNewWrapperEachTime() {
            HikariDataSourceService service = start(nextPoolName());
            assertNotSame(service.getDataSource(), service.getDataSource());
        }

        @Test
        @DisplayName("every wrapper hands out connections from the same pool")
        void bothWrappersShareThePool() throws SQLException {
            HikariDataSourceService service = start(nextPoolName());
            DataSource first = service.getDataSource();
            DataSource second = service.getDataSource();
            try (Connection one = first.getConnection(); Connection two = second.getConnection()) {
                assertFalse(one.isClosed());
                assertFalse(two.isClosed());
            }
        }

        @Test
        @DisplayName("the pool really talks to a database")
        void poolExecutesRealSql() throws SQLException {
            DataSource dataSource = start(nextPoolName()).getDataSource();
            try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE IF NOT EXISTS ADEPTJ_TEST (ID INT PRIMARY KEY, NAME VARCHAR(32))");
                statement.execute("INSERT INTO ADEPTJ_TEST VALUES (1, 'AdeptJ')");
                try (ResultSet rs = statement.executeQuery("SELECT NAME FROM ADEPTJ_TEST WHERE ID = 1")) {
                    assertTrue(rs.next());
                    assertEquals("AdeptJ", rs.getString(1));
                }
            }
        }

        @Test
        @DisplayName("auto_commit=false from the config reaches the borrowed connection")
        void autoCommitFalseIsApplied() throws SQLException {
            configure(nextPoolName());
            when(config.auto_commit()).thenReturn(false);
            try (Connection connection = new HikariDataSourceService(config).getDataSource().getConnection()) {
                assertFalse(connection.getAutoCommit());
            }
        }

        @Test
        @DisplayName("auto_commit=true from the config reaches the borrowed connection")
        void autoCommitTrueIsApplied() throws SQLException {
            configure(nextPoolName());
            when(config.auto_commit()).thenReturn(true);
            try (Connection connection = new HikariDataSourceService(config).getDataSource().getConnection()) {
                assertTrue(connection.getAutoCommit());
            }
        }

        @Test
        @DisplayName("the credential form is rejected by Hikari and the wrapper propagates that")
        void credentialsAreNotSupportedByHikari() {
            DataSource dataSource = start(nextPoolName()).getDataSource();
            // HikariDataSource deliberately does not implement DataSource#getConnection(user, password):
            // credentials belong on the pool configuration, not on the borrow call.
            assertThrows(SQLFeatureNotSupportedException.class, () -> dataSource.getConnection("sa", ""));
        }
    }

    @Nested
    @DisplayName("#stop")
    class Stop {

        @Test
        @DisplayName("deactivation closes the underlying pool")
        void stopClosesThePool() throws SQLException {
            HikariDataSourceService service = start(nextPoolName());
            DataSource dataSource = service.getDataSource();
            try (Connection connection = dataSource.getConnection()) {
                assertFalse(connection.isClosed());
            }
            service.stop(config);
            SQLException thrown = assertThrows(SQLException.class, dataSource::getConnection);
            assertTrue(thrown.getMessage().contains("closed"), "message was " + thrown.getMessage());
        }

        @Test
        @DisplayName("stopping an already stopped service does not throw to the caller")
        void stopIsSafeToCallTwice() {
            HikariDataSourceService service = start(nextPoolName());
            service.stop(config);
            service.stop(config);
        }
    }
}
