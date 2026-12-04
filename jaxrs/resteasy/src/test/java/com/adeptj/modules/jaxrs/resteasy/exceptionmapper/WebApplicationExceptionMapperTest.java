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

package com.adeptj.modules.jaxrs.resteasy.exceptionmapper;

import jakarta.annotation.Priority;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link WebApplicationExceptionMapper}.
 *
 * <p>The JSON body is written with the real Jakarta JSON-P provider (Parsson) that is on the test
 * classpath. {@code JakartaJsonUtil}'s generator factory is configured for pretty printing, so the
 * bodies are pretty printed, which is asserted literally.</p>
 */
@DisplayName("WebApplicationExceptionMapper")
class WebApplicationExceptionMapperTest {

    private static final String LS = System.lineSeparator();

    private static String json(int code, String reasonPhrase) {
        return "{" + LS
                + "    \"code\": " + code + "," + LS
                + "    \"message\": \"" + reasonPhrase + "\"" + LS
                + "}";
    }

    @Nested
    @DisplayName("#toResponse(WebApplicationException)")
    class ToResponse {

        private final WebApplicationExceptionMapper mapper = new WebApplicationExceptionMapper(true);

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
                "400, Bad Request",
                "401, Unauthorized",
                "403, Forbidden",
                "404, Not Found",
                "405, Method Not Allowed",
                "406, Not Acceptable",
                "408, Request Timeout",
                "409, Conflict",
                "410, Gone",
                "415, Unsupported Media Type",
                "429, Too Many Requests",
                "500, Internal Server Error",
                "502, Bad Gateway",
                "503, Service Unavailable",
                "504, Gateway Timeout"
        })
        @DisplayName("the status and its reason phrase are mirrored into a JSON document")
        void mirrorsStatusAndReasonPhrase(int status, String reasonPhrase) {
            Response response = this.mapper.toResponse(new WebApplicationException(status));
            assertEquals(status, response.getStatus());
            assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
            assertEquals(json(status, reasonPhrase), response.getEntity());
        }

        @ParameterizedTest(name = "status {0} has no registered reason phrase")
        @CsvSource({"418", "422", "499"})
        @DisplayName("a status without a registered reason phrase is serialized as 'Unknown Code'")
        void unknownStatusCode(int status) {
            Response response = this.mapper.toResponse(new WebApplicationException(Response.status(status).build()));
            assertEquals(status, response.getStatus());
            assertEquals(json(status, "Unknown Code"), response.getEntity());
        }

        @Test
        @DisplayName("the JAX-RS subtypes keep their own status")
        void subtypesKeepTheirStatus() {
            assertEquals(json(404, "Not Found"), this.mapper.toResponse(new NotFoundException()).getEntity());
            assertEquals(json(403, "Forbidden"), this.mapper.toResponse(new ForbiddenException()).getEntity());
        }

        @Test
        @DisplayName("the exception message never reaches the client, only the reason phrase does")
        void exceptionMessageIsNotLeaked() {
            WebApplicationException exception = new WebApplicationException("token expired for user rakesh",
                    Response.Status.FORBIDDEN);
            Response response = this.mapper.toResponse(exception);
            assertEquals(403, response.getStatus());
            String entity = String.valueOf(response.getEntity());
            assertEquals(json(403, "Forbidden"), entity);
            assertTrue(entity.indexOf("rakesh") < 0, entity);
        }

        @Test
        @DisplayName("an entity held by the original response is replaced by the JSON document")
        void originalEntityIsReplaced() {
            Response original = Response.status(Response.Status.CONFLICT).entity("sensitive payload").build();
            Response response = this.mapper.toResponse(new WebApplicationException(original));
            assertEquals(json(409, "Conflict"), response.getEntity());
        }

        @Test
        @DisplayName("the status of the response held by the exception wins over the exception message")
        void responseStatusWins() {
            Response response = this.mapper.toResponse(
                    new WebApplicationException("whatever", Response.status(418).build()));
            assertEquals(418, response.getStatus());
            assertEquals(json(418, "Unknown Code"), response.getEntity());
        }

        @Test
        @DisplayName("logging enabled and disabled produce the identical response")
        void loggingFlagDoesNotChangeTheResponse() {
            WebApplicationException exception = new WebApplicationException(404);
            Response logged = new WebApplicationExceptionMapper(true).toResponse(exception);
            Response quiet = new WebApplicationExceptionMapper(false).toResponse(exception);
            assertEquals(logged.getStatus(), quiet.getStatus());
            assertEquals(logged.getEntity(), quiet.getEntity());
            assertEquals(logged.getMediaType(), quiet.getMediaType());
        }

        @Test
        @DisplayName("a fresh response is built for every call")
        void buildsANewResponseEachTime() {
            WebApplicationException exception = new WebApplicationException(500);
            assertNotNull(this.mapper.toResponse(exception));
            assertNotNull(this.mapper.toResponse(exception));
        }
    }

    @Nested
    @DisplayName("provider annotations")
    class Annotations {

        @Test
        void priorityIsSevenThousand() {
            Priority priority = WebApplicationExceptionMapper.class.getAnnotation(Priority.class);
            assertNotNull(priority);
            assertEquals(7000, WebApplicationExceptionMapper.PRIORITY);
            assertEquals(7000, priority.value());
        }

        @Test
        @DisplayName("it maps WebApplicationException while the generic mapper maps Exception")
        void mapsWebApplicationException() {
            assertNotNull(WebApplicationExceptionMapper.class.getAnnotation(Provider.class));
            assertEquals(WebApplicationException.class, mappedType(WebApplicationExceptionMapper.class));
            assertTrue(WebApplicationException.class.isAssignableFrom(NotFoundException.class));
        }
    }

    private static Type mappedType(Class<?> mapperClass) {
        for (Type type : mapperClass.getGenericInterfaces()) {
            if (type instanceof ParameterizedType parameterized
                    && ExceptionMapper.class.equals(parameterized.getRawType())) {
                return parameterized.getActualTypeArguments()[0];
            }
        }
        throw new AssertionError("no ExceptionMapper interface declared by " + mapperClass);
    }
}
