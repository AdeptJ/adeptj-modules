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

package com.adeptj.modules.restclient.core.util;

import com.adeptj.modules.restclient.core.JacksonException;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.fasterxml.jackson.databind.SerializationFeature.INDENT_OUTPUT;
import static com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ObjectMappers}.
 *
 * <p>Note that the shared mapper has {@link SerializationFeature#INDENT_OUTPUT} enabled, so even
 * {@link ObjectMappers#serialize(Object)} produces multi line JSON. The inclusion strategy is
 * {@code NON_DEFAULT} - the earlier {@code NON_NULL} call is overwritten - so {@code 0},
 * {@code false} and {@code null} properties are all omitted.</p>
 */
@DisplayName("ObjectMappers")
class ObjectMappersTest {

    @Nested
    @DisplayName("#getMapper()")
    class GetMapper {

        @Test
        @DisplayName("the very same mapper is shared across calls")
        void isASingleton() {
            assertSame(ObjectMappers.getMapper(), ObjectMappers.getMapper());
        }

        @Test
        @DisplayName("INDENT_OUTPUT is enabled, which is why serialize is always pretty")
        void indentsOutput() {
            assertTrue(ObjectMappers.getMapper().isEnabled(INDENT_OUTPUT));
        }

        @Test
        @DisplayName("WRITE_DATES_AS_TIMESTAMPS is disabled")
        void writesDatesAsIso() {
            assertFalse(ObjectMappers.getMapper().isEnabled(WRITE_DATES_AS_TIMESTAMPS));
        }

        @Test
        @DisplayName("SUSPECTED BUG: NON_DEFAULT silently replaces the NON_NULL inclusion request")
        void inclusionIsNonDefault() {
            JsonInclude.Value inclusion = ObjectMappers.getMapper()
                    .getSerializationConfig()
                    .getDefaultPropertyInclusion();
            assertEquals(JsonInclude.Include.NON_DEFAULT, inclusion.getValueInclusion());
        }
    }

    @Nested
    @DisplayName("#getReader() / #getReader(Class)")
    class GetReader {

        @Test
        @DisplayName("an untyped reader is returned")
        void untypedReader() {
            assertNotNull(ObjectMappers.getReader());
        }

        @Test
        @DisplayName("every call yields a usable reader")
        void readersAreIndependent() {
            ObjectReader first = ObjectMappers.getReader();
            ObjectReader second = ObjectMappers.getReader();
            assertNotNull(first);
            assertNotNull(second);
        }

        @ParameterizedTest(name = "forType({0})")
        @CsvSource(delimiter = '|', textBlock = """
                'com.adeptj.modules.restclient.core.util.ObjectMappersTest$Sample'
                'java.lang.String'
                'java.util.Map'
                'java.util.List'
                'java.util.LinkedHashMap'
                """)
        @DisplayName("the typed reader is bound to the requested type")
        void typedReaderBindsTheType(String className) throws Exception {
            Class<?> type = Class.forName(className);
            ObjectReader reader = ObjectMappers.getReader(type);
            assertSame(type, reader.getValueType().getRawClass());
        }

        @Test
        @DisplayName("the typed reader really deserializes into that type")
        void typedReaderReads() throws Exception {
            Sample sample = ObjectMappers.getReader(Sample.class)
                    .forType(Sample.class)
                    .readValue("{\"name\":\"adeptj\"}");
            assertEquals("adeptj", sample.name);
        }
    }

    @Nested
    @DisplayName("#getWriter()")
    class GetWriter {

        @Test
        @DisplayName("a writer is returned and can write")
        void writerIsUsable() throws Exception {
            assertEquals("{ }", ObjectMappers.getWriter().writeValueAsString(new LinkedHashMap<>()));
        }

        @Test
        @DisplayName("the writer inherits the indenting of the shared mapper")
        void writerInheritsIndentation() throws Exception {
            assertTrue(ObjectMappers.getWriter().writeValueAsString(new Sample("x", 1, true)).contains("\n"));
        }
    }

    @Nested
    @DisplayName("#serialize(T)")
    class Serialize {

        @Test
        @DisplayName("null serializes to null, not to the string 'null'")
        void nullYieldsNull() {
            assertNull(ObjectMappers.serialize(null));
        }

        @Test
        @DisplayName("a String body is passed through untouched, it is never quoted")
        void stringIsPassedThrough() {
            assertSame("already json", ObjectMappers.serialize("already json"));
            assertEquals("", ObjectMappers.serialize(""));
        }

        @Test
        @DisplayName("a byte[] body is decoded as UTF-8")
        void bytesAreDecodedAsUtf8() {
            assertEquals("{\"a\":1}", ObjectMappers.serialize("{\"a\":1}".getBytes(StandardCharsets.UTF_8)));
            assertEquals("é€漢", ObjectMappers.serialize("é€漢".getBytes(StandardCharsets.UTF_8)));
            assertEquals("", ObjectMappers.serialize(new byte[0]));
        }

        @Test
        @DisplayName("an already serialized body round trips byte for byte")
        void bytesSurviveRoundTrip() {
            String json = "{\"k\":\"v\"}";
            assertArrayEquals(json.getBytes(StandardCharsets.UTF_8),
                    ObjectMappers.serialize(json.getBytes(StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8));
        }

        @Test
        @DisplayName("a POJO is serialized as indented JSON")
        void pojoIsSerializedWithIndentation() {
            String json = ObjectMappers.serialize(new Sample("adeptj", 7, true));
            assertEquals("""
                    {
                      "name" : "adeptj",
                      "count" : 7,
                      "flag" : true
                    }""", json);
        }

        @Test
        @DisplayName("SUSPECTED BUG: default valued properties (0, false, null) are dropped")
        void defaultValuesAreOmitted() {
            assertEquals("""
                    {
                      "name" : "adeptj"
                    }""", ObjectMappers.serialize(new Sample("adeptj", 0, false)));
        }

        @ParameterizedTest(name = "serialize({0}) -> {1}")
        @CsvSource(delimiter = '|', textBlock = """
                '42'        | '42'
                'true'      | 'true'
                '3.5'       | '3.5'
                """)
        @DisplayName("scalars are serialized as JSON literals")
        void scalars(String raw, String expected) {
            Object value = switch (raw) {
                case "42" -> Integer.valueOf(42);
                case "true" -> Boolean.TRUE;
                default -> Double.valueOf(3.5);
            };
            assertEquals(expected, ObjectMappers.serialize(value));
        }

        @Test
        @DisplayName("collections are serialized inline even with INDENT_OUTPUT")
        void collectionsAreInline() {
            assertEquals("[ 1, 2, 3 ]", ObjectMappers.serialize(List.of(1, 2, 3)));
        }

        @Test
        @DisplayName("an empty map is serialized as '{ }'")
        void emptyMapIsSpaced() {
            assertEquals("{ }", ObjectMappers.serialize(new LinkedHashMap<String, String>()));
        }

        @Test
        @DisplayName("a map keeps its entry order")
        void mapOrderIsPreserved() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("a", 1);
            map.put("b", "two");
            assertEquals("""
                    {
                      "a" : 1,
                      "b" : "two"
                    }""", ObjectMappers.serialize(map));
        }

        @Test
        @DisplayName("an unserializable object is wrapped in JacksonException")
        void wrapsJsonProcessingException() {
            JacksonException thrown = assertThrows(JacksonException.class, () -> ObjectMappers.serialize(new Object()));
            assertInstanceOf(JsonProcessingException.class, thrown.getCause());
            assertEquals(thrown.getCause().toString(), thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#serializePrettyPrint(T)")
    class SerializePrettyPrint {

        @Test
        @DisplayName("SUSPECTED BUG: null becomes the four character string 'null'")
        void nullBecomesTheStringNull() {
            String json = ObjectMappers.serializePrettyPrint(null);
            assertNotNull(json);
            assertEquals("null", json);
            assertEquals(4, json.length());
        }

        @Test
        @DisplayName("a POJO is printed with two space indentation")
        void pojoIsPrettyPrinted() {
            assertEquals("""
                    {
                      "name" : "adeptj",
                      "count" : 7,
                      "flag" : true
                    }""", ObjectMappers.serializePrettyPrint(new Sample("adeptj", 7, true)));
        }

        @Test
        @DisplayName("a String is still serialized as a JSON string, unlike serialize")
        void stringIsQuoted() {
            assertEquals("\"already json\"", ObjectMappers.serializePrettyPrint("already json"));
        }

        @Test
        @DisplayName("numbers and booleans are printed as literals")
        void scalars() {
            assertEquals("42", ObjectMappers.serializePrettyPrint(42));
            assertEquals("true", ObjectMappers.serializePrettyPrint(true));
        }

        @Test
        @DisplayName("a map is printed on several lines")
        void mapIsMultiline() {
            String json = ObjectMappers.serializePrettyPrint(Map.of("k", "v"));
            assertTrue(json.contains("\n"), json);
            assertTrue(json.contains("\"k\" : \"v\""), json);
        }

        @Test
        @DisplayName("an unserializable object is wrapped in JacksonException")
        void wrapsJsonProcessingException() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> ObjectMappers.serializePrettyPrint(new Object()));
            assertInstanceOf(JsonProcessingException.class, thrown.getCause());
        }
    }

    @Nested
    @DisplayName("#deserialize(byte[], Class)")
    class DeserializeBytes {

        @Test
        @DisplayName("reads a POJO from UTF-8 bytes")
        void readsPojo() {
            Sample sample = ObjectMappers.deserialize(
                    "{\"name\":\"x\",\"count\":3,\"flag\":true}".getBytes(StandardCharsets.UTF_8), Sample.class);
            assertEquals("x", sample.name);
            assertEquals(3, sample.count);
            assertTrue(sample.flag);
        }

        @Test
        @DisplayName("absent properties keep their Java defaults")
        void absentPropertiesKeepDefaults() {
            Sample sample = ObjectMappers.deserialize("{\"name\":\"y\"}".getBytes(StandardCharsets.UTF_8), Sample.class);
            assertEquals("y", sample.name);
            assertEquals(0, sample.count);
            assertFalse(sample.flag);
            assertNull(sample.comment);
        }

        @ParameterizedTest(name = "deserializes into {0}")
        @CsvSource(delimiter = '|', textBlock = """
                '"text"'  | 'java.lang.String'      | 'text'
                '17'      | 'java.lang.Integer'     | '17'
                'true'    | 'java.lang.Boolean'     | 'true'
                """)
        void readsScalars(String json, String className, String expected) throws Exception {
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object value = ObjectMappers.deserialize(json.getBytes(StandardCharsets.UTF_8),
                    (Class) Class.forName(className));
            assertEquals(expected, String.valueOf(value));
        }

        @Test
        @DisplayName("a Map can be the target type")
        void readsMap() {
            Map<?, ?> map = ObjectMappers.deserialize("{\"a\":\"b\"}".getBytes(StandardCharsets.UTF_8), Map.class);
            assertEquals(1, map.size());
            assertEquals("b", map.get("a"));
        }

        @Test
        @DisplayName("malformed JSON is wrapped in JacksonException")
        void wrapsMalformedJson() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> ObjectMappers.deserialize("not json".getBytes(StandardCharsets.UTF_8), Sample.class));
            assertInstanceOf(IOException.class, thrown.getCause());
            assertEquals(thrown.getCause().toString(), thrown.getMessage());
        }

        @Test
        @DisplayName("an unknown property fails the deserialization")
        void unknownPropertyFails() {
            assertThrows(JacksonException.class, () -> ObjectMappers.deserialize(
                    "{\"unknown\":1}".getBytes(StandardCharsets.UTF_8), Sample.class));
        }

        @Test
        @DisplayName("a shape mismatch fails, it is not silently null")
        void shapeMismatchFails() {
            assertThrows(JacksonException.class, () -> ObjectMappers.deserialize(
                    "\"a plain string\"".getBytes(StandardCharsets.UTF_8), Sample.class));
        }

        @Test
        @DisplayName("empty bytes fail instead of returning null")
        void emptyBytesFail() {
            assertThrows(JacksonException.class,
                    () -> ObjectMappers.deserialize(new byte[0], Sample.class));
        }
    }

    @Nested
    @DisplayName("#deserialize(InputStream, Class)")
    class DeserializeStream {

        @Test
        @DisplayName("reads a POJO from a stream")
        void readsPojo() {
            Sample sample = ObjectMappers.deserialize(
                    new ByteArrayInputStream("{\"name\":\"s\",\"count\":9}".getBytes(StandardCharsets.UTF_8)),
                    Sample.class);
            assertEquals("s", sample.name);
            assertEquals(9, sample.count);
        }

        @Test
        @DisplayName("the stream is consumed and closed by the reader")
        void streamIsClosed() {
            TrackingInputStream stream = new TrackingInputStream("{\"name\":\"s\"}");
            ObjectMappers.deserialize(stream, Sample.class);
            assertTrue(stream.closed, "the reader must close the given stream");
        }

        @Test
        @DisplayName("malformed content is wrapped in JacksonException")
        void wrapsMalformedContent() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> ObjectMappers.deserialize(new ByteArrayInputStream("}{".getBytes(StandardCharsets.UTF_8)),
                            Sample.class));
            assertInstanceOf(IOException.class, thrown.getCause());
        }

        @Test
        @DisplayName("an IOException raised by the stream is wrapped in JacksonException")
        void wrapsIoException() {
            InputStream failing = new InputStream() {
                @Override
                public int read() throws IOException {
                    throw new IOException("simulated stream failure");
                }

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    throw new IOException("simulated stream failure");
                }
            };
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> ObjectMappers.deserialize(failing, Sample.class));
            assertInstanceOf(IOException.class, thrown.getCause());
            assertEquals("simulated stream failure", thrown.getCause().getMessage());
        }

        @Test
        @DisplayName("a byte[] payload and an identical stream payload deserialize the same")
        void bothOverloadsAgree() {
            String json = "{\"name\":\"same\",\"count\":1,\"flag\":true}";
            Sample fromBytes = ObjectMappers.deserialize(json.getBytes(StandardCharsets.UTF_8), Sample.class);
            Sample fromStream = ObjectMappers.deserialize(
                    new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), Sample.class);
            assertEquals(fromBytes.name, fromStream.name);
            assertEquals(fromBytes.count, fromStream.count);
            assertEquals(fromBytes.flag, fromStream.flag);
        }
    }

    @Test
    @DisplayName("the mapper is safe to use from repeated calls")
    void repeatedUseIsStable() {
        Sample sample = new Sample("stable", 1, false);
        String first = ObjectMappers.serialize(sample);
        for (int i = 0; i < 50; i++) {
            assertDoesNotThrow(() -> ObjectMappers.serialize(sample));
        }
        assertEquals(first, ObjectMappers.serialize(sample));
    }

    /**
     * A bean whose default property values are {@code null}, {@code 0} and {@code false}, exactly what
     * the {@code NON_DEFAULT} inclusion strategy looks at.
     */
    public static class Sample {

        public String name;

        public int count;

        public boolean flag;

        public String comment;

        public Sample() {
        }

        Sample(String name, int count, boolean flag) {
            this.name = name;
            this.count = count;
            this.flag = flag;
        }
    }

    private static final class TrackingInputStream extends ByteArrayInputStream {

        private boolean closed;

        TrackingInputStream(String content) {
            super(content.getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
