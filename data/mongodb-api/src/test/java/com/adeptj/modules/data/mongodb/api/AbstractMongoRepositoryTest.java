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

package com.adeptj.modules.data.mongodb.api;

import com.mongodb.Function;
import com.mongodb.MongoException;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoClient;
import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.UpdateResult;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mongojack.JacksonMongoCollection;
import org.mongojack.MongoCollection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AbstractMongoRepository}.
 *
 * <p>No MongoDB server is involved. {@link JacksonMongoCollection} and {@link MongoClient} are mocked and the
 * assertions check which mongojack/driver call the repository delegates to. The constructor's generic type
 * resolution is exercised with the real subclasses declared at the bottom of this file.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AbstractMongoRepository")
class AbstractMongoRepositoryTest {

    private static final UpdateResult ONE_MATCH_ONE_MODIFIED = UpdateResult.acknowledged(1L, 1L, null);

    private static final UpdateResult NOTHING_MODIFIED = UpdateResult.acknowledged(0L, 0L, null);

    private static final DeleteResult ONE_DELETED = DeleteResult.acknowledged(1L);

    @Mock
    private JacksonMongoCollection<TestDocument> mongoCollection;

    @Mock
    private MongoClient mongoClient;

    @Mock
    private FindIterable<TestDocument> findIterable;

    private TestRepository repositoryWithCollection() {
        TestRepository repository = new TestRepository();
        repository.setMongoCollection(mongoCollection);
        return repository;
    }

    private TestRepository initializedRepository() {
        TestRepository repository = repositoryWithCollection();
        repository.setMongoClient(mongoClient);
        return repository;
    }

    @Nested
    @DisplayName("#AbstractMongoRepository()")
    class Constructor {

        @ParameterizedTest(name = "{0} resolves the document class to {1}")
        @CsvSource(delimiter = '|', value = {
                "com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$TestRepository"
                        + "|com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$TestDocument",
                "com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$OtherRepository"
                        + "|com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$OtherDocument",
                "com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$PlainRepository"
                        + "|com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$PlainDocument",
                "com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$InterfaceRepository"
                        + "|com.adeptj.modules.data.mongodb.api.AbstractMongoRepositoryTest$DocumentLike"
        })
        @SuppressWarnings("unchecked")
        void resolvesTheTypeParameterOfTheSubclass(String repositoryClass, String expectedDocumentClass)
                throws Exception {
            AbstractMongoRepository<Object> repository = (AbstractMongoRepository<Object>) Class
                    .forName(repositoryClass).getDeclaredConstructor().newInstance();

            assertEquals(expectedDocumentClass, repository.getDocumentClass().getName());
        }

        @Test
        @DisplayName("a type argument without @MongoCollection is rejected with an exact message")
        void rejectsAnUnannotatedTypeArgument() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class, UnannotatedRepository::new);

            assertEquals("Class " + UnannotatedDocument.class + " is not annotated with @MongoCollection!!",
                    thrown.getMessage());
        }

        @Test
        @DisplayName("a raw (non parameterized) direct superclass is rejected with an exact message")
        void rejectsARawSuperclass() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class, RawRepository::new);

            assertEquals("Class " + AbstractMongoRepository.class.getTypeName()
                    + " is not parameterized, please provide the type parameter of the class annotated with"
                    + " @MongoCollection!!", thrown.getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a repository extending another concrete repository can never be built")
        void rejectsATwoLevelHierarchy() {
            // getClass().getGenericSuperclass() inspects only the immediate superclass. IntermediateRepository
            // is a plain Class, so DeepRepository always fails even though the document class is perfectly well
            // defined two levels up.
            IllegalStateException thrown = assertThrows(IllegalStateException.class, DeepRepository::new);

            assertEquals("Class " + IntermediateRepository.class.getTypeName()
                    + " is not parameterized, please provide the type parameter of the class annotated with"
                    + " @MongoCollection!!", thrown.getMessage());
        }

        @Test
        @DisplayName("only the presence of @MongoCollection is checked, its name is never validated")
        void doesNotValidateTheCollectionName() {
            assertEquals("blank name", BlankNameDocument.class.getAnnotation(MongoCollection.class).name());

            assertEquals(BlankNameDocument.class, new BlankNameRepository().getDocumentClass());
        }

        @Test
        @DisplayName("getDocumentClass is non null for any successfully constructed repository")
        void documentClassIsNeverNull() {
            assertNotNull(new TestRepository().getDocumentClass());
        }

        @Test
        void documentClassIsTheTypeArgumentNotTheRepository() {
            assertEquals(TestDocument.class, new TestRepository().getDocumentClass());
        }
    }

    @Nested
    @DisplayName("#getMongoCollection() / #setMongoCollection(JacksonMongoCollection)")
    class MongoCollectionAccessor {

        @Test
        @DisplayName("an uninitialized collection fails with IllegalStateException")
        void failsBeforeInitialization() {
            TestRepository repository = new TestRepository();

            IllegalStateException thrown = assertThrows(IllegalStateException.class, repository::getMongoCollection);

            assertEquals("JacksonMongoCollection is null!", thrown.getMessage());
        }

        @Test
        void returnsTheInjectedCollection() {
            assertSame(mongoCollection, repositoryWithCollection().getMongoCollection());
        }

        @Test
        @DisplayName("the setter accepts null, which re-enables the failure state")
        void setterAcceptsNull() {
            TestRepository repository = repositoryWithCollection();

            repository.setMongoCollection(null);

            assertThrows(IllegalStateException.class, repository::getMongoCollection);
        }

        @Test
        @DisplayName("the last setter call wins")
        void lastSetterCallWins() {
            TestRepository repository = new TestRepository();
            @SuppressWarnings("unchecked")
            JacksonMongoCollection<TestDocument> replacement = mock(JacksonMongoCollection.class);

            repository.setMongoCollection(mongoCollection);
            repository.setMongoCollection(replacement);

            assertSame(replacement, repository.getMongoCollection());
        }

        @Test
        @DisplayName("repeating getMongoCollection does not re-validate anything else")
        void repeatedGetIsStable() {
            TestRepository repository = repositoryWithCollection();

            assertSame(repository.getMongoCollection(), repository.getMongoCollection());
        }
    }

    @Nested
    @DisplayName("#getMongoClient() / #setMongoClient(MongoClient)")
    class MongoClientAccessor {

        @Test
        @DisplayName("an uninitialized client fails with the exact message")
        void failsBeforeInitialization() {
            TestRepository repository = new TestRepository();

            IllegalStateException thrown = assertThrows(IllegalStateException.class, repository::getMongoClient);

            assertEquals("MongoClient is null!", thrown.getMessage());
        }

        @Test
        void returnsTheInjectedClient() {
            TestRepository repository = new TestRepository();

            repository.setMongoClient(mongoClient);

            assertSame(mongoClient, repository.getMongoClient());
        }

        @Test
        @DisplayName("the setter accepts null, which re-enables the failure state")
        void setterAcceptsNull() {
            TestRepository repository = new TestRepository();
            repository.setMongoClient(mongoClient);

            repository.setMongoClient(null);

            assertThrows(IllegalStateException.class, repository::getMongoClient);
        }

        @Test
        @DisplayName("the collection and the client are independent guards")
        void guardsAreIndependent() {
            TestRepository repository = repositoryWithCollection();

            assertSame(mongoCollection, repository.getMongoCollection());
            assertThrows(IllegalStateException.class, repository::getMongoClient);
        }
    }

    @Nested
    @DisplayName("#insert(T)")
    class Insert {

        @Test
        @DisplayName("delegates to the varargs JacksonMongoCollection#insert(T)")
        void delegatesToTheSingleValueOverload() {
            TestRepository repository = repositoryWithCollection();
            TestDocument document = new TestDocument("id-1");

            repository.insert(document);

            verify(mongoCollection).insert(document);
            verifyNoMoreInteractions(mongoCollection);
        }

        @Test
        @DisplayName("fails before the collection is set")
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.insert(new TestDocument("id-1")));
            verifyNoInteractions(mongoCollection);
        }

        @Test
        @DisplayName("a null document is passed straight through to mongojack")
        void passesNullThrough() {
            TestRepository repository = repositoryWithCollection();

            repository.insert(null);

            verify(mongoCollection).insert((TestDocument) null);
        }

        @Test
        @DisplayName("driver exceptions are propagated untranslated")
        void propagatesDriverExceptions() {
            TestRepository repository = repositoryWithCollection();
            doThrow(new MongoException("duplicate key")).when(mongoCollection).insert(any(TestDocument.class));

            MongoException thrown = assertThrows(MongoException.class,
                    () -> repository.insert(new TestDocument("id-1")));

            assertEquals("duplicate key", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#insertMany(List<T>)")
    class InsertMany {

        @Test
        @DisplayName("delegates to the List overload of JacksonMongoCollection#insert")
        void delegatesToTheListOverload() {
            TestRepository repository = repositoryWithCollection();
            List<TestDocument> documents = List.of(new TestDocument("a"), new TestDocument("b"));

            repository.insertMany(documents);

            verify(mongoCollection).insert(documents);
            verifyNoMoreInteractions(mongoCollection);
        }

        @Test
        @DisplayName("the very same List instance is handed to mongojack")
        void passesTheSameListInstance() {
            TestRepository repository = repositoryWithCollection();
            List<TestDocument> documents = new ArrayList<>();
            documents.add(new TestDocument("a"));

            repository.insertMany(documents);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<TestDocument>> captor = ArgumentCaptor.forClass(List.class);
            verify(mongoCollection).insert(captor.capture());
            assertSame(documents, captor.getValue());
        }

        @ParameterizedTest(name = "a list of {0} documents is forwarded unchanged")
        @CsvSource({"0", "1", "2", "17"})
        void forwardsAnySizeList(int size) {
            TestRepository repository = repositoryWithCollection();
            List<TestDocument> documents = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                documents.add(new TestDocument("id-" + i));
            }

            repository.insertMany(documents);

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<TestDocument>> captor = ArgumentCaptor.forClass(List.class);
            verify(mongoCollection).insert(captor.capture());
            assertEquals(size, captor.getValue().size());
        }

        @Test
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.insertMany(List.of()));
            verifyNoInteractions(mongoCollection);
        }
    }

    @Nested
    @DisplayName("#insertOrUpdate(T)")
    class InsertOrUpdate {

        @Test
        @DisplayName("delegates to JacksonMongoCollection#save and returns its result")
        void delegatesToSave() {
            TestRepository repository = repositoryWithCollection();
            TestDocument document = new TestDocument("id-1");
            when(mongoCollection.save(document)).thenReturn(ONE_MATCH_ONE_MODIFIED);

            assertSame(ONE_MATCH_ONE_MODIFIED, repository.insertOrUpdate(document));
            verify(mongoCollection).save(document);
        }

        @Test
        @DisplayName("an upsert-style result is returned as is")
        void returnsTheUntouchedResult() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.save(any(TestDocument.class))).thenReturn(NOTHING_MODIFIED);

            UpdateResult result = repository.insertOrUpdate(new TestDocument(null));

            assertSame(NOTHING_MODIFIED, result);
            assertEquals(0L, result.getMatchedCount());
            assertEquals(0L, result.getModifiedCount());
        }

        @Test
        @DisplayName("a null result from mongojack is propagated as null")
        void propagatesANullResult() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.save(any(TestDocument.class))).thenReturn(null);

            assertNull(repository.insertOrUpdate(new TestDocument("id-1")));
        }

        @Test
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.insertOrUpdate(new TestDocument("id-1")));
        }
    }

    @Nested
    @DisplayName("#findOneById(Object)")
    class FindOneById {

        @ParameterizedTest(name = "id \"{0}\" is forwarded verbatim")
        @CsvSource(delimiter = '|', value = {"507f1f77bcf86cd799439011", "abc", "a|b"})
        void forwardsTheIdVerbatim(String id) {
            TestRepository repository = repositoryWithCollection();
            TestDocument document = new TestDocument(id);
            when(mongoCollection.findOneById(id)).thenReturn(document);

            assertSame(document, repository.findOneById(id));
            verify(mongoCollection).findOneById(id);
        }

        @Test
        @DisplayName("a non String id is forwarded unchanged")
        void forwardsANonStringId() {
            TestRepository repository = repositoryWithCollection();
            Object id = Integer.valueOf(42);
            TestDocument document = new TestDocument("42");
            when(mongoCollection.findOneById(id)).thenReturn(document);

            assertSame(document, repository.findOneById(id));
            verify(mongoCollection).findOneById(id);
        }

        @Test
        @DisplayName("a miss is reported as null")
        void returnsNullForAMiss() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.findOneById("missing")).thenReturn(null);

            assertNull(repository.findOneById("missing"));
        }

        @Test
        @DisplayName("the id is not validated, null reaches mongojack as null")
        void forwardsANullId() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.findOneById(null)).thenReturn(null);

            assertNull(repository.findOneById(null));
            verify(mongoCollection).findOneById(null);
        }

        @Test
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.findOneById("id-1"));
        }
    }

    @Nested
    @DisplayName("#findMany() / #findMany(Bson)")
    class FindMany {

        @Test
        @DisplayName("#findMany() collects the unfiltered find() cursor")
        void collectsTheUnfilteredCursor() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.find()).thenReturn(findIterable);
            fillOnInto(List.of(new TestDocument("a"), new TestDocument("b")));

            List<TestDocument> result = repository.findMany();

            assertEquals(List.of("a", "b"), result.stream().map(TestDocument::get_id).toList());
            verify(mongoCollection).find();
        }

        @Test
        @DisplayName("the cursor is drained into a brand new ArrayList created by the repository")
        void intoReceivesAFreshArrayList() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.find()).thenReturn(findIterable);
            fillOnInto(List.of(new TestDocument("a")));

            List<TestDocument> result = repository.findMany();

            assertTrue(result instanceof ArrayList, "expected ArrayList but was " + result.getClass());
            verify(findIterable).into(any());
        }

        @Test
        @DisplayName("two successive calls return two independent lists")
        void eachCallCreatesANewList() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.find()).thenReturn(findIterable);
            fillOnInto(List.of(new TestDocument("a")));

            List<TestDocument> first = repository.findMany();
            List<TestDocument> second = repository.findMany();

            assertEquals(first, second);
            assertTrue(first != second, "the repository must not reuse a cached list");
        }

        @Test
        @DisplayName("an empty cursor yields an empty list, not null")
        void emptyCursorYieldsAnEmptyList() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.find()).thenReturn(findIterable);
            fillOnInto(List.of());

            assertEquals(List.of(), repository.findMany());
        }

        @Test
        @DisplayName("#findMany(Bson) uses the filtered find(Bson) overload")
        void filtersWithTheGivenBson() {
            TestRepository repository = repositoryWithCollection();
            Bson filter = mock(Bson.class);
            when(mongoCollection.find(filter)).thenReturn(findIterable);
            fillOnInto(List.of(new TestDocument("a")));

            assertEquals(1, repository.findMany(filter).size());

            verify(mongoCollection).find(filter);
            verify(mongoCollection, never()).find();
        }

        @Test
        @DisplayName("the filter is not null-checked and goes to the find(Bson) overload")
        void aNullFilterGoesToTheFilteredOverload() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.find((Bson) null)).thenReturn(findIterable);
            fillOnInto(List.of(new TestDocument("a")));

            assertEquals(1, repository.findMany(null).size());

            verify(mongoCollection).find((Bson) null);
            verify(mongoCollection, never()).find();
        }

        @Test
        @DisplayName("nothing is sorted, limited or skipped: only into() touches the cursor")
        void theCursorIsNotRefined() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.find()).thenReturn(findIterable);
            fillOnInto(List.of());

            repository.findMany();

            verify(mongoCollection).find();
            verify(findIterable).into(any());
            verifyNoMoreInteractions(findIterable);
        }

        @Test
        void unfilteredFindRequiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, repository::findMany);
            verifyNoInteractions(mongoCollection);
        }

        @Test
        void filteredFindRequiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.findMany(mock(Bson.class)));
            verifyNoInteractions(mongoCollection);
        }

        /**
         * Simulates {@code MongoIterable#into(Collection)}: the target receives the documents and is returned.
         */
        private void fillOnInto(List<TestDocument> documents) {
            doAnswer(invocation -> {
                Collection<? super TestDocument> target = invocation.getArgument(0);
                target.addAll(documents);
                return target;
            }).when(findIterable).into(any());
        }
    }

    @Nested
    @DisplayName("#updateById(Object, Bson)")
    class UpdateById {

        @Test
        void delegatesAndReturnsTheResult() {
            TestRepository repository = repositoryWithCollection();
            Bson bson = mock(Bson.class);
            when(mongoCollection.updateById("id-1", bson)).thenReturn(ONE_MATCH_ONE_MODIFIED);

            assertSame(ONE_MATCH_ONE_MODIFIED, repository.updateById("id-1", bson));
        }

        @Test
        @DisplayName("both arguments are forwarded unchanged")
        void forwardsBothArguments() {
            TestRepository repository = repositoryWithCollection();
            Bson bson = mock(Bson.class);
            Object id = new Object();

            repository.updateById(id, bson);

            verify(mongoCollection).updateById(id, bson);
        }

        @Test
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.updateById("id-1", mock(Bson.class)));
        }
    }

    @Nested
    @DisplayName("#replaceOneById(Object, T)")
    class ReplaceOneById {

        @Test
        void delegatesAndReturnsTheResult() {
            TestRepository repository = repositoryWithCollection();
            TestDocument replacement = new TestDocument("id-1");
            when(mongoCollection.replaceOneById("id-1", replacement)).thenReturn(ONE_MATCH_ONE_MODIFIED);

            assertSame(ONE_MATCH_ONE_MODIFIED, repository.replaceOneById("id-1", replacement));
        }

        @Test
        @DisplayName("the id and the replacement document are forwarded as separate arguments")
        void forwardsIdAndDocument() {
            TestRepository repository = repositoryWithCollection();
            TestDocument replacement = new TestDocument("other");

            repository.replaceOneById("id-1", replacement);

            verify(mongoCollection).replaceOneById("id-1", replacement);
        }

        @Test
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class,
                    () -> repository.replaceOneById("id-1", new TestDocument("id-1")));
        }
    }

    @Nested
    @DisplayName("#removeById(Object)")
    class RemoveById {

        @Test
        void delegatesAndReturnsTheResult() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.removeById("id-1")).thenReturn(ONE_DELETED);

            assertSame(ONE_DELETED, repository.removeById("id-1"));
        }

        @Test
        @DisplayName("a zero delete count is reported unchanged")
        void reportsZeroDeletes() {
            TestRepository repository = repositoryWithCollection();
            when(mongoCollection.removeById("missing")).thenReturn(DeleteResult.acknowledged(0L));

            assertEquals(0L, repository.removeById("missing").getDeletedCount());
        }

        @Test
        void requiresTheCollection() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.removeById("id-1"));
        }
    }

    @Nested
    @DisplayName("#doWithMongoClient(Function)")
    class DoWithMongoClientFunction {

        @Test
        @DisplayName("the value produced by the function is returned to the caller")
        void returnsWhatTheFunctionProduces() {
            TestRepository repository = initializedRepository();
            Function<MongoClient, TestDocument> function = client -> new TestDocument("doc-x");

            assertEquals("doc-x", repository.doWithMongoClient(function).get_id());
        }

        @Test
        @DisplayName("the function receives exactly the MongoClient that was injected")
        void passesTheInjectedClientInstance() {
            TestRepository repository = initializedRepository();
            Function<MongoClient, TestDocument> function =
                    client -> new TestDocument(client == mongoClient ? "same" : "different");

            assertEquals("same", repository.doWithMongoClient(function).get_id());
        }

        @Test
        @DisplayName("whatever the function returns is returned, including null")
        void returnsTheFunctionResult() {
            TestRepository repository = initializedRepository();
            Function<MongoClient, TestDocument> function = client -> null;

            assertNull(repository.doWithMongoClient(function));
        }

        @Test
        @DisplayName("the function always runs exactly once")
        void runsTheFunctionOnce() {
            TestRepository repository = initializedRepository();
            int[] calls = new int[1];
            Function<MongoClient, TestDocument> function = client -> {
                calls[0]++;
                return new TestDocument("once");
            };

            repository.doWithMongoClient(function);

            assertEquals(1, calls[0]);
        }

        @Test
        @DisplayName("the Function overload is pinned to the repository document type")
        void theFunctionIsPinnedToTheDocumentType() {
            // MongoRepository#doWithMongoClient(Function<MongoClient, T>) forces the callback to produce a
            // document of the repository type, so an administrative call such as "list collection names"
            // cannot be expressed through this API at all.
            TestRepository repository = initializedRepository();
            Function<MongoClient, TestDocument> function = client -> new TestDocument("only-a-document");

            assertEquals("only-a-document", repository.doWithMongoClient(function).get_id());
        }

        @Test
        @DisplayName("the client guard fires before the function is invoked")
        void requiresTheClient() {
            TestRepository repository = repositoryWithCollection();
            int[] calls = new int[1];
            Function<MongoClient, TestDocument> function = client -> {
                calls[0]++;
                return new TestDocument("never");
            };

            assertThrows(IllegalStateException.class, () -> repository.doWithMongoClient(function));

            assertEquals(0, calls[0]);
            verifyNoInteractions(mongoClient);
        }

        @Test
        @DisplayName("an exception raised inside the function is propagated")
        void propagatesFunctionExceptions() {
            TestRepository repository = initializedRepository();
            Function<MongoClient, TestDocument> function = client -> {
                throw new IllegalStateException("boom");
            };

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.doWithMongoClient(function));

            assertEquals("boom", thrown.getMessage());
        }
    }

    @Nested
    @DisplayName("#doWithMongoClient(Consumer)")
    class DoWithMongoClientConsumer {

        @Test
        @DisplayName("accepts the injected client")
        void acceptsTheClient() {
            TestRepository repository = initializedRepository();
            List<MongoClient> seen = new ArrayList<>();
            Consumer<MongoClient> consumer = seen::add;

            repository.doWithMongoClient(consumer);

            assertEquals(1, seen.size());
            assertSame(mongoClient, seen.get(0));
        }

        @Test
        @DisplayName("the consumer runs exactly once")
        void runsTheConsumerOnce() {
            TestRepository repository = initializedRepository();
            int[] calls = new int[1];
            Consumer<MongoClient> consumer = client -> calls[0]++;

            repository.doWithMongoClient(consumer);

            assertEquals(1, calls[0]);
        }

        @Test
        @DisplayName("the client guard fires before the consumer is invoked")
        void requiresTheClient() {
            TestRepository repository = repositoryWithCollection();
            int[] calls = new int[1];
            Consumer<MongoClient> consumer = client -> calls[0]++;

            assertThrows(IllegalStateException.class, () -> repository.doWithMongoClient(consumer));

            assertEquals(0, calls[0]);
            verifyNoInteractions(mongoClient);
        }

        @Test
        @DisplayName("an exception raised inside the consumer is propagated")
        void propagatesConsumerExceptions() {
            TestRepository repository = initializedRepository();
            Consumer<MongoClient> consumer = client -> {
                throw new IllegalArgumentException("nope");
            };

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> repository.doWithMongoClient(consumer));

            assertEquals("nope", thrown.getMessage());
        }

        @Test
        @DisplayName("the two doWithMongoClient overloads stay distinguishable")
        void overloadsAreIndependent() {
            TestRepository repository = initializedRepository();
            int[] consumerCalls = new int[1];
            int[] functionCalls = new int[1];
            Consumer<MongoClient> consumer = client -> consumerCalls[0]++;
            Function<MongoClient, TestDocument> function = client -> {
                functionCalls[0]++;
                return new TestDocument("x");
            };

            repository.doWithMongoClient(consumer);
            repository.doWithMongoClient(function);

            assertEquals(1, consumerCalls[0]);
            assertEquals(1, functionCalls[0]);
        }
    }

    @Nested
    @DisplayName("#getLogger()")
    class GetLogger {

        @Test
        @DisplayName("names the logger after the runtime subclass, not after the abstract base")
        void namesTheLoggerAfterTheSubclass() {
            assertEquals(TestRepository.class.getName(), new TestRepository().getLogger().getName());
        }

        @Test
        @DisplayName("the name differs between sibling repositories")
        void differsBetweenSiblings() {
            assertEquals(OtherRepository.class.getName(), new OtherRepository().getLogger().getName());
        }

        @Test
        @DisplayName("repeated calls resolve to the same slf4j logger instance")
        void repeatedCallsShareTheLogger() {
            TestRepository repository = new TestRepository();

            assertSame(repository.getLogger(), repository.getLogger());
        }

        @Test
        @DisplayName("a subclass may override it with a cached logger")
        void allowsCachingInASubclass() {
            CachedLoggerRepository repository = new CachedLoggerRepository();

            assertSame(CachedLoggerRepository.LOGGER, repository.getLogger());
        }

        @Test
        @DisplayName("the logger works while the collection and client are still unset")
        void usableBeforeInitialization() {
            assertNotNull(new TestRepository().getLogger());
        }
    }

    @Nested
    @DisplayName("MongoRepository contract")
    class Contract {

        @Test
        void implementsMongoRepository() {
            assertInstanceOf(MongoRepository.class, new TestRepository());
        }

        @Test
        @DisplayName("every collection-backed operation is blocked until the collection is injected")
        void allCollectionBackedPathsAreGuarded() {
            TestRepository repository = new TestRepository();

            assertThrows(IllegalStateException.class, () -> repository.insert(new TestDocument("x")));
            assertThrows(IllegalStateException.class, () -> repository.insertMany(List.of()));
            assertThrows(IllegalStateException.class, () -> repository.insertOrUpdate(new TestDocument("x")));
            assertThrows(IllegalStateException.class, () -> repository.findOneById("x"));
            assertThrows(IllegalStateException.class, repository::findMany);
            assertThrows(IllegalStateException.class, () -> repository.findMany(mock(Bson.class)));
            assertThrows(IllegalStateException.class, () -> repository.updateById("x", mock(Bson.class)));
            assertThrows(IllegalStateException.class, () -> repository.replaceOneById("x", new TestDocument("x")));
            assertThrows(IllegalStateException.class, () -> repository.removeById("x"));

            verifyNoInteractions(mongoCollection);
        }

        @Test
        @DisplayName("the client-backed operations do not need the collection")
        void clientPathsDoNotNeedTheCollection() {
            TestRepository repository = new TestRepository();
            repository.setMongoClient(mongoClient);
            Function<MongoClient, TestDocument> function = client -> new TestDocument("ok");

            assertEquals("ok", repository.doWithMongoClient(function).get_id());
            verifyNoInteractions(mongoCollection);
        }
    }

    // ------------------------------------------------------------- fixtures

    @MongoCollection(name = "test_documents")
    static class TestDocument extends BaseDocument {
        TestDocument(String id) {
            set_id(id);
        }
    }

    @MongoCollection(name = "other_documents")
    static class OtherDocument extends BaseDocument {
    }

    @MongoCollection(name = "plain_documents")
    static class PlainDocument {
    }

    @MongoCollection(name = "blank name")
    static class BlankNameDocument {
    }

    static class UnannotatedDocument {
    }

    @MongoCollection(name = "interface_documents")
    interface DocumentLike {
    }

    static class TestRepository extends AbstractMongoRepository<TestDocument> {
    }

    static class OtherRepository extends AbstractMongoRepository<OtherDocument> {
    }

    static class PlainRepository extends AbstractMongoRepository<PlainDocument> {
    }

    static class BlankNameRepository extends AbstractMongoRepository<BlankNameDocument> {
    }

    static class UnannotatedRepository extends AbstractMongoRepository<UnannotatedDocument> {
    }

    static class InterfaceRepository extends AbstractMongoRepository<DocumentLike> {
    }

    @SuppressWarnings("rawtypes")
    static class RawRepository extends AbstractMongoRepository {
    }

    static class IntermediateRepository extends AbstractMongoRepository<TestDocument> {
    }

    static class DeepRepository extends IntermediateRepository {
    }

    static class CachedLoggerRepository extends AbstractMongoRepository<TestDocument> {

        static final Logger LOGGER = LoggerFactory.getLogger(CachedLoggerRepository.class);

        @Override
        protected Logger getLogger() {
            return LOGGER;
        }
    }
}
