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

package com.adeptj.modules.security.oauth;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link Constants}.
 *
 * <p>These keys are the Dictionary that ConfigurationAdmin hands to the OAuth factory PID, so they
 * are read by operators writing JSON/XML configuration by hand. The literals are the contract.</p>
 */
@DisplayName("Constants")
class ConstantsTest {

    @Nested
    @DisplayName("configuration keys")
    class ConfigurationKeys {

        @ParameterizedTest(name = "{0} = \"{1}\"")
        @CsvSource(delimiter = '|', value = {
                "CFG_KEY_PROVIDER_NAME|provider.name",
                "CFG_KEY_CLIENT_ID|client.id",
                "CFG_KEY_CLIENT_SECRET|client.secret",
                "CFG_KEY_REDIRECT_URI|redirect.uri",
                "CFG_KEY_SCOPES|scopes",
                "CFG_KEY_DEBUG_OAUTH2_REQ|debug.oauth2.request"
        })
        void everyKeyHasItsDocumentedValue(String name, String expected) throws ReflectiveOperationException {
            Field field = Constants.class.getDeclaredField(name);
            assertEquals(expected, field.get(null), name);
            assertEquals(String.class, field.getType(), name);
            int modifiers = field.getModifiers();
            assertTrue(Modifier.isPublic(modifiers), name);
            assertTrue(Modifier.isStatic(modifiers), name);
            assertTrue(Modifier.isFinal(modifiers), name);
        }

        @Test
        @DisplayName("the client id and the client secret keys are distinct")
        void secretAndIdKeysDiffer() {
            assertEquals("client.id", Constants.CFG_KEY_CLIENT_ID);
            assertEquals("client.secret", Constants.CFG_KEY_CLIENT_SECRET);
            assertNotEquals(Constants.CFG_KEY_CLIENT_ID, Constants.CFG_KEY_CLIENT_SECRET,
                    "one typo in a configuration file must not silently set the secret instead of the id");
        }

        @Test
        @DisplayName("every key is a non blank, lower case, dotted name and all six are unique")
        void keysAreWellFormedAndUnique() throws IllegalAccessException {
            Set<String> keys = new HashSet<>();
            for (Field field : Constants.class.getDeclaredFields()) {
                String key = (String) field.get(null);
                assertNotNull(key, field.getName());
                assertTrue(StringUtils.isNotBlank(key), field.getName() + " must not be blank");
                assertEquals(key, key.trim().toLowerCase(Locale.ROOT), field.getName());
                assertTrue(keys.add(key), "duplicated key " + key);
            }
            assertEquals(6, keys.size());
        }
    }

    @Test
    @DisplayName("is a final utility class with a single private constructor")
    void isAUtilityClass() {
        assertTrue(Modifier.isFinal(Constants.class.getModifiers()));
        Constructor<?>[] constructors = Constants.class.getDeclaredConstructors();
        assertEquals(1, constructors.length);
        assertTrue(Modifier.isPrivate(constructors[0].getModifiers()));
    }
}
