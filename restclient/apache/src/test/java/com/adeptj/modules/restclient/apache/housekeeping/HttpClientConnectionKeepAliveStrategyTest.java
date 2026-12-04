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

import org.apache.http.HttpVersion;
import org.apache.http.conn.ConnectionKeepAliveStrategy;
import org.apache.http.impl.client.DefaultConnectionKeepAliveStrategy;
import org.apache.http.message.BasicHttpResponse;
import org.apache.http.protocol.BasicHttpContext;
import org.apache.http.protocol.HttpContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link HttpClientConnectionKeepAliveStrategy}.
 *
 * <p>The strategy only reads the {@code Keep-Alive} directive of a response, so a plain
 * {@link BasicHttpResponse} is all that is needed - no connection is involved.</p>
 */
@DisplayName("HttpClientConnectionKeepAliveStrategy")
class HttpClientConnectionKeepAliveStrategyTest {

    private static final HttpContext CONTEXT = new BasicHttpContext();

    private static BasicHttpResponse withKeepAlive(String directive) {
        BasicHttpResponse response = new BasicHttpResponse(HttpVersion.HTTP_1_1, 200, "OK");
        if (directive != null) {
            response.setHeader("Keep-Alive", directive);
        }
        return response;
    }

    @Nested
    @DisplayName("#getKeepAliveDuration(HttpResponse, HttpContext)")
    class GetKeepAliveDuration {

        @ParameterizedTest(name = "directive ''{0}'' with max {1} -> {2} ms")
        @CsvSource(delimiter = '|', textBlock = """
                'timeout=5'   | '60000'  | '5000'
                'timeout=1'   | '60000'  | '1000'
                'timeout=59'  | '60000'  | '59000'
                'timeout=60'  | '60000'  | '60000'
                'timeout=120' | '60000'  | '60000'
                'timeout=3600'| '1000'   | '1000'
                """)
        @DisplayName("a server timeout shorter than the configured maximum is honored")
        void honorsShorterServerTimeout(String directive, long maxIdleTime, long expected) {
            HttpClientConnectionKeepAliveStrategy strategy =
                    new HttpClientConnectionKeepAliveStrategy(maxIdleTime);
            assertEquals(expected, strategy.getKeepAliveDuration(withKeepAlive(directive), CONTEXT));
        }

        @ParameterizedTest(name = "directive ''{0}'' -> {1} ms")
        @CsvSource(delimiter = '|', textBlock = """
                ''               | '60000'
                'max=10'         | '60000'
                'timeout=0'      | '60000'
                'timeout=-5'     | '60000'
                'timeout=abc'    | '60000'
                'timeout='       | '60000'
                'max=1, timeout=3'| '3000'
                """)
        @DisplayName("without a usable timeout the configured maximum is used")
        void fallsBackToTheConfiguredMaximum(String directive, long expected) {
            HttpClientConnectionKeepAliveStrategy strategy =
                    new HttpClientConnectionKeepAliveStrategy(60_000L);
            assertEquals(expected, strategy.getKeepAliveDuration(withKeepAlive(directive), CONTEXT));
        }

        @Test
        @DisplayName("a response without any header falls back to the maximum")
        void noHeadersAtAll() {
            assertEquals(1_000L, new HttpClientConnectionKeepAliveStrategy(1_000L)
                    .getKeepAliveDuration(withKeepAlive(null), CONTEXT));
        }

        @ParameterizedTest
        @ValueSource(longs = {0L, -1L})
        @DisplayName("SUSPECTED BUG: a zero or negative maximum wins over a shorter server timeout")
        void nonPositiveMaximumStillWins(long maxIdleTime) {
            HttpClientConnectionKeepAliveStrategy strategy =
                    new HttpClientConnectionKeepAliveStrategy(maxIdleTime);
            assertEquals(maxIdleTime, strategy.getKeepAliveDuration(withKeepAlive("timeout=5"), CONTEXT));
        }

        @Test
        @DisplayName("a server timeout of exactly the maximum returns the maximum, the branch is exclusive")
        void exactlyTheMaximum() {
            HttpClientConnectionKeepAliveStrategy strategy = new HttpClientConnectionKeepAliveStrategy(5_000L);
            assertEquals(5_000L, strategy.getKeepAliveDuration(withKeepAlive("timeout=5"), CONTEXT));
        }

        @Test
        @DisplayName("the directive name is matched case insensitively")
        void directiveNameIsCaseInsensitive() {
            HttpClientConnectionKeepAliveStrategy strategy = new HttpClientConnectionKeepAliveStrategy(60_000L);
            assertEquals(7_000L, strategy.getKeepAliveDuration(withKeepAlive("TIMEOUT=7"), CONTEXT));
        }

        @Test
        @DisplayName("the header name is matched case insensitively")
        void headerNameIsCaseInsensitive() {
            BasicHttpResponse response = new BasicHttpResponse(HttpVersion.HTTP_1_1, 200, "OK");
            response.setHeader("keep-alive", "timeout=9");
            assertEquals(9_000L, new HttpClientConnectionKeepAliveStrategy(60_000L)
                    .getKeepAliveDuration(response, CONTEXT));
        }

        @Test
        @DisplayName("a null HttpContext is accepted")
        void nullContextIsFine() {
            assertDoesNotThrow(() -> assertEquals(60_000L,
                    new HttpClientConnectionKeepAliveStrategy(60_000L)
                            .getKeepAliveDuration(withKeepAlive(null), null)));
        }

        @Test
        @DisplayName("a null response is rejected by the delegated default strategy")
        void nullResponse() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new HttpClientConnectionKeepAliveStrategy(1L).getKeepAliveDuration(null, CONTEXT));
            assertEquals("HTTP response may not be null", thrown.getMessage());
        }

        @Test
        @DisplayName("a very large timeout overflows into the maximum only when it exceeds it")
        void largeTimeout() {
            HttpClientConnectionKeepAliveStrategy strategy = new HttpClientConnectionKeepAliveStrategy(100L);
            assertEquals(100L, strategy.getKeepAliveDuration(withKeepAlive("timeout=999999"), CONTEXT));
        }
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("it is an Apache ConnectionKeepAliveStrategy")
        void implementsTheInterface() {
            assertInstanceOf(ConnectionKeepAliveStrategy.class,
                    new HttpClientConnectionKeepAliveStrategy(1L));
        }

        @Test
        @DisplayName("the delegate really is the Apache default instance")
        void delegatesToApacheDefault() {
            BasicHttpResponse response = withKeepAlive("timeout=3");
            assertEquals(3_000L, DefaultConnectionKeepAliveStrategy.INSTANCE
                    .getKeepAliveDuration(response, CONTEXT));
        }

        @Test
        @DisplayName("an instance is reusable, it keeps no per-response state")
        void isReusable() {
            HttpClientConnectionKeepAliveStrategy strategy = new HttpClientConnectionKeepAliveStrategy(60_000L);
            assertEquals(2_000L, strategy.getKeepAliveDuration(withKeepAlive("timeout=2"), CONTEXT));
            assertEquals(60_000L, strategy.getKeepAliveDuration(withKeepAlive(null), CONTEXT));
            assertEquals(2_000L, strategy.getKeepAliveDuration(withKeepAlive("timeout=2"), CONTEXT));
        }
    }
}
