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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link HttpMethod}.
 */
@DisplayName("HttpMethod")
class HttpMethodTest {

    @Test
    @DisplayName("the enum declares exactly the seven documented verbs, in order")
    void declaresSevenVerbs() {
        assertEquals(List.of("GET", "HEAD", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"),
                Arrays.stream(HttpMethod.values()).map(Enum::name).collect(Collectors.toList()));
    }

    @ParameterizedTest(name = "{0} has ordinal {1}")
    @CsvSource({"GET,0", "HEAD,1", "POST,2", "PUT,3", "DELETE,4", "PATCH,5", "OPTIONS,6"})
    @DisplayName("ordinals are stable, the enum is serialized by name anyway")
    void ordinalsAreStable(String name, int ordinal) {
        assertEquals(ordinal, HttpMethod.valueOf(name).ordinal());
    }

    @ParameterizedTest
    @EnumSource(HttpMethod.class)
    @DisplayName("valueOf and name round trip every constant")
    void roundTrips(HttpMethod method) {
        assertSame(method, HttpMethod.valueOf(method.name()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRACE", "CONNECT", "get", "Get", "", "POST ", " PATCH", "PROPFIND"})
    @DisplayName("anything else, including TRACE and CONNECT, is not a constant")
    void unknownNamesAreRejected(String name) {
        assertThrows(IllegalArgumentException.class, () -> HttpMethod.valueOf(name), name);
    }

    @Test
    @DisplayName("TRACE and CONNECT are deliberately absent")
    void traceAndConnectAreNotModelled() {
        assertTrue(Arrays.stream(HttpMethod.values()).noneMatch(m -> m.name().equals("TRACE")));
        assertTrue(Arrays.stream(HttpMethod.values()).noneMatch(m -> m.name().equals("CONNECT")));
    }

    @ParameterizedTest
    @EnumSource(HttpMethod.class)
    @DisplayName("identity, equality and hashCode agree")
    void identitySemantics(HttpMethod method) {
        assertEquals(method, HttpMethod.valueOf(method.name()));
        assertEquals(method.hashCode(), HttpMethod.valueOf(method.name()).hashCode());
        assertEquals(method.toString(), method.name());
    }

    @Test
    @DisplayName("every verb RestClient exposes exists in the enum")
    void coversTheRestClientVerbs() {
        for (HttpMethod method : List.of(HttpMethod.GET, HttpMethod.POST, HttpMethod.PUT,
                HttpMethod.PATCH, HttpMethod.DELETE)) {
            assertTrue(Arrays.asList(HttpMethod.values()).contains(method), method.name());
        }
    }
}
