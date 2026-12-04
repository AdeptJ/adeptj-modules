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

import jakarta.json.Json;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;
import jakarta.json.bind.Jsonb;
import jakarta.json.stream.JsonParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.io.StringWriter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JakartaJsonUtil}.
 *
 * <p>These rely on a Jakarta JSON-P / JSON-B implementation being on the test classpath
 * (parsson and yasson, declared test scope in the parent).</p>
 */
@DisplayName("JakartaJsonUtil")
class JakartaJsonUtilTest {

    private static final String VALID_JSON = "{\"firstName\":\"John\",\"lastName\":\"Doe\",\"age\":33}";

    @Nested
    @DisplayName("factory accessors")
    class Factories {

        @Test
        void jsonbIsASingleton() {
            assertSame(JakartaJsonUtil.getJsonb(), JakartaJsonUtil.getJsonb());
        }

        @Test
        void allFactoriesAreProvided() {
            Jsonb jsonb = JakartaJsonUtil.getJsonb();
            assertNotNull(jsonb);
            assertNotNull(JakartaJsonUtil.getJsonReaderFactory());
            assertNotNull(JakartaJsonUtil.getJsonWriterFactory());
            assertNotNull(JakartaJsonUtil.getJsonGeneratorFactory());
            assertNotNull(JakartaJsonUtil.getJsonParserFactory());
            assertNotNull(JakartaJsonUtil.getJsonBuilderFactory());
        }

        @Test
        void factoriesAreStableReferences() {
            assertSame(JakartaJsonUtil.getJsonBuilderFactory(), JakartaJsonUtil.getJsonBuilderFactory());
            assertSame(JakartaJsonUtil.getJsonParserFactory(), JakartaJsonUtil.getJsonParserFactory());
        }
    }

    @Nested
    @DisplayName("#serialize / #deserialize")
    class Serialization {

        @Test
        void serializesAPojo() {
            String json = JakartaJsonUtil.serialize(new Person("John", "Doe", 33, null));
            assertTrue(json.contains("\"firstName\":\"John\""), json);
            assertTrue(json.contains("\"lastName\":\"Doe\""), json);
        }

        @Test
        @DisplayName("Jsonb is configured without formatting, so output is compact")
        void outputIsCompact() {
            String json = JakartaJsonUtil.serialize(new Person("John", "Doe", 33, null));
            assertFalse(json.contains("\n"), json);
        }

        @Test
        void serializeToBytesIsTheUtf8FormOfSerialize() {
            Person person = new Person("John", "Doe", 33, null);
            assertArrayEquals(JakartaJsonUtil.serialize(person).getBytes(UTF_8),
                    JakartaJsonUtil.serializeToBytes(person));
        }

        @Test
        void deserializeStringIntoClass() {
            Person person = JakartaJsonUtil.deserialize(VALID_JSON, Person.class);
            assertEquals("John", person.getFirstName());
            assertEquals("Doe", person.getLastName());
            assertEquals(33, person.getAge());
        }

        @Test
        void deserializeBytesIntoClass() {
            Person person = JakartaJsonUtil.deserialize(VALID_JSON.getBytes(StandardCharsets.UTF_8), Person.class);
            assertEquals("John", person.getFirstName());
        }

        @Test
        void roundTripsAPojo() {
            Person original = new Person("Ann", "Lee", 41, null);
            assertEquals(original, JakartaJsonUtil.deserialize(JakartaJsonUtil.serialize(original), Person.class));
        }

        @Test
        @DisplayName("the Type overload supports generic collections")
        void deserializeGenericListUsingType() {
            Type type = listOf(Person.class);
            List<Person> people = JakartaJsonUtil.deserialize("[" + VALID_JSON + "]", type);
            assertEquals(1, people.size());
            assertEquals("John", people.get(0).getFirstName());
        }

        @Test
        void deserializeBytesIntoType() {
            Type type = listOf(Person.class);
            List<Person> people =
                    JakartaJsonUtil.deserialize("[]".getBytes(StandardCharsets.UTF_8), type);
            assertTrue(people.isEmpty());
        }
    }

    @Nested
    @DisplayName("Jakarta JSON-P objects")
    class JsonP {

        @Test
        void builderFactoryCreatesReadableObjects() {
            JsonObjectBuilder builder = JakartaJsonUtil.getJsonBuilderFactory().createObjectBuilder();
            JsonObject object = builder.add("name", "AdeptJ").add("count", 5).build();
            assertEquals("AdeptJ", object.getString("name"));
            assertEquals(5, object.getInt("count"));
        }

        @Test
        void readerFactoryParsesJson() {
            try (JsonReader reader = JakartaJsonUtil.getJsonReaderFactory().createReader(new StringReader(VALID_JSON))) {
                JsonValue value = reader.readValue();
                assertEquals(JsonValue.ValueType.OBJECT, value.getValueType());
                JsonObject object = value.asJsonObject();
                assertEquals("John", object.getString("firstName"));
                assertEquals(33, object.getInt("age"));
            }
        }

        @Test
        void parserFactoryStreamsEvents() {
            List<JsonParser.Event> events = new ArrayList<>();
            try (JsonParser parser = JakartaJsonUtil.getJsonParserFactory()
                    .createParser(new StringReader("{\"a\":1}"))) {
                while (parser.hasNext()) {
                    events.add(parser.next());
                }
            }
            assertTrue(events.contains(JsonParser.Event.START_OBJECT));
            assertTrue(events.contains(JsonParser.Event.KEY_NAME));
            assertTrue(events.contains(JsonParser.Event.END_OBJECT));
        }

        @Test
        @DisplayName("the writer factory is configured for pretty printing")
        void writerFactoryPrettyPrints() {
            StringWriter writer = new StringWriter();
            JakartaJsonUtil.getJsonWriterFactory()
                    .createWriter(writer)
                    .write(Json.createObjectBuilder().add("a", 1).build());
            String pretty = writer.toString();
            assertTrue(pretty.contains("\n"), "expected newlines in " + pretty);
        }

        @Test
        @DisplayName("the generator factory is configured for pretty printing")
        void generatorFactoryPrettyPrints() {
            StringWriter writer = new StringWriter();
            try (jakarta.json.stream.JsonGenerator generator =
                         JakartaJsonUtil.getJsonGeneratorFactory().createGenerator(writer)) {
                generator.writeStartObject().write("a", 1).writeEnd().flush();
            }
            assertTrue(writer.toString().contains("\n"), "expected newlines in " + writer);
        }

        @Test
        void stringValuesAreReadableAsJsonString() {
            JsonObject object = Json.createObjectBuilder().add("k", "v").build();
            assertEquals("v", ((JsonString) object.get("k")).getString());
        }

        @Test
        void numberValuesAreReadableAsJsonNumber() {
            JsonObject object = Json.createObjectBuilder().add("n", 3.5).build();
            assertEquals(3.5d, ((JsonNumber) object.get("n")).doubleValue(), 0.0001d);
        }
    }

    @Test
    @DisplayName("serialize output can be read back by the JSON-P reader")
    void jsonbOutputIsParseableByJsonp() {
        String json = JakartaJsonUtil.serialize(new Person("John", "Doe", 33, null));
        try (JsonReader reader = JakartaJsonUtil.getJsonReaderFactory()
                .createReader(new StringReader(json))) {
            JsonObject object = reader.readObject();
            assertEquals("John", object.getString("firstName"));
        }
    }

    @Test
    @DisplayName("the UTF-8 constant used for byte serialization is correct")
    void utf8EncodingIsUsed() {
        byte[] bytes = JakartaJsonUtil.serializeToBytes(new Person("Ünïcode", "Nâme", 7, null));
        String decoded = new String(bytes, StandardCharsets.UTF_8);
        assertTrue(decoded.contains("Ünïcode"), decoded);
    }

    /**
     * JSON-B 3.0 removed {@code JsonbTypeToken}, so generic target types are built by hand.
     */
    private static Type listOf(Class<?> elementType) {
        return new ParameterizedType() {
            @Override
            public Type[] getActualTypeArguments() {
                return new Type[]{elementType};
            }

            @Override
            public Type getRawType() {
                return List.class;
            }

            @Override
            public Type getOwnerType() {
                return null;
            }
        };
    }
}
