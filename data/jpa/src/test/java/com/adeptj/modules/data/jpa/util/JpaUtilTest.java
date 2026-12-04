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

import com.adeptj.modules.data.jpa.query.InParam;
import com.adeptj.modules.data.jpa.query.NamedParam;
import com.adeptj.modules.data.jpa.query.PositionalParam;
import com.adeptj.modules.data.jpa.query.QueryParam;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.ParameterMode;
import jakarta.persistence.Query;
import jakarta.persistence.StoredProcedureQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JpaUtil}. Everything JPA is mocked: no persistence unit is started.
 */
@DisplayName("JpaUtil")
class JpaUtilTest {

    @Nested
    @DisplayName("#createEntityManager")
    class CreateEntityManager {

        @Test
        void delegatesToTheFactory() {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            EntityManager em = mock(EntityManager.class);
            when(factory.createEntityManager()).thenReturn(em);
            assertSame(em, JpaUtil.createEntityManager(factory));
        }

        @Test
        void aNullFactoryIsRejected() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> JpaUtil.createEntityManager(null));
            assertEqualsMessage(thrown, "EntityManagerFactory can't be null!!");
        }
    }

    @Nested
    @DisplayName("#closeEntityManager")
    class CloseEntityManager {

        @Test
        void closesAnOpenManager() {
            EntityManager em = mock(EntityManager.class);
            when(em.isOpen()).thenReturn(true);
            JpaUtil.closeEntityManager(em);
            verify(em).close();
        }

        @Test
        void anAlreadyClosedManagerIsNotClosedAgain() {
            EntityManager em = mock(EntityManager.class);
            when(em.isOpen()).thenReturn(false);
            JpaUtil.closeEntityManager(em);
            verify(em, never()).close();
        }

        @Test
        void nullIsIgnored() {
            JpaUtil.closeEntityManager(null);
        }

        @Test
        @DisplayName("a failure while closing is swallowed and logged")
        void closeFailureIsSwallowed() {
            EntityManager em = mock(EntityManager.class);
            when(em.isOpen()).thenReturn(true);
            doThrow(new IllegalStateException("closed concurrently")).when(em).close();
            JpaUtil.closeEntityManager(em);
            verify(em).close();
        }
    }

    @Nested
    @DisplayName("#closeEntityManagerFactory")
    class CloseEntityManagerFactory {

        @Test
        void closesAnOpenFactory() {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            when(factory.isOpen()).thenReturn(true);
            JpaUtil.closeEntityManagerFactory(factory);
            verify(factory).close();
        }

        @Test
        void anAlreadyClosedFactoryIsNotClosedAgain() {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            when(factory.isOpen()).thenReturn(false);
            JpaUtil.closeEntityManagerFactory(factory);
            verify(factory, never()).close();
        }

        @Test
        void nullIsIgnored() {
            JpaUtil.closeEntityManagerFactory(null);
        }

        @Test
        @DisplayName("a failure while closing is swallowed and logged")
        void closeFailureIsSwallowed() {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            when(factory.isOpen()).thenReturn(true);
            doThrow(new IllegalStateException("already closed")).when(factory).close();
            JpaUtil.closeEntityManagerFactory(factory);
            verify(factory).close();
        }
    }

    @Nested
    @DisplayName("#bindQueryParams")
    class BindQueryParams {

        @Test
        void bindsNamedParameters() {
            Query query = mock(Query.class);
            JpaUtil.bindQueryParams(query, new NamedParam("email", "a@b.com"));
            verify(query).setParameter("email", "a@b.com");
        }

        @Test
        void bindsPositionalParameters() {
            Query query = mock(Query.class);
            JpaUtil.bindQueryParams(query, new PositionalParam(1, "John"));
            verify(query).setParameter(1, "John");
        }

        @Test
        void bindsAMixOfNamedAndPositionalParameters() {
            Query query = mock(Query.class);
            JpaUtil.bindQueryParams(query,
                    new NamedParam("name", "John"),
                    new PositionalParam(2, 10L),
                    new NamedParam("id", 3L));
            verify(query).setParameter("name", "John");
            verify(query).setParameter(2, 10L);
            verify(query).setParameter("id", 3L);
        }

        @Test
        @SuppressWarnings("unchecked")
        void aNullParamArrayIsLoggedAndIgnored() {
            Query query = mock(Query.class);
            JpaUtil.bindQueryParams(query, (QueryParam[]) null);
            verifyNoInteractions(query);
        }

        @Test
        void noParametersIsANoOp() {
            Query query = mock(Query.class);
            JpaUtil.bindQueryParams(query);
            verifyNoInteractions(query);
        }

        @Test
        @DisplayName("a custom QueryParam that is neither named nor positional is skipped")
        void unknownQueryParamKindIsIgnored() {
            Query query = mock(Query.class);
            QueryParam custom = () -> "value";
            JpaUtil.bindQueryParams(query, custom);
            verifyNoInteractions(query);
        }

        @Test
        @DisplayName("a null element inside the array is silently skipped")
        void nullElementIsSkipped() {
            Query query = mock(Query.class);
            // the loop uses instanceof pattern matching, which is null-safe, so a null entry is ignored
            JpaUtil.bindQueryParams(query, new NamedParam("name", "John"), null);
            verify(query).setParameter("name", "John");
            verifyNoMoreInteractions(query);
        }
    }

    @Nested
    @DisplayName("#bindStoredProcedureInParams")
    class BindStoredProcedureInParams {

        @Test
        void registersAndSetsEachInParameter() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            // the utility chains registerStoredProcedureParameter(..).setParameter(..), so the
            // registration call must hand back the same query instance
            when(query.registerStoredProcedureParameter("n1", Integer.class, ParameterMode.IN)).thenReturn(query);

            JpaUtil.bindStoredProcedureInParams(query, new InParam("n1", 1, Integer.class));

            verify(query).registerStoredProcedureParameter("n1", Integer.class, ParameterMode.IN);
            verify(query).setParameter("n1", 1);
        }

        @Test
        void handlesSeveralInParameters() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(query.registerStoredProcedureParameter("n1", Integer.class, ParameterMode.IN)).thenReturn(query);
            when(query.registerStoredProcedureParameter("n2", String.class, ParameterMode.IN)).thenReturn(query);

            JpaUtil.bindStoredProcedureInParams(query,
                    new InParam("n1", 1, Integer.class),
                    new InParam("n2", "two", String.class));

            verify(query).registerStoredProcedureParameter("n1", Integer.class, ParameterMode.IN);
            verify(query).registerStoredProcedureParameter("n2", String.class, ParameterMode.IN);
            verify(query).setParameter("n1", 1);
            verify(query).setParameter("n2", "two");
        }

        @Test
        @DisplayName("the chained call would NPE if registration returned null")
        void nullRegistrationResultPropagatesNpe() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            assertThrows(NullPointerException.class,
                    () -> JpaUtil.bindStoredProcedureInParams(query, new InParam("n1", 1, Integer.class)));
        }

        @Test
        @SuppressWarnings("unchecked")
        void aNullParamArrayIsLoggedAndIgnored() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            JpaUtil.bindStoredProcedureInParams(query, (InParam[]) null);
            verifyNoInteractions(query);
        }

        @Test
        void noParametersIsANoOp() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            JpaUtil.bindStoredProcedureInParams(query);
            verifyNoInteractions(query);
        }
    }

    @Nested
    @DisplayName("#bindNamedStoredProcedureInParams")
    class BindNamedStoredProcedureInParams {

        @Test
        void onlySetsParametersWithoutRegisteringThem() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            JpaUtil.bindNamedStoredProcedureInParams(query, new InParam("n1", 7, Integer.class));
            verify(query).setParameter("n1", 7);
            verify(query, never()).registerStoredProcedureParameter(any(), any(), any());
        }

        @Test
        void handlesSeveralParameters() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            JpaUtil.bindNamedStoredProcedureInParams(query,
                    new InParam("a", 1, Integer.class),
                    new InParam("b", 2, Integer.class));
            verify(query).setParameter(eq("a"), eq(1));
            verify(query).setParameter(eq("b"), eq(2));
        }

        @Test
        @SuppressWarnings("unchecked")
        void aNullParamArrayIsLoggedAndIgnored() {
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            JpaUtil.bindNamedStoredProcedureInParams(query, (InParam[]) null);
            verifyNoInteractions(query);
        }
    }

    /**
     * Small helper so the message assertions read clearly.
     */
    private static void assertEqualsMessage(RuntimeException thrown, String expected) {
        org.junit.jupiter.api.Assertions.assertEquals(expected, thrown.getMessage());
    }
}
