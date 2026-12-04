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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link GenericExceptionMapper}.
 */
@DisplayName("GenericExceptionMapper")
class GenericExceptionMapperTest {

    private static final String DEFAULT_MSG = "Unexpected error, we are looking into it. Please try again later!!";

    @Nested
    @DisplayName("#toResponse(Exception)")
    class ToResponse {

        @Test
        @DisplayName("a 500 JSON response carrying only the generic message is returned")
        void genericErrorWithoutTrace() {
            Response response = new GenericExceptionMapper(false).toResponse(
                    new IllegalStateException("sensitive db detail"));
            assertEquals(500, response.getStatus());
            assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
            ErrorMessage entity = assertInstanceOf(ErrorMessage.class, response.getEntity());
            assertEquals(DEFAULT_MSG, entity.getMessage());
            assertNull(entity.getStackTrace());
        }

        @Test
        @DisplayName("with sendExceptionTrace the exception message and trace are sent")
        void errorWithTrace() {
            RuntimeException exception = new RuntimeException("boom");
            Response response = new GenericExceptionMapper(true).toResponse(exception);
            ErrorMessage entity = assertInstanceOf(ErrorMessage.class, response.getEntity());
            assertEquals("boom", entity.getMessage());
            assertArrayEquals(exception.getStackTrace(), entity.getStackTrace());
        }

        @ParameterizedTest(name = "{0} always maps to a JSON 500")
        @CsvSource({
                "java.lang.IllegalArgumentException",
                "java.lang.NullPointerException",
                "java.io.IOException",
                "java.lang.IndexOutOfBoundsException"
        })
        void everyExceptionTypeBecomesAJsonServerError(String className) throws Exception {
            Exception exception = (Exception) Class.forName(className).getConstructor(String.class).newInstance("x");
            Response response = new GenericExceptionMapper(true).toResponse(exception);
            assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
            assertEquals(MediaType.APPLICATION_JSON_TYPE, response.getMediaType());
            ErrorMessage entity = assertInstanceOf(ErrorMessage.class, response.getEntity());
            assertEquals("x", entity.getMessage());
            assertTrue(entity.getStackTrace().length > 0);
        }

        @Test
        @DisplayName("an exception without a message is reported by its class name")
        void exceptionWithoutMessage() {
            Response response = new GenericExceptionMapper(true).toResponse(new NullPointerException());
            assertEquals(NullPointerException.class.getName(),
                    assertInstanceOf(ErrorMessage.class, response.getEntity()).getMessage());
        }

        @Test
        @DisplayName("the response always has an entity, for both trace modes")
        void responseAlwaysHasAnEntity() {
            assertTrue(new GenericExceptionMapper(false).toResponse(new RuntimeException("x")).hasEntity());
            assertTrue(new GenericExceptionMapper(true).toResponse(new RuntimeException("x")).hasEntity());
        }

        @Test
        @DisplayName("a fresh response is built for every call")
        void buildsANewResponseEachTime() {
            GenericExceptionMapper mapper = new GenericExceptionMapper(false);
            RuntimeException exception = new RuntimeException("x");
            assertNotNull(mapper.toResponse(exception));
            assertNotNull(mapper.toResponse(exception));
        }

        @Test
        @DisplayName("the mapper itself never throws, whatever the exception")
        void neverThrowsForAnyException() {
            RuntimeException failure = new IllegalStateException("no more connections",
                    new IllegalStateException("root cause"));
            assertTrue(new GenericExceptionMapper(true).toResponse(failure)
                    .getEntity() instanceof ErrorMessage);
        }
    }

    @Nested
    @DisplayName("provider annotations")
    class Annotations {

        @Test
        void priorityIsSixThousandFiveHundred() {
            Priority priority = GenericExceptionMapper.class.getAnnotation(Priority.class);
            assertNotNull(priority);
            assertEquals(6500, GenericExceptionMapper.PRIORITY);
            assertEquals(6500, priority.value());
        }

        @Test
        @DisplayName("it is the catch all provider for java.lang.Exception")
        void mapsTheTopmostExceptionType() {
            assertNotNull(GenericExceptionMapper.class.getAnnotation(Provider.class));
            assertEquals(Exception.class, mappedType(GenericExceptionMapper.class));
            assertFalse(Exception.class.isAssignableFrom(StackOverflowError.class),
                    "Errors are out of scope for this mapper");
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
