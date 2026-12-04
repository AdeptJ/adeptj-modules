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

package com.adeptj.modules.commons.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static java.util.Collections.emptyMap;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JacksonJsonUtil}.
 */
@DisplayName("JacksonJsonUtil")
class JacksonJsonUtilTest {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private static final TypeReference<List<Person>> PERSON_LIST_TYPE = new TypeReference<>() {
    };

    private static final String VALID_JSON = "{\"firstName\":\"John\",\"lastName\":\"Doe\",\"age\":33}";

    @Nested
    @DisplayName("mapper, reader and writer accessors")
    class Accessors {

        @Test
        void objectMapperIsASingleton() {
            assertSame(JacksonJsonUtil.objectMapper(), JacksonJsonUtil.objectMapper());
        }

        @Test
        void objectReaderAndWriterAreAvailable() {
            assertNotNull(JacksonJsonUtil.objectReader());
            assertNotNull(JacksonJsonUtil.objectWriter());
        }

        @Test
        @DisplayName("FAIL_ON_UNKNOWN_PROPERTIES is disabled")
        void unknownPropertiesAreIgnored() {
            assertFalse(JacksonJsonUtil.objectMapper()
                    .isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES));
        }

        @Test
        @DisplayName("INDENT_OUTPUT is disabled")
        void outputIsNotIndented() {
            assertFalse(JacksonJsonUtil.objectMapper().isEnabled(SerializationFeature.INDENT_OUTPUT));
        }

        @Test
        @DisplayName("WRITE_DATES_AS_TIMESTAMPS is disabled")
        void datesAreNotWrittenAsTimestamps() {
            assertFalse(JacksonJsonUtil.objectMapper()
                    .isEnabled(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS));
        }
    }

    @Nested
    @DisplayName("node factories")
    class Nodes {

        @Test
        void objectNodeIsWritableAndReadable() {
            JsonNode node = JacksonJsonUtil.objectNode().put("key", "value").put("number", 7);
            assertTrue(node.isObject());
            assertEquals("value", node.get("key").asText());
            assertEquals(7, node.get("number").asInt());
        }

        @Test
        void arrayNodeIsWritableAndReadable() {
            JsonNode node = JacksonJsonUtil.arrayNode().add("a").add("b").add(3);
            assertTrue(node.isArray());
            assertEquals(3, node.size());
            assertEquals("a", node.get(0).asText());
            assertEquals(3, node.get(2).asInt());
        }

        @Test
        void objectNodeSupportsNestedObjects() {
            JsonNode inner = JacksonJsonUtil.objectNode().put("nested", true);
            JsonNode outer = JacksonJsonUtil.objectNode().set("inner", inner);
            assertTrue(outer.get("inner").get("nested").asBoolean());
        }
    }

    @Nested
    @DisplayName("#parse(String) / #parse(byte[])")
    class Parse {

        @Test
        void parsesAJsonString() {
            JsonNode node = JacksonJsonUtil.parse(VALID_JSON);
            assertEquals("John", node.get("firstName").asText());
            assertEquals(33, node.get("age").asInt());
        }

        @Test
        void parsesJsonBytes() {
            JsonNode node = JacksonJsonUtil.parse(VALID_JSON.getBytes(StandardCharsets.UTF_8));
            assertEquals("Doe", node.get("lastName").asText());
        }

        @Test
        void parsesAnEmptyObject() {
            assertTrue(JacksonJsonUtil.parse("{}").isObject());
            assertEquals(0, JacksonJsonUtil.parse("{}").size());
        }

        @Test
        void parsesAnEmptyArray() {
            assertTrue(JacksonJsonUtil.parse("[]").isArray());
        }

        @Test
        void wrapsMalformedStringInJacksonException() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> JacksonJsonUtil.parse("this is not json"));
            assertInstanceOfJsonProcessing(thrown);
        }

        @Test
        void wrapsMalformedBytesInJacksonException() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> JacksonJsonUtil.parse("{ broken".getBytes(StandardCharsets.UTF_8)));
            assertInstanceOfJsonProcessing(thrown);
        }

        private void assertInstanceOfJsonProcessing(JacksonException thrown) {
            assertNotNull(thrown.getCause());
            assertTrue(thrown.getCause() instanceof JsonProcessingException,
                    "cause was " + thrown.getCause().getClass().getName());
        }
    }

    @Nested
    @DisplayName("#serialize(Object) / #serializeToBytes(Object)")
    class Serialize {

        @Test
        void serializesAPojo() {
            String json = JacksonJsonUtil.serialize(new Person("John", "Doe", 33, null));
            assertTrue(json.contains("\"firstName\":\"John\""), json);
            assertTrue(json.contains("\"lastName\":\"Doe\""), json);
            assertTrue(json.contains("\"age\":33"), json);
        }

        @Test
        @DisplayName("null properties are omitted (NON_DEFAULT inclusion)")
        void omitsNullProperties() {
            String json = JacksonJsonUtil.serialize(new Person("John", null, 5, null));
            assertFalse(json.contains("lastName"), json);
            assertFalse(json.contains("birthDate"), json);
        }

        @Test
        @DisplayName("primitive default values are omitted (NON_DEFAULT inclusion)")
        void omitsDefaultPrimitiveValues() {
            String json = JacksonJsonUtil.serialize(new Person("John", "Doe", 0, null));
            assertFalse(json.contains("\"age\""), json);
        }

        @Test
        void serializesJavaTimeAsIsoStringNotTimestamp() {
            String json = JacksonJsonUtil.serialize(new Person("John", "Doe", 33, LocalDate.of(2020, 1, 2)));
            assertTrue(json.contains("\"birthDate\":\"2020-01-02\""), json);
            assertFalse(json.contains("["), json);
        }

        @Test
        void serializeToBytesMatchesSerialize() {
            Person person = new Person("John", "Doe", 33, LocalDate.of(2020, 1, 2));
            byte[] bytes = JacksonJsonUtil.serializeToBytes(person);
            assertArrayEquals(JacksonJsonUtil.serialize(person).getBytes(StandardCharsets.UTF_8), bytes);
        }

        @Test
        void serializesMaps() {
            assertEquals("{\"a\":1}", JacksonJsonUtil.serialize(Map.of("a", 1)));
        }

        @Test
        @DisplayName("an empty map is serialized as an empty object")
        void serializesEmptyMap() {
            assertEquals("{}", JacksonJsonUtil.serialize(emptyMap()));
        }

        @Test
        void wrapsUnserializableObjectsInJacksonException() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> JacksonJsonUtil.serialize(new Object()));
            assertNotNull(thrown.getCause());
            assertTrue(thrown.getCause() instanceof JsonProcessingException);
        }
    }

    @Nested
    @DisplayName("#deserialize")
    class Deserialize {

        @Test
        void fromStringIntoClass() {
            Person person = JacksonJsonUtil.deserialize(VALID_JSON, Person.class);
            assertEquals("John", person.getFirstName());
            assertEquals("Doe", person.getLastName());
            assertEquals(33, person.getAge());
        }

        @Test
        void fromBytesIntoClass() {
            Person person = JacksonJsonUtil.deserialize(VALID_JSON.getBytes(StandardCharsets.UTF_8), Person.class);
            assertEquals("John", person.getFirstName());
        }

        @Test
        void roundTripsAPojo() {
            Person original = new Person("Ann", "Lee", 41, LocalDate.of(1985, 6, 15));
            Person restored = JacksonJsonUtil.deserialize(JacksonJsonUtil.serialize(original), Person.class);
            assertEquals(original, restored);
        }

        @Test
        void stringIntoTypeReference() {
            Map<String, Object> map = JacksonJsonUtil.deserialize(VALID_JSON, MAP_TYPE);
            assertEquals("John", map.get("firstName"));
            assertEquals(33, map.get("age"));
        }

        @Test
        void bytesIntoTypeReference() {
            Map<String, Object> map =
                    JacksonJsonUtil.deserialize(VALID_JSON.getBytes(StandardCharsets.UTF_8), MAP_TYPE);
            assertEquals(3, map.size());
        }

        @Test
        void typeReferenceSupportsGenericCollections() {
            List<Person> people = JacksonJsonUtil.deserialize("[" + VALID_JSON + "]", PERSON_LIST_TYPE);
            assertEquals(1, people.size());
            assertEquals("John", people.get(0).getFirstName());
        }

        @Test
        @DisplayName("unknown properties do not fail deserialization")
        void ignoresUnknownProperties() {
            String jsonWithExtra = "{\"firstName\":\"John\",\"unknown\":\"x\",\"nested\":{\"a\":1}}";
            Person person = assertDoesNotThrowDeserialization(jsonWithExtra);
            assertEquals("John", person.getFirstName());
            assertEquals(0, person.getAge());
        }

        private Person assertDoesNotThrowDeserialization(String json) {
            return JacksonJsonUtil.deserialize(json, Person.class);
        }

        @Test
        void wrapsMalformedStringInJacksonException() {
            JacksonException thrown = assertThrows(JacksonException.class,
                    () -> JacksonJsonUtil.deserialize("nope", Person.class));
            assertTrue(thrown.getCause() instanceof JsonProcessingException);
        }

        @Test
        void wrapsMalformedBytesInJacksonException() {
            assertThrows(JacksonException.class,
                    () -> JacksonJsonUtil.deserialize("nope".getBytes(StandardCharsets.UTF_8), Person.class));
        }

        @Test
        void wrapsTypeMismatchInJacksonException() {
            assertThrows(JacksonException.class,
                    () -> JacksonJsonUtil.deserialize("[1,2,3]", Person.class));
        }
    }

    @Nested
    @DisplayName("JsonNode accessors")
    class NodeAccessors {

        private final JsonNode node = JacksonJsonUtil.parse(
                "{\"str\":\"text\",\"num\":42,\"lng\":9000000000,\"flag\":true,\"off\":false}");

        @Test
        void asStringReturnsTextValue() {
            assertEquals("text", JacksonJsonUtil.asString(node, "str"));
        }

        @Test
        void asStringCoercesNonTextNodes() {
            assertEquals("42", JacksonJsonUtil.asString(node, "num"));
        }

        @Test
        void asStringReturnsNullForMissingProperty() {
            assertNull(JacksonJsonUtil.asString(node, "missing"));
        }

        @Test
        void asStringReturnsNullForNullNode() {
            assertNull(JacksonJsonUtil.asString(null, "str"));
        }

        @Test
        void asStringReturnsNullForNullProperty() {
            assertNull(JacksonJsonUtil.asString(node, null));
        }

        @Test
        void asStringReturnsNullForEmptyProperty() {
            assertNull(JacksonJsonUtil.asString(node, ""));
        }

        @Test
        void asIntReturnsValueWhenPresent() {
            assertEquals(42, JacksonJsonUtil.asInt(node, "num", -1));
        }

        @Test
        void asIntReturnsDefaultWhenMissing() {
            assertEquals(-1, JacksonJsonUtil.asInt(node, "missing", -1));
        }

        @Test
        void asIntReturnsDefaultForNullNode() {
            assertEquals(7, JacksonJsonUtil.asInt(null, "num", 7));
        }

        @Test
        void asLongReturnsValueWhenPresent() {
            assertEquals(9_000_000_000L, JacksonJsonUtil.asLong(node, "lng", -1L));
        }

        @Test
        void asLongReturnsDefaultWhenMissing() {
            assertEquals(123L, JacksonJsonUtil.asLong(node, "missing", 123L));
        }

        @Test
        void asLongReturnsDefaultForEmptyProperty() {
            assertEquals(55L, JacksonJsonUtil.asLong(node, "", 55L));
        }

        @Test
        void asBooleanReturnsTrueForTrueNode() {
            assertTrue(JacksonJsonUtil.asBoolean(node, "flag"));
        }

        @Test
        void asBooleanReturnsFalseForFalseNode() {
            assertFalse(JacksonJsonUtil.asBoolean(node, "off"));
        }

        @Test
        void asBooleanReturnsFalseWhenMissing() {
            assertFalse(JacksonJsonUtil.asBoolean(node, "missing"));
        }

        @Test
        void asBooleanReturnsFalseForNullNode() {
            assertFalse(JacksonJsonUtil.asBoolean(null, "flag"));
        }
    }

    @Test
    @DisplayName("JacksonException keeps the original exception as its cause")
    void jacksonExceptionCarriesCause() {
        JsonProcessingException cause = new JsonProcessingException("original") {
            private static final long serialVersionUID = 1L;
        };
        JacksonException exception = new JacksonException(cause);
        assertSame(cause, exception.getCause());
        // RuntimeException(Throwable) adopts the cause's toString as its message
        assertEquals(cause.toString(), exception.getMessage());
    }

    @Test
    @DisplayName("JacksonException is unchecked")
    void jacksonExceptionIsUnchecked() {
        assertInstanceOf(RuntimeException.class, new JacksonException(new IOException("x")));
    }
}
