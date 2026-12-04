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

package com.adeptj.modules.data.mongodb.internal;

import com.mongodb.ClientBulkWriteException;
import com.mongodb.ClientSessionOptions;
import com.mongodb.MongoDriverInformation;
import com.mongodb.ReadConcern;
import com.mongodb.ReadPreference;
import com.mongodb.WriteConcern;
import com.mongodb.client.ChangeStreamIterable;
import com.mongodb.client.ClientSession;
import com.mongodb.client.ListDatabasesIterable;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCluster;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.MongoIterable;
import com.mongodb.client.model.bulk.ClientBulkWriteOptions;
import com.mongodb.client.model.bulk.ClientBulkWriteResult;
import com.mongodb.client.model.bulk.ClientNamespacedWriteModel;
import com.mongodb.connection.ClusterDescription;
import org.bson.Document;
import org.bson.codecs.configuration.CodecRegistry;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link MongoClientWrapper}, the defensive {@link MongoClient} handed out to repositories.
 *
 * <p>Every method of the driver interface is covered: it must forward verbatim to the wrapped client and hand
 * the delegate's result straight back. The single deliberate deviation is {@code close()}, which is blocked so a
 * repository cannot shut down the shared cluster.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MongoClientWrapper")
class MongoClientWrapperTest {

    @Mock
    private MongoClient delegate;

    private MongoClientWrapper wrapper;

    @BeforeEach
    void createWrapper() {
        wrapper = new MongoClientWrapper(delegate);
    }

    @Nested
    @DisplayName("#close()")
    class Close {

        @Test
        @DisplayName("closing the wrapper is refused with the exact message")
        void refusesToClose() {
            UnsupportedOperationException thrown = assertThrows(UnsupportedOperationException.class, wrapper::close);

            assertEquals("MongoClient can't be closed by the consumer!!", thrown.getMessage());
        }

        @Test
        @DisplayName("the wrapped client is NOT closed when the wrapper is closed")
        void doesNotCloseTheDelegate() {
            assertThrows(UnsupportedOperationException.class, wrapper::close);

            verify(delegate, never()).close();
        }

        @Test
        @DisplayName("try-with-resources on the wrapper always throws, it is not a usable resource")
        void tryWithResourcesThrows() {
            assertThrows(UnsupportedOperationException.class, () -> {
                try (MongoClient client = wrapper) {
                    client.getDatabase("any");
                }
            });
        }

        @Test
        @DisplayName("repeated attempts keep failing, the wrapper is not stateful")
        void repeatedAttemptsKeepFailing() {
            assertThrows(UnsupportedOperationException.class, wrapper::close);
            assertThrows(UnsupportedOperationException.class, wrapper::close);

            verify(delegate, never()).close();
        }
    }

    @Nested
    @DisplayName("settings accessors")
    class SettingsAccessors {

        @Test
        void delegatesGetCodecRegistry() {
            CodecRegistry registry = mock(CodecRegistry.class);
            when(delegate.getCodecRegistry()).thenReturn(registry);

            assertSame(registry, wrapper.getCodecRegistry());
            verify(delegate).getCodecRegistry();
        }

        @Test
        void delegatesGetReadPreference() {
            ReadPreference preference = ReadPreference.primaryPreferred();
            when(delegate.getReadPreference()).thenReturn(preference);

            assertSame(preference, wrapper.getReadPreference());
        }

        @Test
        void delegatesGetWriteConcern() {
            WriteConcern concern = WriteConcern.ACKNOWLEDGED;
            when(delegate.getWriteConcern()).thenReturn(concern);

            assertSame(concern, wrapper.getWriteConcern());
        }

        @Test
        void delegatesGetReadConcern() {
            ReadConcern concern = ReadConcern.MAJORITY;
            when(delegate.getReadConcern()).thenReturn(concern);

            assertSame(concern, wrapper.getReadConcern());
        }

        @Test
        @DisplayName("the TimeUnit argument is forwarded unchanged")
        void delegatesGetTimeout() {
            when(delegate.getTimeout(TimeUnit.SECONDS)).thenReturn(30L);

            assertEquals(30L, wrapper.getTimeout(TimeUnit.SECONDS));
            verify(delegate).getTimeout(TimeUnit.SECONDS);
        }

        @Test
        @DisplayName("a null timeout is forwarded as null rather than 0")
        void forwardsANullTimeout() {
            when(delegate.getTimeout(TimeUnit.MILLISECONDS)).thenReturn(null);

            assertNull(wrapper.getTimeout(TimeUnit.MILLISECONDS));
        }

        @Test
        void delegatesGetClusterDescription() {
            ClusterDescription description = mock(ClusterDescription.class);
            when(delegate.getClusterDescription()).thenReturn(description);

            assertSame(description, wrapper.getClusterDescription());
        }
    }

    @Nested
    @DisplayName("withXxx mutators")
    class Mutators {

        @Test
        void delegatesWithCodecRegistry() {
            CodecRegistry registry = mock(CodecRegistry.class);
            MongoCluster cluster = mock(MongoCluster.class);
            when(delegate.withCodecRegistry(registry)).thenReturn(cluster);

            assertSame(cluster, wrapper.withCodecRegistry(registry));
        }

        @Test
        void delegatesWithReadPreference() {
            ReadPreference preference = ReadPreference.secondary();
            MongoCluster cluster = mock(MongoCluster.class);
            when(delegate.withReadPreference(preference)).thenReturn(cluster);

            assertSame(cluster, wrapper.withReadPreference(preference));
        }

        @Test
        void delegatesWithWriteConcern() {
            WriteConcern concern = WriteConcern.JOURNALED;
            MongoCluster cluster = mock(MongoCluster.class);
            when(delegate.withWriteConcern(concern)).thenReturn(cluster);

            assertSame(cluster, wrapper.withWriteConcern(concern));
        }

        @Test
        void delegatesWithReadConcern() {
            ReadConcern concern = ReadConcern.LOCAL;
            MongoCluster cluster = mock(MongoCluster.class);
            when(delegate.withReadConcern(concern)).thenReturn(cluster);

            assertSame(cluster, wrapper.withReadConcern(concern));
        }

        @Test
        @DisplayName("both timeout arguments are forwarded")
        void delegatesWithTimeout() {
            MongoCluster cluster = mock(MongoCluster.class);
            when(delegate.withTimeout(5L, TimeUnit.MINUTES)).thenReturn(cluster);

            assertSame(cluster, wrapper.withTimeout(5L, TimeUnit.MINUTES));
            verify(delegate).withTimeout(5L, TimeUnit.MINUTES);
        }
    }

    @Nested
    @DisplayName("#getDatabase(String) / #startSession()")
    class DatabaseAndSessions {

        @Test
        void delegatesGetDatabase() {
            MongoDatabase database = mock(MongoDatabase.class);
            when(delegate.getDatabase("adeptj")).thenReturn(database);

            assertSame(database, wrapper.getDatabase("adeptj"));
            verify(delegate).getDatabase("adeptj");
        }

        @Test
        @DisplayName("an empty database name is not validated and is forwarded")
        void forwardsAnEmptyDatabaseName() {
            MongoDatabase database = mock(MongoDatabase.class);
            when(delegate.getDatabase("")).thenReturn(database);

            assertSame(database, wrapper.getDatabase(""));
        }

        @Test
        @DisplayName("a null database name is forwarded to the delegate")
        void forwardsANullDatabaseName() {
            MongoDatabase database = mock(MongoDatabase.class);
            when(delegate.getDatabase(null)).thenReturn(database);

            assertSame(database, wrapper.getDatabase(null));
        }

        @Test
        void delegatesStartSession() {
            ClientSession session = mock(ClientSession.class);
            when(delegate.startSession()).thenReturn(session);

            assertSame(session, wrapper.startSession());
            verify(delegate).startSession();
        }

        @Test
        @DisplayName("the session options are forwarded to the two arg overload")
        void delegatesStartSessionWithOptions() {
            ClientSessionOptions options = ClientSessionOptions.builder().causallyConsistent(true).build();
            ClientSession session = mock(ClientSession.class);
            when(delegate.startSession(options)).thenReturn(session);

            assertSame(session, wrapper.startSession(options));
            verify(delegate).startSession(options);
        }

        @Test
        @DisplayName("startSession() and startSession(options) are separate delegations")
        void doesNotConfuseTheStartSessionOverloads() {
            ClientSessionOptions plain = ClientSessionOptions.builder().build();
            ClientSessionOptions causal = ClientSessionOptions.builder().causallyConsistent(true).build();

            wrapper.startSession();
            wrapper.startSession(plain);
            wrapper.startSession(causal);

            verify(delegate).startSession();
            verify(delegate).startSession(plain);
            verify(delegate).startSession(causal);
            verifyNoMoreInteractions(delegate);
        }
    }

    @Nested
    @DisplayName("listDatabaseNames / listDatabases")
    class ListingDatabases {

        @Test
        void delegatesListDatabaseNames() {
            @SuppressWarnings("unchecked")
            MongoIterable<String> iterable = mock(MongoIterable.class);
            when(delegate.listDatabaseNames()).thenReturn(iterable);

            assertSame(iterable, wrapper.listDatabaseNames());
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesListDatabaseNamesWithSession() {
            ClientSession session = mock(ClientSession.class);
            MongoIterable<String> iterable = mock(MongoIterable.class);
            when(delegate.listDatabaseNames(session)).thenReturn(iterable);

            assertSame(iterable, wrapper.listDatabaseNames(session));
            verify(delegate).listDatabaseNames(session);
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesListDatabases() {
            ListDatabasesIterable<Document> iterable = mock(ListDatabasesIterable.class);
            when(delegate.listDatabases()).thenReturn(iterable);

            assertSame(iterable, wrapper.listDatabases());
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesListDatabasesWithSession() {
            ClientSession session = mock(ClientSession.class);
            ListDatabasesIterable<Document> iterable = mock(ListDatabasesIterable.class);
            when(delegate.listDatabases(session)).thenReturn(iterable);

            assertSame(iterable, wrapper.listDatabases(session));
            verify(delegate).listDatabases(session);
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesListDatabasesWithResultClass() {
            ListDatabasesIterable<Document> iterable = mock(ListDatabasesIterable.class);
            when(delegate.listDatabases(Document.class)).thenReturn(iterable);

            assertSame(iterable, wrapper.listDatabases(Document.class));
            verify(delegate).listDatabases(Document.class);
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesListDatabasesWithSessionAndResultClass() {
            ClientSession session = mock(ClientSession.class);
            ListDatabasesIterable<String> iterable = mock(ListDatabasesIterable.class);
            when(delegate.listDatabases(session, String.class)).thenReturn(iterable);

            assertSame(iterable, wrapper.listDatabases(session, String.class));
            verify(delegate).listDatabases(session, String.class);
        }

        @Test
        @DisplayName("all four listDatabases overloads can be told apart")
        @SuppressWarnings("unchecked")
        void everyListDatabasesOverloadIsDistinct() {
            ClientSession session = mock(ClientSession.class);
            ListDatabasesIterable<Document> plain = mock(ListDatabasesIterable.class);
            ListDatabasesIterable<Document> withSession = mock(ListDatabasesIterable.class);
            ListDatabasesIterable<Document> withClass = mock(ListDatabasesIterable.class);
            ListDatabasesIterable<Document> withBoth = mock(ListDatabasesIterable.class);
            when(delegate.listDatabases()).thenReturn(plain);
            when(delegate.listDatabases(session)).thenReturn(withSession);
            when(delegate.listDatabases(Document.class)).thenReturn(withClass);
            when(delegate.listDatabases(session, Document.class)).thenReturn(withBoth);

            assertSame(plain, wrapper.listDatabases());
            assertSame(withSession, wrapper.listDatabases(session));
            assertSame(withClass, wrapper.listDatabases(Document.class));
            assertSame(withBoth, wrapper.listDatabases(session, Document.class));
        }
    }

    @Nested
    @DisplayName("watch")
    class Watching {

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchAll() {
            ChangeStreamIterable<Document> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch()).thenReturn(iterable);

            assertSame(iterable, wrapper.watch());
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithResultClass() {
            ChangeStreamIterable<Document> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(Document.class)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(Document.class));
            verify(delegate).watch(Document.class);
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithPipeline() {
            List<Bson> pipeline = List.of(mock(Bson.class));
            ChangeStreamIterable<Document> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(pipeline)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(pipeline));
            verify(delegate).watch(pipeline);
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithPipelineAndResultClass() {
            List<Bson> pipeline = List.of(mock(Bson.class));
            ChangeStreamIterable<String> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(pipeline, String.class)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(pipeline, String.class));
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithSession() {
            ClientSession session = mock(ClientSession.class);
            ChangeStreamIterable<Document> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(session)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(session));
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithSessionAndResultClass() {
            ClientSession session = mock(ClientSession.class);
            ChangeStreamIterable<String> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(session, String.class)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(session, String.class));
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithSessionAndPipeline() {
            ClientSession session = mock(ClientSession.class);
            List<Bson> pipeline = List.of(mock(Bson.class));
            ChangeStreamIterable<Document> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(session, pipeline)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(session, pipeline));
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesWatchWithSessionPipelineAndResultClass() {
            ClientSession session = mock(ClientSession.class);
            List<Bson> pipeline = List.of(mock(Bson.class));
            ChangeStreamIterable<String> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(session, pipeline, String.class)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(session, pipeline, String.class));
            verify(delegate).watch(session, pipeline, String.class);
        }

        @Test
        @DisplayName("an empty pipeline is forwarded as an empty list, not as the no-arg overload")
        @SuppressWarnings("unchecked")
        void forwardsAnEmptyPipeline() {
            List<Bson> pipeline = List.of();
            ChangeStreamIterable<Document> iterable = mock(ChangeStreamIterable.class);
            when(delegate.watch(pipeline)).thenReturn(iterable);

            assertSame(iterable, wrapper.watch(pipeline));
            verify(delegate).watch(pipeline);
            verifyNoMoreInteractions(delegate);
        }
    }

    @Nested
    @DisplayName("bulkWrite")
    class BulkWrite {

        @Test
        @SuppressWarnings("unchecked")
        void delegatesBulkWrite() throws ClientBulkWriteException {
            List<ClientNamespacedWriteModel> models = List.of(mock(ClientNamespacedWriteModel.class));
            ClientBulkWriteResult result = mock(ClientBulkWriteResult.class);
            when(delegate.bulkWrite(models)).thenReturn(result);

            assertSame(result, wrapper.bulkWrite(models));
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesBulkWriteWithOptions() throws ClientBulkWriteException {
            List<ClientNamespacedWriteModel> models = List.of(mock(ClientNamespacedWriteModel.class));
            ClientBulkWriteOptions options = mock(ClientBulkWriteOptions.class);
            ClientBulkWriteResult result = mock(ClientBulkWriteResult.class);
            when(delegate.bulkWrite(models, options)).thenReturn(result);

            assertSame(result, wrapper.bulkWrite(models, options));
            verify(delegate).bulkWrite(models, options);
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesBulkWriteWithSession() throws ClientBulkWriteException {
            ClientSession session = mock(ClientSession.class);
            List<ClientNamespacedWriteModel> models = List.of(mock(ClientNamespacedWriteModel.class));
            ClientBulkWriteResult result = mock(ClientBulkWriteResult.class);
            when(delegate.bulkWrite(session, models)).thenReturn(result);

            assertSame(result, wrapper.bulkWrite(session, models));
        }

        @Test
        @SuppressWarnings("unchecked")
        void delegatesBulkWriteWithSessionAndOptions() throws ClientBulkWriteException {
            ClientSession session = mock(ClientSession.class);
            List<ClientNamespacedWriteModel> models = List.of(mock(ClientNamespacedWriteModel.class));
            ClientBulkWriteOptions options = mock(ClientBulkWriteOptions.class);
            ClientBulkWriteResult result = mock(ClientBulkWriteResult.class);
            when(delegate.bulkWrite(session, models, options)).thenReturn(result);

            assertSame(result, wrapper.bulkWrite(session, models, options));
            verify(delegate).bulkWrite(session, models, options);
        }

        @Test
        @DisplayName("a driver exception raised by the delegate is propagated untouched")
        void propagatesDriverExceptions() throws ClientBulkWriteException {
            List<ClientNamespacedWriteModel> models = List.of();
            ClientBulkWriteException failure = mock(ClientBulkWriteException.class);
            org.mockito.Mockito.doThrow(failure).when(delegate).bulkWrite(models);

            assertSame(failure, assertThrows(ClientBulkWriteException.class, () -> wrapper.bulkWrite(models)));
        }

        @Test
        @DisplayName("an empty model list is forwarded, not short circuited")
        @SuppressWarnings("unchecked")
        void forwardsAnEmptyModelList() throws ClientBulkWriteException {
            List<ClientNamespacedWriteModel> models = List.of();
            ClientBulkWriteResult result = mock(ClientBulkWriteResult.class);
            when(delegate.bulkWrite(models)).thenReturn(result);

            assertSame(result, wrapper.bulkWrite(models));
        }
    }

    @Nested
    @DisplayName("#appendMetadata(MongoDriverInformation)")
    class AppendMetadata {

        @Test
        void delegatesVoidCall() {
            MongoDriverInformation information = MongoDriverInformation.builder().build();

            wrapper.appendMetadata(information);

            verify(delegate).appendMetadata(information);
            verifyNoMoreInteractions(delegate);
        }

        @Test
        @DisplayName("a null metadata argument is forwarded to the delegate")
        void forwardsNull() {
            wrapper.appendMetadata(null);

            verify(delegate).appendMetadata(null);
        }
    }

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("the wrapper is a MongoClient so repositories can use it transparently")
        void isAMongoClient() {
            assertNotNull(wrapper);
            assertTrue(wrapper instanceof MongoClient);
            assertTrue(wrapper instanceof MongoCluster);
        }

        @Test
        @DisplayName("the constructor does not null check the delegate, so a bad wiring fails only on first use")
        void doesNotValidateTheDelegate() {
            MongoClientWrapper nullDelegateWrapper = new MongoClientWrapper(null);

            assertThrows(NullPointerException.class, nullDelegateWrapper::listDatabaseNames);
        }

        @Test
        @DisplayName("constructing the wrapper touches the delegate not at all")
        void constructionIsLazy() {
            MongoClient freshDelegate = mock(MongoClient.class);

            new MongoClientWrapper(freshDelegate);

            verifyNoInteractions(freshDelegate);
        }
    }
}
