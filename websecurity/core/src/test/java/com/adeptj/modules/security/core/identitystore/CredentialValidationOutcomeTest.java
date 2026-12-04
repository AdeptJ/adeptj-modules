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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;

import static com.adeptj.modules.security.core.identitystore.CredentialValidationOutcome.INVALID_OUTCOME;
import static com.adeptj.modules.security.core.identitystore.CredentialValidationOutcome.NOT_VALIDATED_OUTCOME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link CredentialValidationOutcome}.
 *
 * <p>The outcome object is what an {@code IdentityStore} hands back to the authenticator, so the
 * fluent {@code withData} contract, the shared constants and the mutability of the data map are all
 * part of the security contract between an identity store and its callers.</p>
 */
@DisplayName("CredentialValidationOutcome")
class CredentialValidationOutcomeTest {

    private static final String STORE = "AdeptJ JdbcIdentityStore";

    @Nested
    @DisplayName("#CredentialValidationOutcome(Outcome)")
    class SingleArgumentConstructor {

        @ParameterizedTest(name = "outcome {0}")
        @EnumSource(CredentialValidationOutcome.Outcome.class)
        void keepsTheOutcomeAndNoStoreId(CredentialValidationOutcome.Outcome outcome) {
            CredentialValidationOutcome result = new CredentialValidationOutcome(outcome);
            assertSame(outcome, result.getOutcome());
            assertNull(result.getIdentityStoreId());
            assertTrue(result.getData().isEmpty());
        }

        @Test
        @DisplayName("no null check: an outcome without an Outcome is happily constructed")
        void nullOutcomeIsAccepted() {
            CredentialValidationOutcome result = new CredentialValidationOutcome(null);
            assertNull(result.getOutcome());
            assertNull(result.getIdentityStoreId());
        }
    }

    @Nested
    @DisplayName("#CredentialValidationOutcome(Outcome, String)")
    class TwoArgumentConstructor {

        @Test
        void keepsOutcomeAndStoreId() {
            CredentialValidationOutcome result =
                    new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.VALID, STORE);
            assertSame(CredentialValidationOutcome.Outcome.VALID, result.getOutcome());
            assertEquals(STORE, result.getIdentityStoreId());
        }

        @Test
        @DisplayName("a null store id is accepted")
        void nullStoreIdIsAccepted() {
            CredentialValidationOutcome result =
                    new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.VALID, null);
            assertNull(result.getIdentityStoreId());
        }

        @Test
        @DisplayName("an empty store name is kept verbatim, no trimming")
        void emptyStoreNameIsKept() {
            CredentialValidationOutcome result =
                    new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.INVALID, " ");
            assertEquals(" ", result.getIdentityStoreId());
        }
    }

    @Nested
    @DisplayName("#getData()")
    class GetData {

        @Test
        @DisplayName("is the live map, not a copy: callers can mutate the outcome behind the store's back")
        void returnsTheLiveMap() {
            CredentialValidationOutcome result = new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, STORE);
            Map<String, Object> seen = result.getData();
            seen.put("principal", "admin");
            assertEquals("admin", result.getData().get("principal"));
            assertSame(seen, result.getData());
        }

        @Test
        @DisplayName("accepts null keys and null values, it is a plain HashMap")
        void acceptsNulls() {
            CredentialValidationOutcome result = new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, STORE);
            result.getData().put(null, null);
            assertTrue(result.getData().containsKey(null));
            assertEquals(1, result.getData().size());
        }
    }

    @Nested
    @DisplayName("#withData(String, Object)")
    class WithData {

        @Test
        @DisplayName("is fluent: it returns the very same instance")
        void returnsTheSameInstance() {
            CredentialValidationOutcome result = new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, STORE);
            assertSame(result, result.withData("roles", "admin,editor"));
        }

        @Test
        @DisplayName("stores the value and can be chained")
        void storesTheValue() {
            CredentialValidationOutcome result = new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, STORE)
                    .withData("sub", "admin")
                    .withData("email", "admin@adeptj.com");
            assertEquals(2, result.getData().size());
            assertEquals("admin", result.getData().get("sub"));
            assertEquals("admin@adeptj.com", result.getData().get("email"));
        }

        @Test
        @DisplayName("a repeated key overwrites the previous value")
        void overwrites() {
            CredentialValidationOutcome result = new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, STORE)
                    .withData("roles", "reader")
                    .withData("roles", "admin");
            assertEquals("admin", result.getData().get("roles"));
            assertEquals(1, result.getData().size());
        }

        @Test
        @DisplayName("any Object value is accepted, including arrays and mutable collections")
        void acceptsAnyValueType() {
            Object[] groups = {"everyone", "admins"};
            CredentialValidationOutcome result = new CredentialValidationOutcome(
                    CredentialValidationOutcome.Outcome.VALID, STORE)
                    .withData("groups", groups)
                    .withData("count", 7);
            assertSame(groups, result.getData().get("groups"));
            assertEquals(7, result.getData().get("count"));
        }
    }

    @Nested
    @DisplayName("shared constants")
    class SharedConstants {

        @Test
        @DisplayName("INVALID_OUTCOME is an INVALID outcome with no identity store")
        void invalidOutcome() {
            assertSame(CredentialValidationOutcome.Outcome.INVALID, INVALID_OUTCOME.getOutcome());
            assertNull(INVALID_OUTCOME.getIdentityStoreId());
        }

        @Test
        @DisplayName("NOT_VALIDATED_OUTCOME is a NOT_VALIDATED outcome with no identity store")
        void notValidatedOutcome() {
            assertSame(CredentialValidationOutcome.Outcome.NOT_VALIDATED,
                    NOT_VALIDATED_OUTCOME.getOutcome());
            assertNull(NOT_VALIDATED_OUTCOME.getIdentityStoreId());
        }

        @Test
        @DisplayName("the two constants are distinct instances")
        void areDistinct() {
            assertNotSame(INVALID_OUTCOME, NOT_VALIDATED_OUTCOME);
        }

        @Test
        @DisplayName("SUSPECTED BUG: the shared constants carry a mutable data map that leaks across requests")
        void sharedConstantsAreMutable() {
            // AuthenticatorImpl#login hands these very instances to callers, and withData() writes
            // into a static HashMap that is shared by the whole JVM. Anything written here is
            // visible to every later caller, which is a cross-request data leak.
            assertTrue(INVALID_OUTCOME.getData().isEmpty());
            try {
                assertSame(INVALID_OUTCOME, INVALID_OUTCOME.withData("leaked", "admin"));
                assertEquals("admin", INVALID_OUTCOME.getData().get("leaked"));
            } finally {
                INVALID_OUTCOME.getData().clear();
                NOT_VALIDATED_OUTCOME.getData().clear();
            }
            assertTrue(INVALID_OUTCOME.getData().isEmpty(), "state restored for the other tests");
            assertTrue(NOT_VALIDATED_OUTCOME.getData().isEmpty(), "state restored for the other tests");
        }
    }

    @Nested
    @DisplayName("Outcome enum")
    class OutcomeEnum {

        @Test
        @DisplayName("has exactly the three documented states, in order")
        void values() {
            assertEquals(3, CredentialValidationOutcome.Outcome.values().length);
            assertSame(CredentialValidationOutcome.Outcome.NOT_VALIDATED,
                    CredentialValidationOutcome.Outcome.values()[0]);
            assertSame(CredentialValidationOutcome.Outcome.INVALID,
                    CredentialValidationOutcome.Outcome.values()[1]);
            assertSame(CredentialValidationOutcome.Outcome.VALID,
                    CredentialValidationOutcome.Outcome.values()[2]);
        }

        @ParameterizedTest(name = "{0} round trips through valueOf")
        @EnumSource(CredentialValidationOutcome.Outcome.class)
        void valueOfRoundTrips(CredentialValidationOutcome.Outcome outcome) {
            assertSame(outcome, CredentialValidationOutcome.Outcome.valueOf(outcome.name()));
        }

        @Test
        @DisplayName("an unknown state is not a valid outcome")
        void unknownState() {
            assertThrows(IllegalArgumentException.class,
                    () -> CredentialValidationOutcome.Outcome.valueOf("EXPIRED"));
        }
    }

    @Test
    @DisplayName("there is no equals(): outcomes must be compared through getOutcome()")
    void identityEqualityOnly() {
        CredentialValidationOutcome first =
                new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.VALID, STORE);
        CredentialValidationOutcome second =
                new CredentialValidationOutcome(CredentialValidationOutcome.Outcome.VALID, STORE);
        assertEquals(first.getOutcome(), second.getOutcome());
        assertEquals(first.getIdentityStoreId(), second.getIdentityStoreId());
        assertNotEquals(first, second, "two identical outcomes are not equal: identity semantics");
        assertSame(first, first.withData("k", "v"));
    }
}
