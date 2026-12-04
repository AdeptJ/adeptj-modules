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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link Constants}.
 *
 * <p>These values are used to build OSGi LDAP filters, charset names and digest algorithm names, so
 * their exact spelling is part of the contract and is pinned here.</p>
 */
@DisplayName("Constants")
class ConstantsTest {

    private static final Set<String> DECLARED =
            Set.of("EQ", "COMMA", "ASTERISK", "UTF8", "SHA_256");

    @Test
    @DisplayName("is final with a private constructor, but that constructor has no guard")
    void isATailoredUtilityClass() throws Exception {
        assertTrue(Modifier.isFinal(Constants.class.getModifiers()));
        Constructor<Constants> constructor = Constants.class.getDeclaredConstructor();
        assertTrue(Modifier.isPrivate(constructor.getModifiers()));
        // Unlike most AdeptJ utility classes this private constructor does not throw, so reflection
        // can still create an instance. Pinned as-is rather than as an expectation.
        constructor.setAccessible(true);
        assertNotNull(constructor.newInstance());
    }

    @ParameterizedTest(name = "{0} is \"{1}\"")
    @CsvSource({
            "EQ, =",
            "COMMA, ','",
            "ASTERISK, *",
            "UTF8, UTF-8",
            "SHA_256, SHA-256",
    })
    @DisplayName("every delimiter and algorithm name keeps its published value")
    void constantValuesArePinned(String field, String expected) throws Exception {
        assertEquals(expected, Constants.class.getField(field).get(null));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"EQ", "COMMA", "ASTERISK", "UTF8", "SHA_256"})
    @DisplayName("all fields are public static final String, so javac inlines them into consumers")
    void fieldsAreCompileTimeConstants(String field) throws Exception {
        Field declared = Constants.class.getField(field);
        int modifiers = declared.getModifiers();
        assertTrue(Modifier.isPublic(modifiers), field + " must stay public");
        assertTrue(Modifier.isStatic(modifiers), field + " must stay static");
        assertTrue(Modifier.isFinal(modifiers), field + " must stay final");
        assertEquals(String.class, declared.getType());
        // Being a final String initialised with a literal makes each of these a constant expression:
        // javac copies the value into the consumer's class file, so upgrading this class alone can
        // never change an already-compiled bundle.
    }

    @Test
    @DisplayName("the public surface is exactly the documented five constants")
    void noUndocumentedConstants() {
        Set<String> names = new HashSet<>();
        for (Field field : Constants.class.getDeclaredFields()) {
            if (Modifier.isPublic(field.getModifiers())) {
                names.add(field.getName());
            }
        }
        assertEquals(DECLARED, names);
    }

    @Test
    @DisplayName("the private constructor is the only declared one")
    void hasExactlyOneConstructor() {
        assertEquals(1, Constants.class.getDeclaredConstructors().length);
    }

    @Test
    @DisplayName("the two named constants are usable by the JDK APIs they are handed to")
    void namedConstantsAreValidSdkNames() throws NoSuchAlgorithmException {
        assertEquals("UTF-8", Charset.forName(Constants.UTF8).name());
        MessageDigest.getInstance(Constants.SHA_256);
    }
}
