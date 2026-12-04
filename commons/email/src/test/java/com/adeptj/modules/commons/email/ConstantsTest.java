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

package com.adeptj.modules.commons.email;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link Constants}.
 *
 * <p>{@code EmailSender} hands three of these values straight to Jakarta Mail, so their spelling is a
 * wire contract and is pinned here.</p>
 */
@DisplayName("Constants")
class ConstantsTest {

    @Nested
    @DisplayName("values handed to Jakarta Mail")
    class Values {

        @Test
        @DisplayName("TEXT_HTML carries an explicit charset, which is what makes HTML mail decodable")
        void textHtmlDeclaresCharset() {
            assertEquals("text/html; charset=utf-8", Constants.TEXT_HTML);
        }

        @Test
        @DisplayName("DEFAULT_PROTOCOL is the Session transport name, not a URL")
        void defaultProtocolIsATransportName() {
            assertEquals("smtp", Constants.DEFAULT_PROTOCOL);
        }

        @Test
        @DisplayName("HEADER_MESSAGE_ID is the exact MIME header Jakarta Mail serialises")
        void messageIdHeaderName() {
            assertEquals("Message-ID", Constants.HEADER_MESSAGE_ID);
        }

        @Test
        @DisplayName("DELIM_COMMA is the separator used to split the recipient lists")
        void delimiterIsAComma() {
            assertEquals(",", Constants.DELIM_COMMA);
        }

        @Test
        @DisplayName("all four are public static final String, so javac inlines them into bundles")
        void fieldsAreCompileTimeConstants() throws Exception {
            for (String name : Set.of("TEXT_HTML", "DEFAULT_PROTOCOL", "HEADER_MESSAGE_ID", "DELIM_COMMA")) {
                Field field = Constants.class.getField(name);
                int modifiers = field.getModifiers();
                assertTrue(Modifier.isPublic(modifiers), name + " must stay public");
                assertTrue(Modifier.isStatic(modifiers), name + " must stay static");
                assertTrue(Modifier.isFinal(modifiers), name + " must stay final");
                assertEquals(String.class, field.getType());
            }
        }
    }

    @Nested
    @DisplayName("shape of the class")
    class Shape {

        @Test
        @DisplayName("the public surface is exactly the four documented constants")
        void noUndocumentedConstants() {
            Set<String> names = new HashSet<>();
            for (Field field : Constants.class.getDeclaredFields()) {
                if (Modifier.isPublic(field.getModifiers())) {
                    names.add(field.getName());
                }
            }
            assertEquals(Set.of("TEXT_HTML", "DEFAULT_PROTOCOL", "HEADER_MESSAGE_ID", "DELIM_COMMA"), names);
        }

        @Test
        @DisplayName("is not final, unlike com.adeptj.modules.commons.utils.Constants")
        void classIsNotFinalButHasASinglePrivateConstructor() throws Exception {
            assertFalse(Modifier.isFinal(Constants.class.getModifiers()));
            Constructor<Constants> constructor = Constants.class.getDeclaredConstructor();
            assertEquals(1, Constants.class.getDeclaredConstructors().length);
            assertTrue(Modifier.isPrivate(constructor.getModifiers()));
            // The private constructor has no guard, so reflection can still instantiate it.
            constructor.setAccessible(true);
            assertNotNull(constructor.newInstance());
        }
    }
}
