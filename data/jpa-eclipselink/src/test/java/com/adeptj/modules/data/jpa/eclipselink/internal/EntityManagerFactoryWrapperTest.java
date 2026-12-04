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

package com.adeptj.modules.data.jpa.eclipselink.internal;

import jakarta.persistence.Cache;
import jakarta.persistence.EntityGraph;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceUnitTransactionType;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.Query;
import jakarta.persistence.SchemaManager;
import jakarta.persistence.SynchronizationType;
import jakarta.persistence.TypedQueryReference;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.metamodel.Metamodel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.Invocation;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link EntityManagerFactoryWrapper}.
 *
 * <p>The wrapper is a guard object: every read operation must be forwarded untouched to the delegate
 * while {@link EntityManagerFactory#close()} must be refused so that consumer code cannot shut down a
 * container managed factory. The delegate is always a mock - no persistence unit is bootstrapped.</p>
 */
@DisplayName("EntityManagerFactoryWrapper")
class EntityManagerFactoryWrapperTest {

    private static final String CLOSE_MSG = "Managed EntityManagerFactory can't be closed by consumer code!";

    @Nested
    @DisplayName("#createEntityManager")
    class CreateEntityManager {

        @Test
        void noArgOverloadDelegates() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManager em = mock(EntityManager.class);
            when(delegate.createEntityManager()).thenReturn(em);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            assertSame(em, wrapper.createEntityManager());
            verify(delegate).createEntityManager();
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void mapOverloadPassesTheSameMapInstance() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManager em = mock(EntityManager.class);
            when(delegate.createEntityManager(any(Map.class))).thenReturn(em);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);
            Map props = Map.of("jakarta.persistence.lock.timeout", 1000L);

            assertSame(em, wrapper.createEntityManager(props));

            ArgumentCaptor<Map> captor = ArgumentCaptor.forClass(Map.class);
            verify(delegate).createEntityManager(captor.capture());
            assertSame(props, captor.getValue());
        }

        @ParameterizedTest(name = "synchronizationType={0}")
        @EnumSource(SynchronizationType.class)
        void synchronizationTypeOverload(SynchronizationType type) {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManager em = mock(EntityManager.class);
            when(delegate.createEntityManager(type)).thenReturn(em);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            assertSame(em, wrapper.createEntityManager(type));
            verify(delegate).createEntityManager(type);
        }

        @ParameterizedTest(name = "synchronizationType={0}")
        @EnumSource(SynchronizationType.class)
        @SuppressWarnings({"unchecked", "rawtypes"})
        void synchronizationTypeAndMapOverload(SynchronizationType type) {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManager em = mock(EntityManager.class);
            when(delegate.createEntityManager(any(SynchronizationType.class), any(Map.class))).thenReturn(em);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);
            Map props = Map.of("k", "v");

            assertSame(em, wrapper.createEntityManager(type, props));

            ArgumentCaptor<SynchronizationType> typeCaptor = ArgumentCaptor.forClass(SynchronizationType.class);
            ArgumentCaptor<Map> mapCaptor = ArgumentCaptor.forClass(Map.class);
            verify(delegate).createEntityManager(typeCaptor.capture(), mapCaptor.capture());
            assertSame(type, typeCaptor.getValue());
            assertSame(props, mapCaptor.getValue());
        }

        @Test
        @DisplayName("the four createEntityManager overloads are distinct: none delegates to another")
        @SuppressWarnings({"unchecked", "rawtypes"})
        void overloadsAreNotConfusedWithEachOther() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);
            EntityManager em = mock(EntityManager.class);
            when(delegate.createEntityManager()).thenReturn(em);

            assertSame(em, wrapper.createEntityManager());

            verify(delegate).createEntityManager();
            verify(delegate, never()).createEntityManager(any(Map.class));
            verify(delegate, never()).createEntityManager(any(SynchronizationType.class));
            verify(delegate, never()).createEntityManager(any(SynchronizationType.class), any(Map.class));
        }
    }

    @Nested
    @DisplayName("#close")
    class Close {

        @Test
        @DisplayName("closing the wrapper is refused with UnsupportedOperationException")
        void closeIsRefused() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            UnsupportedOperationException thrown = assertThrows(UnsupportedOperationException.class, wrapper::close);
            assertEquals(CLOSE_MSG, thrown.getMessage());
        }

        @Test
        @DisplayName("the managed factory is never closed as a side effect")
        void delegateIsNeverClosed() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            assertThrows(UnsupportedOperationException.class, wrapper::close);

            verify(delegate, never()).close();
            verifyNoMoreInteractions(delegate);
        }

        @Test
        @DisplayName("the refusal is repeatable and carries no cause")
        void refusalIsStable() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            for (int i = 0; i < 3; i++) {
                UnsupportedOperationException thrown =
                        assertThrows(UnsupportedOperationException.class, wrapper::close);
                assertEquals(CLOSE_MSG, thrown.getMessage());
                assertNull(thrown.getCause());
            }
            verifyNoInteractions(delegate);
        }
    }

    @Nested
    @DisplayName("state accessors delegate")
    class StateAccessors {

        @Test
        void isOpenForwardsBothPolarities() {
            EntityManagerFactory open = mock(EntityManagerFactory.class);
            when(open.isOpen()).thenReturn(true);
            assertTrue(new EntityManagerFactoryWrapper(open).isOpen());

            EntityManagerFactory closed = mock(EntityManagerFactory.class);
            when(closed.isOpen()).thenReturn(false);
            assertFalse(new EntityManagerFactoryWrapper(closed).isOpen());
        }

        @Test
        void getNameForwards() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.getName()).thenReturn("AdeptJ_PU");
            assertEquals("AdeptJ_PU", new EntityManagerFactoryWrapper(delegate).getName());
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void getPropertiesPassesTheSameMapInstance() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            Map props = Map.of("eclipselink.logging.level", "FINE");
            when(delegate.getProperties()).thenReturn(props);

            assertSame(props, new EntityManagerFactoryWrapper(delegate).getProperties());
        }

        @Test
        void getCriteriaBuilderForwards() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            when(delegate.getCriteriaBuilder()).thenReturn(cb);
            assertSame(cb, new EntityManagerFactoryWrapper(delegate).getCriteriaBuilder());
        }

        @Test
        void getMetamodelForwards() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            Metamodel metamodel = mock(Metamodel.class);
            when(delegate.getMetamodel()).thenReturn(metamodel);
            assertSame(metamodel, new EntityManagerFactoryWrapper(delegate).getMetamodel());
        }

        @Test
        void getCacheForwards() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            Cache cache = mock(Cache.class);
            when(delegate.getCache()).thenReturn(cache);
            assertSame(cache, new EntityManagerFactoryWrapper(delegate).getCache());
        }

        @Test
        void getPersistenceUnitUtilForwards() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            PersistenceUnitUtil util = mock(PersistenceUnitUtil.class);
            when(delegate.getPersistenceUnitUtil()).thenReturn(util);
            assertSame(util, new EntityManagerFactoryWrapper(delegate).getPersistenceUnitUtil());
        }

        @ParameterizedTest(name = "transactionType={0}")
        @EnumSource(PersistenceUnitTransactionType.class)
        void getTransactionTypeForwardsEveryConstant(PersistenceUnitTransactionType type) {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.getTransactionType()).thenReturn(type);
            assertEquals(type, new EntityManagerFactoryWrapper(delegate).getTransactionType());
        }

        @Test
        void getSchemaManagerForwards() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            SchemaManager schemaManager = mock(SchemaManager.class);
            when(delegate.getSchemaManager()).thenReturn(schemaManager);
            assertSame(schemaManager, new EntityManagerFactoryWrapper(delegate).getSchemaManager());
        }
    }

    @Nested
    @DisplayName("registration and lookup delegate")
    class RegistrationAndLookup {

        @Test
        void addNamedQueryPassesBothArgumentsUnchanged() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);
            Query query = mock(Query.class);

            wrapper.addNamedQuery("User.byContact", query);

            ArgumentCaptor<String> nameCaptor = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
            verify(delegate).addNamedQuery(nameCaptor.capture(), queryCaptor.capture());
            assertEquals("User.byContact", nameCaptor.getValue());
            assertSame(query, queryCaptor.getValue());
        }

        @ParameterizedTest(name = "name=''{0}''")
        @ValueSource(strings = {"", " ", "a.b.c", "User.FindAll"})
        void addNamedQueryForwardsAnyName(String name) {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            Query query = mock(Query.class);

            new EntityManagerFactoryWrapper(delegate).addNamedQuery(name, query);

            verify(delegate).addNamedQuery(name, query);
        }

        @Test
        @SuppressWarnings("unchecked")
        void addNamedEntityGraphPassesBothArgumentsUnchanged() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityGraph<Object> graph = mock(EntityGraph.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            wrapper.addNamedEntityGraph("User.graph", graph);

            ArgumentCaptor<EntityGraph<Object>> captor = ArgumentCaptor.forClass(EntityGraph.class);
            verify(delegate).addNamedEntityGraph(org.mockito.Mockito.eq("User.graph"), captor.capture());
            assertSame(graph, captor.getValue());
        }

        @Test
        <T> void unwrapForwardsTheClassAndReturnsTheDelegateResult() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.unwrap(String.class)).thenReturn("unwrapped");

            String result = new EntityManagerFactoryWrapper(delegate).unwrap(String.class);

            assertEquals("unwrapped", result);
            verify(delegate).unwrap(String.class);
        }

        @Test
        void unwrapOfTheWrapperTypeIsForwardedToo() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.unwrap(EntityManagerFactory.class)).thenReturn(delegate);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            assertSame(delegate, wrapper.unwrap(EntityManagerFactory.class));
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void getNamedQueriesForwardsTheResultType() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            Map named = Map.of("User.all", mock(TypedQueryReference.class));
            when(delegate.getNamedQueries(String.class)).thenReturn((Map) named);

            assertSame(named, new EntityManagerFactoryWrapper(delegate).getNamedQueries(String.class));
            verify(delegate).getNamedQueries(String.class);
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void getNamedEntityGraphsForwardsTheEntityType() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            Map named = Map.of("User.graph", mock(EntityGraph.class));
            when(delegate.getNamedEntityGraphs(Object.class)).thenReturn((Map) named);

            assertSame(named, new EntityManagerFactoryWrapper(delegate).getNamedEntityGraphs(Object.class));
            verify(delegate).getNamedEntityGraphs(Object.class);
        }
    }

    @Nested
    @DisplayName("transaction work is delegated verbatim")
    class TransactionWork {

        @Test
        @DisplayName("#runInTransaction hands the very same Consumer to the delegate")
        void runInTransactionPassesTheConsumerThrough() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);
            AtomicBoolean ran = new AtomicBoolean();
            Consumer<EntityManager> work = em -> ran.set(true);

            wrapper.runInTransaction(work);

            ArgumentCaptor<Consumer<EntityManager>> captor = ArgumentCaptor.captor();
            verify(delegate).runInTransaction(captor.capture());
            assertSame(work, captor.getValue());
            // the wrapper does not execute the work itself
            assertFalse(ran.get());
            // and the captured consumer is still functional
            captor.getValue().accept(mock(EntityManager.class));
            assertTrue(ran.get());
        }

        @Test
        @DisplayName("#callInTransaction returns whatever the delegate returns")
        void callInTransactionReturnsTheDelegateResult() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.callInTransaction(any())).thenReturn(42);

            Integer result = new EntityManagerFactoryWrapper(delegate).callInTransaction(em -> 42);

            assertEquals(42, result);
        }

        @Test
        @DisplayName("#callInTransaction passes the very same Function to the delegate")
        void callInTransactionPassesTheFunctionThrough() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);
            Function<EntityManager, String> work = em -> "done";

            wrapper.callInTransaction(work);

            ArgumentCaptor<Function<EntityManager, String>> captor = ArgumentCaptor.captor();
            verify(delegate).callInTransaction(captor.capture());
            assertSame(work, captor.getValue());
        }

        @Test
        @DisplayName("a null result from callInTransaction is not replaced")
        void callInTransactionPropagatesNull() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.callInTransaction(any())).thenReturn(null);

            assertNull(new EntityManagerFactoryWrapper(delegate).callInTransaction(em -> null));
        }

        @Test
        @DisplayName("an exception raised by the delegate is not swallowed by the wrapper")
        void callInTransactionPropagatesFailures() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            when(delegate.callInTransaction(any())).thenThrow(new IllegalStateException("rollback only"));

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> new EntityManagerFactoryWrapper(delegate).callInTransaction(em -> "x"));
            assertEquals("rollback only", thrown.getMessage());
        }

        @Test
        @DisplayName("an exception raised by runInTransaction is not swallowed either")
        void runInTransactionPropagatesFailures() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            org.mockito.Mockito.doThrow(new IllegalArgumentException("bad work"))
                    .when(delegate).runInTransaction(any());

            assertThrows(IllegalArgumentException.class,
                    () -> new EntityManagerFactoryWrapper(delegate).runInTransaction(em -> {
                    }));
        }
    }

    @Nested
    @DisplayName("delegate wiring")
    class DelegateWiring {

        @Test
        @DisplayName("the wrapper is itself an EntityManagerFactory")
        void wrapperIsAnEntityManagerFactory() {
            assertInstanceOf(EntityManagerFactory.class,
                    new EntityManagerFactoryWrapper(mock(EntityManagerFactory.class)));
        }

        @Test
        @DisplayName("the @NotNull annotation is documentation only: a null delegate is accepted")
        void nullDelegateIsAcceptedAtConstructionTime() {
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(null);
            assertInstanceOf(EntityManagerFactory.class, wrapper);
        }

        @Test
        @DisplayName("...but every read then fails with NullPointerException")
        void nullDelegateFailsOnUse() {
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(null);
            assertThrows(NullPointerException.class, wrapper::createEntityManager);
            assertThrows(NullPointerException.class, wrapper::isOpen);
            assertThrows(NullPointerException.class, wrapper::getName);
        }

        @Test
        @DisplayName("close() still refuses even with a null delegate")
        void closeRefusalDoesNotDependOnTheDelegate() {
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(null);
            assertEquals(CLOSE_MSG,
                    assertThrows(UnsupportedOperationException.class, wrapper::close).getMessage());
        }

        @Test
        @DisplayName("no interaction happens with the delegate until the wrapper is used")
        void mocksHaveNoInteractionsBeforeTheCall() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            new EntityManagerFactoryWrapper(delegate);
            verifyNoInteractions(delegate);
        }

        @Test
        @DisplayName("each wrapper call reaches only the method that was invoked")
        void singleMethodPerCall() {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            wrapper.isOpen();

            verify(delegate).isOpen();
            verifyNoMoreInteractions(delegate);
        }
    }

    @Nested
    @DisplayName("delegation table")
    class DelegationTable {

        @ParameterizedTest(name = "{0} reaches the delegate exactly once")
        @ValueSource(strings = {"createEntityManager", "getCriteriaBuilder", "getMetamodel", "getCache",
                "getPersistenceUnitUtil", "getTransactionType", "getSchemaManager", "getProperties", "getName"})
        void everyNoArgAccessorReachesTheDelegateOnce(String method) {
            EntityManagerFactory delegate = mock(EntityManagerFactory.class);
            EntityManagerFactory wrapper = new EntityManagerFactoryWrapper(delegate);

            invokeNoArg(wrapper, method);

            Collection<Invocation> invocations = mockingDetails(delegate).getInvocations();
            assertEquals(1, invocations.size(), invocations.toString());
            assertEquals(method, invocations.iterator().next().getMethod().getName());
        }

        private void invokeNoArg(EntityManagerFactory emf, String method) {
            switch (method) {
                case "createEntityManager" -> emf.createEntityManager();
                case "getCriteriaBuilder" -> emf.getCriteriaBuilder();
                case "getMetamodel" -> emf.getMetamodel();
                case "getCache" -> emf.getCache();
                case "getPersistenceUnitUtil" -> emf.getPersistenceUnitUtil();
                case "getTransactionType" -> emf.getTransactionType();
                case "getSchemaManager" -> emf.getSchemaManager();
                case "getProperties" -> emf.getProperties();
                case "getName" -> emf.getName();
                default -> throw new IllegalArgumentException("unknown method " + method);
            }
        }
    }
}
