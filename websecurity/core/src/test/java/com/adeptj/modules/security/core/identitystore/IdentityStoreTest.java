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

package com.adeptj.modules.security.core.identitystore;

import com.adeptj.modules.security.core.credential.BearerTokenCredential;
import com.adeptj.modules.security.core.credential.Credential;
import com.adeptj.modules.security.core.credential.UsernamePasswordCredential;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Tests for the default methods of the {@link IdentityStore} contract.
 *
 * <p>{@code AuthenticatorImpl} sorts the bound stores by {@code getPriority()} (highest first) and
 * an implementation that does not override anything therefore ends up last in the chain with its
 * class name as its label. Both defaults shape authentication order and operator visible messages.</p>
 */
@DisplayName("IdentityStore")
class IdentityStoreTest {

    /**
     * A store that implements nothing but the two abstract methods.
     */
    private static final class BareStore implements IdentityStore {

        @Override
        public boolean canValidate(Credential credential) {
            return credential instanceof UsernamePasswordCredential;
        }

        @Override
        public CredentialValidationOutcome validate(Credential credential) {
            return new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.VALID, getName());
        }
    }

    private static final class CustomStore implements IdentityStore {

        private final int priority;

        private final String name;

        private CustomStore(int priority, String name) {
            this.priority = priority;
            this.name = name;
        }

        @Override
        public int getPriority() {
            return this.priority;
        }

        @Override
        public String getName() {
            return this.name;
        }

        @Override
        public boolean canValidate(Credential credential) {
            return false;
        }

        @Override
        public CredentialValidationOutcome validate(Credential credential) {
            return CredentialValidationOutcome.INVALID_OUTCOME;
        }
    }

    @Nested
    @DisplayName("#getPriority()")
    class GetPriority {

        @Test
        @DisplayName("defaults to DEFAULT_PRIORITY, which is zero")
        void defaultIsZero() {
            assertEquals(0, IdentityStore.DEFAULT_PRIORITY);
            assertEquals(IdentityStore.DEFAULT_PRIORITY, new BareStore().getPriority());
        }

        @ParameterizedTest(name = "priority {0} is returned unchanged")
        @CsvSource({"-100", "-1", "0", "1", "100", "2147483647", "-2147483648"})
        void overridesAreReturnedVerbatim(int priority) {
            assertEquals(priority, new CustomStore(priority, "store").getPriority());
        }

        @Test
        @DisplayName("DEFAULT_PRIORITY is a public static final int")
        void constantShape() throws NoSuchFieldException {
            Field field = IdentityStore.class.getField("DEFAULT_PRIORITY");
            assertEquals(int.class, field.getType());
            int modifiers = field.getModifiers();
            assertTrue(Modifier.isPublic(modifiers));
            assertTrue(Modifier.isStatic(modifiers));
            assertTrue(Modifier.isFinal(modifiers));
        }

        @Test
        @DisplayName("a default priority store loses against any store that sets one")
        void defaultLosesAgainstAnyExplicitPriority() {
            assertTrue(new CustomStore(1, "custom").getPriority() > new BareStore().getPriority());
            assertTrue(new CustomStore(-1, "custom").getPriority() < new BareStore().getPriority());
        }
    }

    @Nested
    @DisplayName("#getName()")
    class GetName {

        @Test
        @DisplayName("defaults to the implementation class name")
        void defaultIsTheClassName() {
            assertEquals(BareStore.class.getName(), new BareStore().getName());
        }

        @Test
        @DisplayName("the default name is stable across instances")
        void stableAcrossInstances() {
            assertEquals(new BareStore().getName(), new BareStore().getName());
        }

        @Test
        @DisplayName("an anonymous implementation ends up with an operator unreadable name")
        void anonymousImplementationsGetAnOpaqueName() {
            IdentityStore anonymous = new IdentityStore() {
                @Override
                public boolean canValidate(Credential credential) {
                    return false;
                }

                @Override
                public CredentialValidationOutcome validate(Credential credential) {
                    return CredentialValidationOutcome.INVALID_OUTCOME;
                }
            };
            assertTrue(anonymous.getName().contains("$"), anonymous.getName());
            assertFalse(BareStore.class.getName().equals(anonymous.getName()));
        }

        @ParameterizedTest(name = "name \"{0}\" is returned verbatim")
        @CsvSource(delimiter = '|', value = {
                "AdeptJ JdbcIdentityStore",
                "github-oauth",
                "store with spaces"
        })
        void overridesAreReturnedVerbatim(String name) {
            assertEquals(name, new CustomStore(0, name).getName());
        }
    }

    @Nested
    @DisplayName("abstract contract")
    class AbstractContract {

        @Test
        @DisplayName("canValidate and validate are the only abstract methods")
        void twoAbstractMethods() {
            Set<String> abstracts = Arrays.stream(IdentityStore.class.getDeclaredMethods())
                    .filter(m -> Modifier.isAbstract(m.getModifiers()))
                    .map(Method::getName)
                    .collect(Collectors.toSet());
            assertEquals(Set.of("canValidate", "validate"), abstracts);
        }

        @Test
        @DisplayName("getPriority and getName are defaults, implementors may ignore them")
        void twoDefaultMethods() {
            Set<String> defaults = Arrays.stream(IdentityStore.class.getDeclaredMethods())
                    .filter(m -> !Modifier.isAbstract(m.getModifiers()))
                    .map(Method::getName)
                    .collect(Collectors.toSet());
            assertEquals(Set.of("getPriority", "getName"), defaults);
        }

        @Test
        @DisplayName("a bare store accepts password credentials and reports its own name in the outcome")
        void bareStoreBehaviour() {
            BareStore store = new BareStore();
            assertTrue(store.canValidate(mock(UsernamePasswordCredential.class)));
            assertFalse(store.canValidate(mock(BearerTokenCredential.class)));
            assertFalse(store.canValidate(mock(Credential.class)));

            CredentialValidationOutcome outcome = store.validate(mock(UsernamePasswordCredential.class));
            assertEquals(CredentialValidationOutcome.Outcome.VALID, outcome.getOutcome());
            assertEquals(BareStore.class.getName(), outcome.getIdentityStoreId());
        }

        @Test
        @DisplayName("a custom store refuses everything and hands back the shared INVALID constant")
        void customStoreBehaviour() {
            CustomStore store = new CustomStore(5, "refusing-store");
            Credential credential = mock(Credential.class);
            assertFalse(store.canValidate(credential));
            assertSame(CredentialValidationOutcome.INVALID_OUTCOME, store.validate(credential));
        }
    }
}
