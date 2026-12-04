package com.adeptj.modules.commons.email.internal;

import com.adeptj.modules.commons.email.EmailInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AsyncEmailService}.
 *
 * <p>No test contacts a mail server: submissions that really run are pointed at
 * {@code 127.0.0.1:1}, which refuses immediately. Every service created by a test is stopped and
 * drained in {@link #tearDown()} so no worker thread outlives the test.</p>
 */
@DisplayName("AsyncEmailService")
class AsyncEmailServiceTest {

    /**
     * Nothing listens on port 1, so a pooled send fails at once instead of hanging.
     */
    private static final String LOOPBACK = "127.0.0.1";

    private static final int REFUSED_PORT = 1;

    private final List<AsyncEmailService> started = new ArrayList<>();

    private EmailConfig config;

    @BeforeEach
    void setUp() {
        this.config = mock(EmailConfig.class);
        when(this.config.smtp_host()).thenReturn(LOOPBACK);
        when(this.config.smtp_port()).thenReturn(REFUSED_PORT);
        when(this.config.smtp_username()).thenReturn("bot@adeptj.com");
        when(this.config.smtp_password()).thenReturn("secret");
        when(this.config.default_from_address()).thenReturn("no-reply@adeptj.com");
        when(this.config.debug()).thenReturn(false);
        when(this.config.thread_pool_size()).thenReturn(2);
        when(this.config.thread_pool_queue_size()).thenReturn(10);
    }

    @AfterEach
    void tearDown() throws Exception {
        for (AsyncEmailService service : this.started) {
            service.stop();
            ThreadPoolExecutor executor = executorOf(service);
            assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS), "send executor did not drain");
        }
    }

    /**
     * Creates a service and registers it for shutdown and draining.
     */
    private AsyncEmailService start(EmailConfig config) throws Exception {
        AsyncEmailService service = new AsyncEmailService(config);
        this.started.add(service);
        return service;
    }

    private static ThreadPoolExecutor executorOf(AsyncEmailService service) throws Exception {
        Field field = AsyncEmailService.class.getDeclaredField("emailExecutorService");
        field.setAccessible(true);
        return (ThreadPoolExecutor) field.get(service);
    }

    private EmailInfo validEmail() {
        return EmailInfo.builder()
                .emailType(EmailInfo.EmailType.SIMPLE)
                .subject("AdeptJ")
                .message("hello")
                .addToAddresses("to@adeptj.com")
                .fromAddress("from@adeptj.com")
                .build();
    }

    @Nested
    @DisplayName("activation")
    class Activation {

        @Test
        void activatesWithUsablePoolSettings() throws Exception {
            start(config);
        }

        @ParameterizedTest(name = "queue size {0} is rejected")
        @ValueSource(ints = {0, -1})
        void invalidQueueSizeFailsActivation(int queueSize) {
            when(config.thread_pool_queue_size()).thenReturn(queueSize);
            assertThrows(IllegalArgumentException.class, () -> new AsyncEmailService(config));
        }

        @ParameterizedTest(name = "pool size {0} is rejected")
        @ValueSource(ints = {0, -5})
        void invalidPoolSizeFailsActivation(int poolSize) {
            when(config.thread_pool_size()).thenReturn(poolSize);
            assertThrows(IllegalArgumentException.class, () -> new AsyncEmailService(config));
        }

        @Test
        @DisplayName("the work queue is bounded by thread_pool_queue_size")
        void queueIsBounded() throws Exception {
            when(config.thread_pool_queue_size()).thenReturn(3);
            AsyncEmailService service = start(config);
            assertEquals(3, executorOf(service).getQueue().remainingCapacity());
        }

        @Test
        @DisplayName("maximum pool size comes from thread_pool_size")
        void poolSizeIsApplied() throws Exception {
            when(config.thread_pool_size()).thenReturn(7);
            AsyncEmailService service = start(config);
            ThreadPoolExecutor executor = executorOf(service);
            assertEquals(7, executor.getMaximumPoolSize());
            assertEquals(0, executor.getCorePoolSize(), "threads are only created on demand");
        }

        @Test
        @DisplayName("the rejection policy aborts rather than running on the caller")
        void rejectionPolicyIsAbort() throws Exception {
            AsyncEmailService service = start(config);
            assertInstanceOf(ThreadPoolExecutor.AbortPolicy.class,
                    executorOf(service).getRejectedExecutionHandler());
        }
    }

    @Nested
    @DisplayName("#sendEmail")
    class SendEmail {

        @Test
        @DisplayName("accepts a valid message without waiting for delivery")
        void returnsBeforeDelivery() throws Exception {
            AsyncEmailService service = start(config);
            assertDoesNotThrow(() -> service.sendEmail(validEmail()));
        }

        @Test
        @DisplayName("message validation happens synchronously on the caller thread")
        void validationIsSynchronous() throws Exception {
            AsyncEmailService service = start(config);
            EmailInfo withoutMessage = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.SIMPLE)
                    .subject("AdeptJ")
                    .addToAddresses("to@adeptj.com")
                    .build();
            // EmailSender is built while evaluating the argument to execute(..), so the caller sees it
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> service.sendEmail(withoutMessage));
            assertEquals("message can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("multipart validation is synchronous too")
        void multipartValidationIsSynchronous() throws Exception {
            AsyncEmailService service = start(config);
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.MULTIPART)
                    .subject("AdeptJ")
                    .addToAddresses("to@adeptj.com")
                    .build();
            assertThrows(IllegalArgumentException.class, () -> service.sendEmail(info));
        }

        @Test
        @DisplayName("a saturated pool rejects on the caller thread instead of blocking")
        void saturatedPoolRejects() throws Exception {
            when(config.thread_pool_size()).thenReturn(1);
            when(config.thread_pool_queue_size()).thenReturn(1);
            AsyncEmailService service = start(config);
            ThreadPoolExecutor executor = executorOf(service);

            // Pin the only worker deterministically so the queue and the rejection become observable.
            CountDownLatch running = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            executor.execute(() -> {
                running.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(running.await(10, TimeUnit.SECONDS), "worker never started");
            try {
                service.sendEmail(validEmail());              // takes the single queue slot
                assertThrows(RejectedExecutionException.class, () -> service.sendEmail(validEmail()));
            } finally {
                release.countDown();
            }
        }

        @Test
        @DisplayName("the same service accepts many messages")
        void acceptsManyMessages() throws Exception {
            AsyncEmailService service = start(config);
            for (int i = 0; i < 5; i++) {
                service.sendEmail(validEmail());
            }
        }

        @Test
        @DisplayName("a null EmailInfo fails on the caller thread")
        void nullEmailInfoRejected() throws Exception {
            AsyncEmailService service = start(config);
            // EmailSender dereferences the info while validating it
            assertThrows(NullPointerException.class, () -> service.sendEmail(null));
        }
    }

    @Nested
    @DisplayName("#stop")
    class Stop {

        @Test
        @DisplayName("deactivating rejects further submissions")
        void rejectsAfterShutdown() throws Exception {
            AsyncEmailService service = new AsyncEmailService(config);
            service.stop();
            assertThrows(RejectedExecutionException.class, () -> service.sendEmail(validEmail()));
        }

        @Test
        @DisplayName("stopping twice is harmless")
        void stopIsRepeatable() throws Exception {
            AsyncEmailService service = new AsyncEmailService(config);
            service.stop();
            service.stop();
        }
    }
}
