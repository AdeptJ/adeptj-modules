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

package com.adeptj.modules.security.core.credential;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the {@link Credential} contract.
 *
 * <p>{@link Credential} has behaviour: a single default {@code clear()} that does nothing. Every
 * implementation that does not override it therefore keeps its secret material intact after
 * {@code Authenticator#login} "cleared" the credential, which is what the tests below pin down.</p>
 */
@DisplayName("Credential")
class CredentialTest {

    /**
     * The bare minimum an implementor has to write: it does not override {@code clear()}.
     */
    private static final class PlainCredential implements Credential {

        private final StringBuilder secret = new StringBuilder("hunter2");

        private String secret() {
            return secret.toString();
        }
    }

    /**
     * An implementor that does the responsible thing.
     */
    private static final class SelfClearingCredential implements Credential {

        private final StringBuilder secret = new StringBuilder("hunter2");

        @Override
        public void clear() {
            secret.setLength(0);
        }

        private String secret() {
            return secret.toString();
        }
    }

    @Nested
    @DisplayName("#clear()")
    class Clear {

        @Test
        @DisplayName("is a do-nothing default, implementors keep their state")
        void defaultIsANoOp() {
            PlainCredential credential = new PlainCredential();
            credential.clear();
            assertEquals("hunter2", credential.secret());
        }

        @Test
        @DisplayName("can be called any number of times without failing")
        void defaultCanBeCalledRepeatedly() {
            PlainCredential credential = new PlainCredential();
            credential.clear();
            credential.clear();
            credential.clear();
            assertEquals("hunter2", credential.secret());
        }

        @Test
        @DisplayName("SUSPECTED BUG: nothing forces an implementor to wipe secrets, the default leaks them")
        void nonOverridingImplementorsLeakTheirSecret() {
            Credential credential = new PlainCredential();
            credential.clear();
            assertFalse(((PlainCredential) credential).secret().isEmpty(),
                    "the default clear() leaves the secret readable");
        }

        @Test
        @DisplayName("an overriding implementor does wipe its state")
        void overridingImplementorWipesTheSecret() {
            SelfClearingCredential credential = new SelfClearingCredential();
            credential.clear();
            assertEquals("", credential.secret());
        }
    }

    @Nested
    @DisplayName("implementations")
    class Implementations {

        @Test
        @DisplayName("UsernamePasswordCredential overrides clear(), BearerTokenCredential does not")
        void onlyThePasswordCredentialOverridesClear() {
            assertTrue(declaredMethodNames(UsernamePasswordCredential.class).contains("clear"),
                    "the password credential must wipe its char[]");
            assertFalse(declaredMethodNames(BearerTokenCredential.class).contains("clear"),
                    "the bearer credential relies on the do-nothing default");
        }

        @Test
        @DisplayName("Credential declares exactly one method and is not serializable")
        void interfaceIsMinimal() {
            assertEquals(1, Credential.class.getDeclaredMethods().length);
            assertFalse(Serializable.class.isAssignableFrom(Credential.class),
                    "a credential that can be serialized can end up in a session file or a cache");
        }

        @Test
        @DisplayName("Credential is an interface: implementors cannot be forced to be immutable")
        void credentialIsAPureInterface() {
            assertTrue(Credential.class.isInterface());
            assertEquals(0, Credential.class.getDeclaredFields().length);
        }

        private Set<String> declaredMethodNames(Class<?> type) {
            return Arrays.stream(type.getDeclaredMethods()).map(Method::getName).collect(Collectors.toSet());
        }
    }
}
