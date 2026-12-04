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

package com.adeptj.modules.restclient.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link RestClientConstants}.
 *
 * <p>The {@code REQ_FMT} and {@code RESP_FMT} values are SLF4J patterns, so their placeholder count is
 * part of the contract with the logging call sites; it is asserted here.</p>
 */
@DisplayName("RestClientConstants")
class RestClientConstantsTest {

    @Test
    @DisplayName("CONTENT_TYPE_JSON is the JSON media type")
    void contentTypeJson() {
        assertEquals("application/json", RestClientConstants.CONTENT_TYPE_JSON);
    }

    @Test
    @DisplayName("HEADER_AUTHORIZATION is the canonical header name")
    void headerAuthorization() {
        assertEquals("Authorization", RestClientConstants.HEADER_AUTHORIZATION);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            'REQUEST_START'
            'REQUEST_END'
            'RESPONSE_START'
            'REQ_FMT'
            'RESP_FMT'
            """)
    @DisplayName("every banner constant is a non blank string")
    void bannerConstantsArePresent(String fieldName) throws Exception {
        String value = (String) RestClientConstants.class.getField(fieldName).get(null);
        assertNotNull(value);
        assertFalse(value.isBlank(), fieldName + " must not be blank");
    }

    @Test
    @DisplayName("the start markers carry a trailing newline, the end marker does not")
    void newlinePlacement() {
        assertTrue(RestClientConstants.REQUEST_START.endsWith("\n"), RestClientConstants.REQUEST_START);
        assertTrue(RestClientConstants.RESPONSE_START.endsWith("\n"), RestClientConstants.RESPONSE_START);
        assertFalse(RestClientConstants.REQUEST_END.endsWith("\n"), RestClientConstants.REQUEST_END);
    }

    @Test
    @DisplayName("the markers are the same banner shape, so logs stay greppable")
    void markersShareTheBannerShape() {
        String banner = "<<==================== ";
        assertTrue(RestClientConstants.REQUEST_START.startsWith(banner));
        assertTrue(RestClientConstants.REQUEST_END.startsWith(banner));
        assertTrue(RestClientConstants.RESPONSE_START.startsWith(banner));
    }

    @Test
    @DisplayName("REQ_FMT has one placeholder per logged request attribute")
    void requestFormatPlaceholders() {
        // banner, request id, method, uri, headers, body
        assertEquals(6, placeholders(RestClientConstants.REQ_FMT), RestClientConstants.REQ_FMT);
    }

    @Test
    @DisplayName("RESP_FMT has one placeholder per logged response attribute")
    void responseFormatPlaceholders() {
        // banner, request id, status, headers, body, elapsed time, end marker
        assertEquals(7, placeholders(RestClientConstants.RESP_FMT), RestClientConstants.RESP_FMT);
    }

    @Test
    @DisplayName("the formats are SLF4J patterns, they are not String.format patterns")
    void formatsUseBracesNotPercent() {
        assertFalse(RestClientConstants.REQ_FMT.contains("%"), "no % placeholders");
        assertFalse(RestClientConstants.RESP_FMT.contains("%"), "no % placeholders");
        assertTrue(RestClientConstants.REQ_FMT.startsWith("\n"), "the request format opens with a newline");
        assertTrue(RestClientConstants.RESP_FMT.startsWith("\n"), "the response format opens with a newline");
    }

    @Test
    @DisplayName("constants are stable across reads, they are compile time inlined")
    void constantsAreStable() throws Exception {
        assertSame(RestClientConstants.class.getField("CONTENT_TYPE_JSON").get(null),
                RestClientConstants.class.getField("CONTENT_TYPE_JSON").get(null));
    }

    @Test
    @DisplayName("the utility is a non instantiable holder")
    void privateConstructor() throws Exception {
        Constructor<?>[] constructors = RestClientConstants.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
        // without setAccessible the private constructor is not reachable
        assertThrows(IllegalAccessException.class, () -> constructors[0].newInstance());
        constructors[0].setAccessible(true);
        assertInstanceOf(RestClientConstants.class, constructors[0].newInstance());
    }

    private static int placeholders(String pattern) {
        int count = 0;
        for (int i = pattern.indexOf("{}"); i >= 0; i = pattern.indexOf("{}", i + 2)) {
            count++;
        }
        return count;
    }
}
