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

package com.adeptj.modules.data.jpa.util;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link Transactions}.
 *
 * <p>{@code getTransaction()} is called several times by the code under test, so the transaction
 * stub is shared via a lenient setting rather than re-stubbed per branch.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Transactions")
class TransactionsTest {

    @Mock
    private EntityManager em;

    @Mock
    private EntityTransaction tx;

    @BeforeEach
    void wireTransaction() {
        when(em.getTransaction()).thenReturn(tx);
    }

    @Nested
    @DisplayName("#markRollback")
    class MarkRollback {

        @Test
        @DisplayName("an active, not-yet-rollback-only transaction is marked")
        void marksAnActiveTransaction() {
            when(tx.isActive()).thenReturn(true);
            when(tx.getRollbackOnly()).thenReturn(false);

            Transactions.markRollback(em);

            verify(tx).setRollbackOnly();
        }

        @Test
        @DisplayName("an inactive transaction is left alone")
        void ignoresInactiveTransaction() {
            when(tx.isActive()).thenReturn(false);

            Transactions.markRollback(em);

            verify(tx, never()).setRollbackOnly();
        }

        @Test
        @DisplayName("an already rollback-only transaction is not marked again")
        void doesNotMarkTwice() {
            when(tx.isActive()).thenReturn(true);
            when(tx.getRollbackOnly()).thenReturn(true);

            Transactions.markRollback(em);

            verify(tx, never()).setRollbackOnly();
        }

        @Test
        void aNullEntityManagerIsRejected() {
            assertThrows(NullPointerException.class, () -> Transactions.markRollback(null));
        }
    }

    @Nested
    @DisplayName("#rollback")
    class Rollback {

        @Test
        @DisplayName("an active rollback-only transaction is rolled back")
        void rollsBackMarkedTransaction() {
            when(tx.isActive()).thenReturn(true);
            when(tx.getRollbackOnly()).thenReturn(true);

            Transactions.rollback(em);

            verify(tx).rollback();
        }

        @Test
        @DisplayName("an active but clean transaction is NOT rolled back")
        void doesNotRollBackCleanTransaction() {
            when(tx.isActive()).thenReturn(true);
            when(tx.getRollbackOnly()).thenReturn(false);

            Transactions.rollback(em);

            verify(tx, never()).rollback();
        }

        @Test
        @DisplayName("an inactive transaction is not rolled back")
        void doesNotRollBackInactiveTransaction() {
            when(tx.isActive()).thenReturn(false);

            Transactions.rollback(em);

            verify(tx, never()).rollback();
        }

        @Test
        @DisplayName("a failure during rollback is swallowed and logged")
        void swallowsRollbackFailure() {
            when(tx.isActive()).thenReturn(true);
            when(tx.getRollbackOnly()).thenReturn(true);
            org.mockito.Mockito.doThrow(new IllegalStateException("no longer active")).when(tx).rollback();

            assertDoesNotThrow(() -> Transactions.rollback(em));
            verify(tx).rollback();
        }

        @Test
        void aNullEntityManagerIsRejected() {
            assertThrows(NullPointerException.class, () -> Transactions.rollback(null));
        }
    }

    @Test
    @DisplayName("a manager with no transaction reference propagates NPE from the short-circuit check")
    void managerWithoutTransactionReference() {
        EntityManager bare = org.mockito.Mockito.mock(EntityManager.class);
        verifyNoInteractions(tx);
        assertThrows(NullPointerException.class, () -> Transactions.markRollback(bare));
    }
}
