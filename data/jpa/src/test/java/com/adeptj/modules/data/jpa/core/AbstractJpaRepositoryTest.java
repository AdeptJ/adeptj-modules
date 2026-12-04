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

package com.adeptj.modules.data.jpa.core;

import com.adeptj.modules.data.jpa.SampleEntity;
import com.adeptj.modules.data.jpa.criteria.ConstructorCriteria;
import com.adeptj.modules.data.jpa.criteria.DeleteCriteria;
import com.adeptj.modules.data.jpa.criteria.ReadCriteria;
import com.adeptj.modules.data.jpa.criteria.TupleCriteria;
import com.adeptj.modules.data.jpa.criteria.UpdateCriteria;
import com.adeptj.modules.data.jpa.exception.JpaException;
import com.adeptj.modules.data.jpa.query.InParam;
import com.adeptj.modules.data.jpa.query.NamedParam;
import com.adeptj.modules.data.jpa.query.OutParam;
import com.adeptj.modules.data.jpa.query.PositionalParam;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.NoResultException;
import jakarta.persistence.ParameterMode;
import jakarta.persistence.PersistenceUnitUtil;
import jakarta.persistence.Query;
import jakarta.persistence.StoredProcedureQuery;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaDelete;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.CriteriaUpdate;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AbstractJpaRepository}.
 *
 * <p>Every JPA object is a Mockito mock - no persistence unit is started. The {@link EntityTransaction}
 * mock simulates the rollback-only flag, which is what makes the mark-rollback-then-rollback sequence
 * performed in every {@code finally} block observable here.</p>
 */
@DisplayName("AbstractJpaRepository")
class AbstractJpaRepositoryTest {

    private static final String FACTORY_MISSING = "EntityManagerFactory is null!!";

    /**
     * The abstract class declares no abstract method, so an empty subclass is a usable repository.
     */
    private static final class SampleRepository extends AbstractJpaRepository<SampleEntity, Long> {
    }

    private EntityManagerFactory entityManagerFactory;

    private EntityManager em;

    private EntityTransaction tx;

    private AtomicBoolean rollbackOnly;

    private SampleRepository repository;

    @BeforeEach
    void setUp() {
        this.entityManagerFactory = mock(EntityManagerFactory.class);
        this.em = mock(EntityManager.class);
        this.tx = mock(EntityTransaction.class);
        this.rollbackOnly = new AtomicBoolean(false);
        this.repository = new SampleRepository();
        this.repository.setEntityManagerFactory(this.entityManagerFactory);
    }

    /**
     * Stubs the plumbing every repository operation needs: an open EntityManager plus a live
     * transaction whose rollback-only flag behaves like a real one.
     */
    private void givenOpenEntityManager() {
        when(this.entityManagerFactory.createEntityManager()).thenReturn(this.em);
        when(this.em.isOpen()).thenReturn(true);
        when(this.em.getTransaction()).thenReturn(this.tx);
        when(this.tx.isActive()).thenReturn(true);
        when(this.tx.getRollbackOnly()).thenAnswer(invocation -> this.rollbackOnly.get());
        lenient().doAnswer(invocation -> this.rollbackOnly.compareAndSet(false, true))
                .when(this.tx).setRollbackOnly();
    }

    private SampleEntity entity() {
        SampleEntity entity = new SampleEntity();
        entity.setId(1L);
        entity.setName("AdeptJ");
        return entity;
    }

    @Nested
    @DisplayName("wiring")
    class Wiring {

        @Test
        @DisplayName("getLogger() is named after the concrete subclass")
        void loggerIsNamedAfterSubclass() {
            Logger logger = new SampleRepository().getLogger();
            assertEquals(SampleRepository.class.getName(), logger.getName());
        }

        @Test
        @DisplayName("without an EntityManagerFactory every operation fails with the same message")
        void everyOperationNeedsTheFactory() {
            SampleRepository bare = new SampleRepository();

            assertEquals(FACTORY_MISSING, assertThrows(IllegalStateException.class,
                    () -> bare.insert(entity())).getMessage());

            assertThrows(IllegalStateException.class, () -> bare.update(entity()));
            assertThrows(IllegalStateException.class, () -> bare.findById(SampleEntity.class, 1L));
            assertThrows(IllegalStateException.class, () -> bare.findAll(SampleEntity.class));
            assertThrows(IllegalStateException.class, () -> bare.countByCriteria(SampleEntity.class));
            assertThrows(IllegalStateException.class, () -> bare.delete(SampleEntity.class, 1L));
            assertThrows(IllegalStateException.class, () -> bare.deleteAll(SampleEntity.class));
            assertThrows(IllegalStateException.class, () -> bare.deleteByJpaNamedQuery("x"));
            assertThrows(IllegalStateException.class, () -> bare.countByNamedQuery("x"));
            assertThrows(IllegalStateException.class, () -> bare.findByNamedQuery(String.class, "x"));
            assertThrows(IllegalStateException.class,
                    () -> bare.doWithEntityManager(Function.identity(), false));
            assertThrows(IllegalStateException.class, () -> bare.findByNamedStoredProcedure("x"));
            assertThrows(IllegalStateException.class,
                    () -> bare.findByStoredProcedure(String.class, "x"));
            assertThrows(IllegalStateException.class,
                    () -> bare.executeNamedStoredProcedure("x", List.of(), "o"));
            assertThrows(IllegalStateException.class,
                    () -> bare.executeStoredProcedure("x", List.of(), new OutParam("o", String.class)));
            assertThrows(IllegalStateException.class, () -> bare.updateByCriteria(
                    UpdateCriteria.builder(SampleEntity.class).addUpdateAttribute("name", "x").build()));
            assertThrows(IllegalStateException.class, () -> bare.deleteByCriteria(
                    DeleteCriteria.builder(SampleEntity.class).addCriteriaAttribute("id", 1L).build()));
        }

        @Test
        @DisplayName("a EntityManager that reports itself closed is never closed again")
        void alreadyClosedEntityManagerIsNotClosed() {
            when(entityManagerFactory.createEntityManager()).thenReturn(em);
            when(em.isOpen()).thenReturn(false);
            when(em.getTransaction()).thenReturn(tx);
            when(tx.isActive()).thenReturn(false);
            when(em.find(SampleEntity.class, 1L)).thenReturn(entity());

            assertNotNull(repository.findById(SampleEntity.class, 1L));
            verify(em, never()).close();
        }

        @Test
        @DisplayName("a close() failure is logged and must not replace the successful result")
        void closeFailureIsSwallowed() {
            givenOpenEntityManager();
            doThrow(new IllegalStateException("close failed")).when(em).close();
            SampleEntity entity = entity();

            assertSame(entity, repository.insert(entity));
        }
    }

    @Nested
    @DisplayName("#insert")
    class Insert {

        @Test
        @DisplayName("a null entity is rejected before an EntityManager is created")
        void nullEntityRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.insert(null));
            assertEquals("Entity can't be null!", thrown.getMessage());
            verify(entityManagerFactory, never()).createEntityManager();
        }

        @Test
        @DisplayName("persists inside a transaction and returns the very instance passed in")
        void persistsInsideATransaction() {
            givenOpenEntityManager();
            SampleEntity entity = entity();

            assertSame(entity, repository.insert(entity));

            verify(tx).begin();
            verify(em).persist(entity);
            verify(tx).commit();
            verify(em).close();
        }

        @Test
        @DisplayName("a persist failure becomes JpaException and rolls the transaction back")
        void persistFailureRollsBack() {
            givenOpenEntityManager();
            SampleEntity entity = entity();
            RuntimeException cause = new RuntimeException("constraint violated");
            doThrow(cause).when(em).persist(entity);

            JpaException thrown = assertThrows(JpaException.class, () -> repository.insert(entity));

            assertSame(cause, thrown.getCause());
            verify(tx).setRollbackOnly();
            verify(tx).rollback();
            verify(em).close();
        }

        @Test
        @DisplayName("a commit failure is treated the same way as a persist failure")
        void commitFailureRollsBack() {
            givenOpenEntityManager();
            doThrow(new RuntimeException("commit failed")).when(tx).commit();

            assertThrows(JpaException.class, () -> repository.insert(entity()));

            verify(tx).setRollbackOnly();
            verify(tx).rollback();
        }

        @Test
        @DisplayName("a rollback failure is swallowed and the original cause still surfaces")
        void rollbackFailureDoesNotMaskTheOriginalCause() {
            givenOpenEntityManager();
            RuntimeException cause = new RuntimeException("constraint violated");
            doThrow(cause).when(em).persist(any(SampleEntity.class));
            doThrow(new IllegalStateException("rollback failed")).when(tx).rollback();

            JpaException thrown = assertThrows(JpaException.class, () -> repository.insert(entity()));

            assertSame(cause, thrown.getCause());
            verify(tx).rollback();
        }
    }

    @Nested
    @DisplayName("#batchInsert")
    class BatchInsert {

        @Test
        void nullListRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.batchInsert(null, 2));
            assertEquals("Entity list is null or empty!!", thrown.getMessage());
        }

        @Test
        void emptyListRejected() {
            assertThrows(IllegalArgumentException.class, () -> repository.batchInsert(List.of(), 2));
        }

        @Test
        @DisplayName("a batch size of one or less is rejected")
        void batchSizeBelowTwoRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.batchInsert(List.of(entity()), 1));
            assertEquals("batchSize should be greater than 1!!", thrown.getMessage());
            assertThrows(IllegalArgumentException.class, () -> repository.batchInsert(List.of(entity()), 0));
        }

        @Test
        @DisplayName("commits every batchSize entities and clears the session in between")
        void commitsPerBatch() {
            givenOpenEntityManager();
            List<SampleEntity> entities = List.of(entity(), entity(), entity(), entity(), entity());

            repository.batchInsert(entities, 2);

            verify(em, times(5)).persist(any(SampleEntity.class));
            // flush points at index 2 and 4, plus the final commit
            verify(tx, times(3)).commit();
            verify(em, times(2)).clear();
            verify(em).close();
        }

        @Test
        @DisplayName("a list smaller than the batch size commits exactly once and never clears")
        void singleCommitUnderBatchSize() {
            givenOpenEntityManager();
            repository.batchInsert(List.of(entity(), entity()), 5);
            verify(tx, times(1)).commit();
            verify(em, never()).clear();
        }

        @Test
        @DisplayName("null elements are not persisted but their index still counts toward the batch")
        void nullElementsSkippedButCounted() {
            givenOpenEntityManager();
            repository.batchInsert(Arrays.asList(entity(), null, entity(), entity()), 2);

            verify(em, times(3)).persist(any(SampleEntity.class));
            // index 2 is a batch boundary even though index 1 held null
            verify(em, times(1)).clear();
        }

        @Test
        @DisplayName("a failure mid-batch becomes JpaException with rollback")
        void failureRollsBack() {
            givenOpenEntityManager();
            doThrow(new RuntimeException("boom")).when(em).persist(any(SampleEntity.class));

            JpaException thrown = assertThrows(JpaException.class,
                    () -> repository.batchInsert(List.of(entity(), entity()), 2));

            assertNotNull(thrown.getCause());
            verify(tx).rollback();
            verify(em).close();
        }
    }

    @Nested
    @DisplayName("#update")
    class Update {

        private PersistenceUnitUtil identifier(Object id) {
            PersistenceUnitUtil util = mock(PersistenceUnitUtil.class);
            when(entityManagerFactory.getPersistenceUnitUtil()).thenReturn(util);
            when(util.getIdentifier(any())).thenReturn(id);
            return util;
        }

        @Test
        void nullEntityRejected() {
            assertThrows(IllegalArgumentException.class, () -> repository.update(null));
        }

        @Test
        @DisplayName("a brand new entity (no identifier) is rejected as 'not detached'")
        void newEntityNotMerged() {
            identifier(null);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.update(entity()));

            assertEquals("Entity is not a detached entity, not merging it.", thrown.getMessage());
            verify(entityManagerFactory, never()).createEntityManager();
        }

        @Test
        @DisplayName("a detached entity is merged and the managed instance is returned")
        void detachedEntityMerged() {
            identifier(1L);
            givenOpenEntityManager();
            SampleEntity managed = entity();
            when(em.merge(any())).thenReturn(managed);

            assertSame(managed, repository.update(entity()));

            verify(tx).begin();
            verify(tx).commit();
            verify(em).close();
        }

        @Test
        void mergeFailureRollsBack() {
            identifier(1L);
            givenOpenEntityManager();
            when(em.merge(any())).thenThrow(new RuntimeException("stale entity"));

            assertThrows(JpaException.class, () -> repository.update(entity()));

            verify(tx).rollback();
        }
    }

    @Nested
    @DisplayName("criteria updates and deletes")
    class CriteriaMutations {

        @SuppressWarnings({"unchecked", "rawtypes"})
        @Test
        @DisplayName("updateByCriteria applies every update attribute and returns the row count")
        void updateByCriteria() {
            givenOpenEntityManager();
            UpdateCriteria<SampleEntity> criteria = UpdateCriteria.builder(SampleEntity.class)
                    .addCriteriaAttribute("id", 1L)
                    .addUpdateAttribute("name", "Renamed")
                    .addUpdateAttribute("id", 9L)
                    .build();
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            CriteriaUpdate<SampleEntity> cu = mock(CriteriaUpdate.class);
            Root<SampleEntity> root = mock(Root.class);
            Query query = mock(Query.class);
            Path path = mock(Path.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createCriteriaUpdate(SampleEntity.class)).thenReturn(cu);
            when(cu.from(SampleEntity.class)).thenReturn(root);
            when(root.get(anyString())).thenReturn(path);
            when(em.createQuery(cu)).thenReturn(query);
            when(query.executeUpdate()).thenReturn(7);

            assertEquals(7, repository.updateByCriteria(criteria));

            verify(cu).set("name", "Renamed");
            verify(cu).set("id", 9L);
            verify(root).get("id");
            verify(tx).begin();
            verify(tx).commit();
            verify(em).close();
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        @Test
        @DisplayName("deleteByCriteria builds a CriteriaDelete and returns the row count")
        void deleteByCriteria() {
            givenOpenEntityManager();
            DeleteCriteria<SampleEntity> criteria = DeleteCriteria.builder(SampleEntity.class)
                    .addCriteriaAttribute("id", 3L)
                    .build();
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            CriteriaDelete<SampleEntity> cd = mock(CriteriaDelete.class);
            Root<SampleEntity> root = mock(Root.class);
            Query query = mock(Query.class);
            Path path = mock(Path.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createCriteriaDelete(SampleEntity.class)).thenReturn(cd);
            when(cd.from(SampleEntity.class)).thenReturn(root);
            when(root.get(anyString())).thenReturn(path);
            when(em.createQuery(cd)).thenReturn(query);
            when(query.executeUpdate()).thenReturn(1);

            assertEquals(1, repository.deleteByCriteria(criteria));

            verify(cd).from(SampleEntity.class);
            verify(em).close();
        }

        @Test
        @DisplayName("deleteAll truncates through a CriteriaDelete that never even gets a root")
        void deleteAll() {
            givenOpenEntityManager();
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            CriteriaDelete<SampleEntity> cd = mock(CriteriaDelete.class);
            Query query = mock(Query.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createCriteriaDelete(SampleEntity.class)).thenReturn(cd);
            when(em.createQuery(cd)).thenReturn(query);
            when(query.executeUpdate()).thenReturn(42);

            assertEquals(42, repository.deleteAll(SampleEntity.class));

            verify(cd, never()).from(any(Class.class));
            verify(tx).begin();
            verify(tx).commit();
            verify(em).close();
        }

        @Test
        void deleteAllRejectsNullEntity() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.deleteAll(null));
            assertEquals("Entity can't be null!", thrown.getMessage());
        }

        @Test
        @DisplayName("a failing criteria update surfaces as JpaException with rollback")
        void criteriaFailureRollsBack() {
            givenOpenEntityManager();
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createCriteriaUpdate(SampleEntity.class)).thenThrow(new RuntimeException("nope"));

            assertThrows(JpaException.class, () -> repository.updateByCriteria(
                    UpdateCriteria.builder(SampleEntity.class).addUpdateAttribute("name", "x").build()));

            verify(tx).rollback();
            verify(em).close();
        }
    }

    @Nested
    @DisplayName("#delete(Class, ID)")
    class DeleteById {

        @Test
        void nullEntityRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.delete(null, 1L));
            assertEquals("Entity can't be null!", thrown.getMessage());
        }

        @Test
        @DisplayName("a missing row is a silent no-op that opens no transaction")
        void missingRowIsNoOp() {
            givenOpenEntityManager();
            when(em.find(SampleEntity.class, 99L)).thenReturn(null);

            repository.delete(SampleEntity.class, 99L);

            verify(tx, never()).begin();
            verify(em, never()).remove(any());
            verify(em).close();
        }

        @Test
        void existingRowIsRemovedInsideATransaction() {
            givenOpenEntityManager();
            SampleEntity found = entity();
            when(em.find(SampleEntity.class, 1L)).thenReturn(found);

            repository.delete(SampleEntity.class, 1L);

            verify(tx).begin();
            verify(em).remove(found);
            verify(tx).commit();
        }

        @Test
        void removeFailureRollsBack() {
            givenOpenEntityManager();
            when(em.find(SampleEntity.class, 1L)).thenReturn(entity());
            doThrow(new RuntimeException("fk constraint")).when(em).remove(any());

            assertThrows(JpaException.class, () -> repository.delete(SampleEntity.class, 1L));

            verify(tx).rollback();
        }

        @Test
        @DisplayName("a null primary key simply finds nothing")
        void nullPrimaryKeyIsNoOp() {
            givenOpenEntityManager();
            when(em.find(SampleEntity.class, null)).thenReturn(null);

            repository.delete(SampleEntity.class, null);

            verify(em, never()).remove(any());
        }
    }

    @Nested
    @DisplayName("named queries")
    class NamedQueries {

        @Test
        @DisplayName("deleteByJpaNamedQuery binds parameters and returns the deleted count")
        void deleteByJpaNamedQuery() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("User.delete")).thenReturn(query);
            when(query.executeUpdate()).thenReturn(3);

            assertEquals(3, repository.deleteByJpaNamedQuery("User.delete", new NamedParam("id", 5L)));

            verify(query).setParameter("id", 5L);
            verify(tx).begin();
            verify(tx).commit();
            verify(em).close();
        }

        @Test
        @DisplayName("a null parameter array is logged and the delete still runs")
        void deleteByJpaNamedQueryWithNullParams() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("all")).thenReturn(query);
            when(query.executeUpdate()).thenReturn(9);

            assertEquals(9, repository.deleteByJpaNamedQuery("all", null));

            verify(query, never()).setParameter(anyString(), any());
        }

        @Test
        @DisplayName("positional parameters are bound by index")
        void deleteByJpaNamedQueryBindsPositionalParams() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("p")).thenReturn(query);
            when(query.executeUpdate()).thenReturn(1);

            repository.deleteByJpaNamedQuery("p", new PositionalParam(1, "john"));

            verify(query).setParameter(1, "john");
        }

        @Test
        @DisplayName("an InParam is bound as a NamedParam because InParam extends NamedParam")
        void deleteByJpaNamedQueryBindsInParamAsNamedParam() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("p")).thenReturn(query);
            when(query.executeUpdate()).thenReturn(0);

            assertEquals(0, repository.deleteByJpaNamedQuery("p", new InParam("id", 1L, Long.class)));

            verify(query).setParameter("id", 1L);
        }

        @Test
        void deleteByJpaNamedQueryFailureRollsBack() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("x")).thenReturn(query);
            when(query.executeUpdate()).thenThrow(new RuntimeException("locked"));

            assertThrows(JpaException.class, () -> repository.deleteByJpaNamedQuery("x"));

            verify(tx).setRollbackOnly();
            verify(tx).rollback();
        }

        @Test
        @SuppressWarnings("unchecked")
        void findByNamedQueryReturnsResults() {
            givenOpenEntityManager();
            TypedQuery<String> query = mock(TypedQuery.class);
            when(em.createNamedQuery("names", String.class)).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of("a", "b"));

            assertEquals(List.of("a", "b"), repository.findByNamedQuery(String.class, "names"));
            verify(em).close();
        }

        @Test
        void findByNamedQueryRejectsNullResultClass() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.findByNamedQuery(null, "names"));
            assertEquals("resultClass argument can't be null!", thrown.getMessage());
        }

        @Test
        void findByNamedQueryBindsPositionalParameters() {
            givenOpenEntityManager();
            TypedQuery<String> query = mock(TypedQuery.class);
            when(em.createNamedQuery("p", String.class)).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of());

            repository.findByNamedQuery(String.class, "p", new PositionalParam(1, "john"));

            verify(query).setParameter(1, "john");
        }

        @Test
        @SuppressWarnings("unchecked")
        void findSingleResultReturnsTheRow() {
            givenOpenEntityManager();
            TypedQuery<String> query = mock(TypedQuery.class);
            when(em.createNamedQuery("one", String.class)).thenReturn(query);
            when(query.getSingleResult()).thenReturn("only");

            assertEquals("only", repository.findSingleResultByNamedQuery(String.class, "one"));
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("no rows becomes JpaException wrapping NoResultException")
        void noResultBecomesJpaException() {
            givenOpenEntityManager();
            TypedQuery<String> query = mock(TypedQuery.class);
            when(em.createNamedQuery("one", String.class)).thenReturn(query);
            when(query.getSingleResult()).thenThrow(new NoResultException("nothing"));

            JpaException thrown = assertThrows(JpaException.class,
                    () -> repository.findSingleResultByNamedQuery(String.class, "one"));

            assertInstanceOf(NoResultException.class, thrown.getCause());
            verify(em).close();
        }

        @Test
        @DisplayName("a blank query name passes the guard: it uses isNotEmpty, not isNotBlank")
        void countByNamedQueryAcceptsBlankName() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery(" ")).thenReturn(query);
            when(query.getSingleResult()).thenReturn(0L);

            assertEquals(0L, (long) repository.countByNamedQuery(" "));
        }

        @Test
        void countByNamedQueryCastsTheSingleResultToLong() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("count")).thenReturn(query);
            when(query.getSingleResult()).thenReturn(12L);

            assertEquals(12L, (long) repository.countByNamedQuery("count"));
            verify(em).close();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a non-Long count result surfaces as a wrapped ClassCastException")
        void countByNamedQueryWrongType() {
            givenOpenEntityManager();
            Query query = mock(Query.class);
            when(em.createNamedQuery("count")).thenReturn(query);
            when(query.getSingleResult()).thenReturn(Integer.valueOf(12));

            JpaException thrown = assertThrows(JpaException.class, () -> repository.countByNamedQuery("count"));

            assertInstanceOf(ClassCastException.class, thrown.getCause());
        }

        @Test
        void countByNamedQueryRejectsEmptyName() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.countByNamedQuery(""));
            assertEquals("NamedQuery string can't be null!", thrown.getMessage());
            assertThrows(IllegalArgumentException.class, () -> repository.countByNamedQuery(null));
        }
    }

    @Nested
    @DisplayName("criteria reads")
    class CriteriaReads {

        private CriteriaBuilder cb;

        @SuppressWarnings("rawtypes")
        private Root<SampleEntity> root;

        /**
         * Stubs the whole {@code em -> cb -> cq -> root -> TypedQuery} chain of one criteria read.
         */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private TypedQuery wireCriteriaRead(CriteriaQuery cq) {
            this.cb = mock(CriteriaBuilder.class);
            this.root = mock(Root.class);
            TypedQuery typedQuery = mock(TypedQuery.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createQuery(any(Class.class))).thenReturn(cq);
            when(cq.from(any(Class.class))).thenReturn(root);
            when(em.createQuery(cq)).thenReturn(typedQuery);
            return typedQuery;
        }

        @Test
        void findByIdReturnsTheRow() {
            givenOpenEntityManager();
            SampleEntity found = entity();
            when(em.find(SampleEntity.class, 1L)).thenReturn(found);

            assertSame(found, repository.findById(SampleEntity.class, 1L));
            verify(em).close();
        }

        @Test
        @DisplayName("a missing row is null, not an exception")
        void findByIdMissingIsNull() {
            givenOpenEntityManager();
            when(em.find(SampleEntity.class, 7L)).thenReturn(null);

            assertNull(repository.findById(SampleEntity.class, 7L));
        }

        @Test
        void findByIdRejectsNullEntity() {
            assertThrows(IllegalArgumentException.class, () -> repository.findById(null, 1L));
        }

        @Test
        @DisplayName("a find failure is wrapped in JpaException and still closes the EntityManager")
        void findByIdFailureBecomesJpaException() {
            givenOpenEntityManager();
            when(em.find(SampleEntity.class, 1L)).thenThrow(new IllegalArgumentException("not an entity"));

            assertThrows(JpaException.class, () -> repository.findById(SampleEntity.class, 1L));
            verify(em).close();
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        @DisplayName("findByCriteria restricts on every criteria attribute")
        void findByCriteria() {
            givenOpenEntityManager();
            ReadCriteria<SampleEntity> criteria = ReadCriteria.builder(SampleEntity.class)
                    .addCriteriaAttribute("name", "AdeptJ")
                    .build();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            Path path = mock(Path.class);
            when(root.get(anyString())).thenReturn(path);
            when(typedQuery.getResultList()).thenReturn(List.of(entity()));

            List<SampleEntity> result = repository.findByCriteria(criteria);

            assertEquals(1, result.size());
            verify(root).get("name");
            verify(cb).equal(path, "AdeptJ");
            verify(typedQuery).getResultList();
            verify(em).close();
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        @DisplayName("criteria without any restriction still runs the query")
        void findByEmptyCriteria() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            when(typedQuery.getResultList()).thenReturn(List.of());

            assertTrue(repository.findByCriteria(ReadCriteria.builder(SampleEntity.class).build()).isEmpty());
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        @DisplayName("SUSPECTED BUG: ReadCriteria's startPos and maxResult are never applied")
        void paginationIsIgnored() {
            givenOpenEntityManager();
            ReadCriteria<SampleEntity> criteria = ReadCriteria.builder(SampleEntity.class)
                    .startPos(10).maxResult(5).addPosParam("AdeptJ").build();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            when(typedQuery.getResultList()).thenReturn(List.of());

            repository.findByCriteria(criteria);

            verify(typedQuery, never()).setFirstResult(anyInt());
            verify(typedQuery, never()).setMaxResults(anyInt());
            verify(typedQuery, never()).setParameter(anyInt(), any());
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void findAllSelectsTheRoot() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            when(typedQuery.getResultList()).thenReturn(List.of(entity(), entity()));

            assertEquals(2, repository.findAll(SampleEntity.class).size());
            verify(cq).select(root);
        }

        @Test
        void findAllRejectsNullEntity() {
            assertThrows(IllegalArgumentException.class, () -> repository.findAll(null));
        }

        @Test
        @DisplayName("a criteria-build failure becomes JpaException and the EntityManager is still closed")
        void readFailureClosesEntityManager() {
            givenOpenEntityManager();
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createQuery(SampleEntity.class)).thenThrow(new RuntimeException("closed"));

            assertThrows(JpaException.class, () -> repository.findAll(SampleEntity.class));
            verify(em).close();
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        @DisplayName("findByINOperator uses the restriction as-is when negation is false")
        void inOperatorPositive() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            Path path = mock(Path.class);
            Predicate restriction = mock(Predicate.class);
            when(root.get(anyString())).thenReturn(path);
            when(path.in(anyCollection())).thenReturn(restriction);
            when(typedQuery.getResultList()).thenReturn(List.of());

            repository.findByINOperator(SampleEntity.class, "id", List.of(1L, 2L), false);

            verify(cq).where(restriction);
            verify(cb, never()).not(any());
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        @DisplayName("findByINOperator negates the restriction when asked")
        void inOperatorNegated() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            Path path = mock(Path.class);
            Predicate restriction = mock(Predicate.class);
            Predicate negated = mock(Predicate.class);
            when(root.get(anyString())).thenReturn(path);
            when(path.in(anyCollection())).thenReturn(restriction);
            when(cb.not(restriction)).thenReturn(negated);
            when(typedQuery.getResultList()).thenReturn(List.of());

            repository.findByINOperator(SampleEntity.class, "id", List.of(1L), true);

            verify(cq).where(negated);
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        @DisplayName("an entity-less IN query is rejected before any query is built")
        void inOperatorRejectsNullEntity() {
            assertThrows(IllegalArgumentException.class,
                    () -> repository.findByINOperator(null, "id", List.of(1L), false));
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void countByCriteriaReturnsTheScalar() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            when(typedQuery.getSingleResult()).thenReturn(11L);

            assertEquals(11L, (long) repository.countByCriteria(SampleEntity.class));
            verify(cb).count(root);
        }

        @Test
        void countByCriteriaRejectsNullEntity() {
            assertThrows(IllegalArgumentException.class, () -> repository.countByCriteria(null));
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void findAttributeValuesProjectsOneColumn() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            Path path = mock(Path.class);
            when(root.get("name")).thenReturn(path);
            when(typedQuery.getResultList()).thenReturn(List.of("a", "b"));

            assertEquals(List.of("a", "b"),
                    repository.findAttributeValuesByCriteria(SampleEntity.class, "name", String.class));
            verify(cq).select(path);
        }

        @Test
        void findAttributeValuesRejectsNullEntity() {
            assertThrows(IllegalArgumentException.class,
                    () -> repository.findAttributeValuesByCriteria(null, "name", String.class));
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void findMultiAttributeValuesProjectsAnArray() {
            givenOpenEntityManager();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            when(typedQuery.getResultList()).thenReturn(Collections.singletonList(new Object[]{1L, "x"}));

            List<Object[]> rows = repository.findMultiAttributeValuesByCriteria(SampleEntity.class, "id", "name");

            assertEquals(1, rows.size());
            assertArrayEquals(new Object[]{1L, "x"}, rows.get(0));
            verify(root).get("id");
            verify(root).get("name");
        }

        @Test
        void findMultiAttributeValuesRejectsNullEntity() {
            assertThrows(IllegalArgumentException.class,
                    () -> repository.findMultiAttributeValuesByCriteria(null, "id"));
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("a tuple query aliases only the selections that carry an alias")
        void tupleCriteriaQueriesAndReturnsTuples() {
            givenOpenEntityManager();
            TupleCriteria<SampleEntity> criteria = TupleCriteria.builder(SampleEntity.class)
                    .addSelection("name", "nm")
                    .addSelection("id", "")
                    .build();
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            CriteriaQuery<Tuple> cq = mock(CriteriaQuery.class);
            Root<SampleEntity> root = mock(Root.class);
            TypedQuery<Tuple> typedQuery = mock(TypedQuery.class);
            Path<SampleEntity> named = mock(Path.class);
            Path<SampleEntity> id = mock(Path.class);
            when(em.getCriteriaBuilder()).thenReturn(cb);
            when(cb.createTupleQuery()).thenReturn(cq);
            when(cq.from(SampleEntity.class)).thenReturn(root);
            when(root.<SampleEntity>get("name")).thenReturn(named);
            when(root.<SampleEntity>get("id")).thenReturn(id);
            when(em.createQuery(cq)).thenReturn(typedQuery);
            when(typedQuery.getResultList()).thenReturn(List.of(mock(Tuple.class)));

            assertEquals(1, repository.findByTupleCriteria(criteria).size());

            verify(named).alias("nm");
            verify(id, never()).alias(anyString());
            verify(em).close();
        }

        @Test
        void dtoProjectionRejectsNullCriteria() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.findByCriteriaWithDTOProjection(null));
            assertEquals("ConstructorCriteria can't be null!", thrown.getMessage());
        }

        @Test
        @SuppressWarnings({"unchecked", "rawtypes"})
        void dtoProjectionBuildsAConstructorExpression() {
            givenOpenEntityManager();
            ConstructorCriteria<SampleEntity, String> criteria =
                    ConstructorCriteria.builder(SampleEntity.class, String.class)
                            .addSelection("name")
                            .addCriteriaAttribute("name", "AdeptJ")
                            .build();
            CriteriaQuery cq = mock(CriteriaQuery.class);
            TypedQuery typedQuery = wireCriteriaRead(cq);
            Path path = mock(Path.class);
            when(root.get(anyString())).thenReturn(path);
            when(typedQuery.getResultList()).thenReturn(List.of("AdeptJ"));

            assertEquals(List.of("AdeptJ"), repository.findByCriteriaWithDTOProjection(criteria));

            verify(cb).construct(eq(String.class), (Expression[]) any());
            verify(em).close();
        }
    }

    @Nested
    @DisplayName("#doWithEntityManager")
    class DoWithEntityManager {

        @Test
        void nullFunctionRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.doWithEntityManager(null, false));
            assertEquals("Function can't be null!", thrown.getMessage());
        }

        @Test
        @DisplayName("without a transaction nothing is begun or committed")
        void readOnlyNoTransaction() {
            givenOpenEntityManager();

            assertEquals("ok", repository.doWithEntityManager(emx -> "ok", false));

            verify(tx, never()).begin();
            verify(tx, never()).commit();
            verify(em).close();
        }

        @Test
        @DisplayName("with a transaction it is begun and committed around the callback")
        void withTransaction() {
            givenOpenEntityManager();

            repository.doWithEntityManager(emx -> "ok", true);

            verify(tx).begin();
            verify(tx).commit();
        }

        @Test
        @DisplayName("the caller gets a wrapper that cannot close the pooled EntityManager")
        void callerCannotCloseEntityManager() {
            givenOpenEntityManager();

            repository.doWithEntityManager(emx -> {
                emx.close();
                return null;
            }, false);

            // closed exactly once, by the repository itself
            verify(em, times(1)).close();
        }

        @Test
        @DisplayName("the wrapper still delegates writes to the real EntityManager")
        void wrapperStillDelegates() {
            givenOpenEntityManager();
            SampleEntity entity = entity();

            repository.doWithEntityManager(emx -> {
                emx.persist(entity);
                return emx.find(SampleEntity.class, 1L);
            }, false);

            verify(em).persist(entity);
            verify(em).find(SampleEntity.class, 1L);
        }

        @Test
        @DisplayName("a failing callback is wrapped, marked rollback-only and rolled back")
        void callbackFailureRollsBack() {
            givenOpenEntityManager();

            JpaException thrown = assertThrows(JpaException.class,
                    () -> repository.doWithEntityManager(emx -> {
                        throw new IllegalStateException("callback blew up");
                    }, true));

            assertEquals("callback blew up", thrown.getCause().getMessage());
            verify(tx).setRollbackOnly();
            verify(tx).rollback();
            verify(em).close();
        }

        @Test
        @DisplayName("a commit failure after a successful callback is also wrapped")
        void commitFailureIsWrapped() {
            givenOpenEntityManager();
            doThrow(new RuntimeException("commit failed")).when(tx).commit();

            JpaException thrown = assertThrows(JpaException.class,
                    () -> repository.doWithEntityManager(emx -> "ok", true));

            assertEquals("commit failed", thrown.getCause().getMessage());
            assertTrue(rollbackOnly.get(), "a failed commit must leave the transaction rollback-only");
            verify(tx).setRollbackOnly();
            verify(tx).rollback();
        }
    }

    @Nested
    @DisplayName("stored procedures")
    class StoredProcedures {

        @Test
        @DisplayName("executeNamedStoredProcedure binds in-params, executes and reads the out-param")
        void executeNamedStoredProcedure() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createNamedStoredProcedureQuery("countUsers")).thenReturn(query);
            when(query.getOutputParameterValue("cnt")).thenReturn(5);

            assertEquals(5, repository.executeNamedStoredProcedure("countUsers",
                    List.of(new InParam("active", true, Boolean.class)), "cnt"));

            verify(query).setParameter("active", true);
            verify(query).execute();
            verify(em).close();
        }

        @Test
        @DisplayName("a named procedure is never given explicit parameter registrations")
        void executeNamedStoredProcedureIgnoresTheDeclaredType() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createNamedStoredProcedureQuery("p")).thenReturn(query);

            assertNull(repository.executeNamedStoredProcedure("p", List.of(), "out"));

            verify(query, never()).registerStoredProcedureParameter(anyString(), any(), any());
            verify(query).execute();
        }

        @Test
        @DisplayName("a null in-param list is dereferenced by the repository and wrapped")
        void nullInParamListBecomesJpaException() {
            givenOpenEntityManager();

            JpaException thrown = assertThrows(JpaException.class,
                    () -> repository.executeNamedStoredProcedure("p", null, "out"));

            assertInstanceOf(NullPointerException.class, thrown.getCause());
            verify(em).close();
        }

        @Test
        @DisplayName("executeStoredProcedure registers the IN params and then the OUT param")
        void executeStoredProcedure() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createStoredProcedureQuery("p_count")).thenReturn(query);
            when(query.registerStoredProcedureParameter(eq("active"), eq(Boolean.class),
                    eq(ParameterMode.IN))).thenReturn(query);
            when(query.getOutputParameterValue("cnt")).thenReturn(9);

            assertEquals(9, repository.executeStoredProcedure("p_count",
                    List.of(new InParam("active", true, Boolean.class)), new OutParam("cnt", Integer.class)));

            verify(query).registerStoredProcedureParameter("cnt", Integer.class, ParameterMode.OUT);
            verify(query).execute();
            verify(em).close();
        }

        @Test
        @DisplayName("no in-params means only the OUT param is registered")
        void procedureWithoutInParams() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createStoredProcedureQuery("p")).thenReturn(query);

            assertNull(repository.executeStoredProcedure("p", List.of(), new OutParam("o", String.class)));

            verify(query).registerStoredProcedureParameter("o", String.class, ParameterMode.OUT);
            verify(query, never()).setParameter(anyString(), any());
        }

        @Test
        @DisplayName("an OUT param with null name and type is registered as-is")
        void nullOutParamFieldsRegisteredAsIs() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createStoredProcedureQuery("p")).thenReturn(query);

            repository.executeStoredProcedure("p", List.of(), new OutParam(null, null));

            verify(query).registerStoredProcedureParameter(null, null, ParameterMode.OUT);
        }

        @Test
        @DisplayName("findByNamedStoredProcedure returns the result list")
        void findByNamedStoredProcedure() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createNamedStoredProcedureQuery("p_all")).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of("a"));

            assertEquals(List.of("a"), repository.findByNamedStoredProcedure("p_all"));
            verify(em).close();
        }

        @Test
        @DisplayName("a null InParam vararg array is logged and the results are still read")
        void findByNamedStoredProcedureWithNullParams() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createNamedStoredProcedureQuery("p_all")).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of());

            assertTrue(repository.findByNamedStoredProcedure("p_all", null).isEmpty());
            verify(query, never()).setParameter(anyString(), any());
        }

        @Test
        @DisplayName("findByStoredProcedure registers IN parameters before reading results")
        @SuppressWarnings("unchecked")
        void findByStoredProcedure() {
            givenOpenEntityManager();
            StoredProcedureQuery query = mock(StoredProcedureQuery.class);
            when(em.createStoredProcedureQuery("p_find", String.class)).thenReturn(query);
            when(query.registerStoredProcedureParameter(eq("n"), eq(String.class),
                    eq(ParameterMode.IN))).thenReturn(query);
            when(query.getResultList()).thenReturn(List.of("x"));

            assertEquals(List.of("x"), repository.findByStoredProcedure(String.class, "p_find",
                    new InParam("n", "v", String.class)));

            verify(query).setParameter("n", "v");
        }

        @Test
        void procedureFailureBecomesJpaException() {
            givenOpenEntityManager();
            when(em.createNamedStoredProcedureQuery("bad"))
                    .thenThrow(new IllegalArgumentException("unknown procedure"));

            assertThrows(JpaException.class, () -> repository.findByNamedStoredProcedure("bad"));
            verify(em).close();
        }
    }
}
