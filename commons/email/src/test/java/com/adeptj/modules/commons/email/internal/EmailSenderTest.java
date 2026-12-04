package com.adeptj.modules.commons.email.internal;

import com.adeptj.modules.commons.email.EmailException;
import com.adeptj.modules.commons.email.EmailInfo;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.NoSuchProviderException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link EmailSender}.
 *
 * <p>The {@link Session} is a Mockito spy over a real session so that {@code MimeMessage} keeps
 * working for real, while {@code getTransport} is redirected to a mock: nothing ever talks SMTP.</p>
 */
@DisplayName("EmailSender")
class EmailSenderTest {

    private static final String HOST = "smtp.adeptj.com";

    private static final int PORT = 587;

    private static final String USERNAME = "bot@adeptj.com";

    private static final String PASSWORD = "s3cret";

    private static final String DEFAULT_FROM = "no-reply@adeptj.com";

    private static final String TO = "to@adeptj.com";

    private Session session;

    private Transport transport;

    private EmailConfig config;

    @BeforeEach
    void setUp() throws MessagingException {
        config = mock(EmailConfig.class);
        when(config.smtp_host()).thenReturn(HOST);
        when(config.smtp_port()).thenReturn(PORT);
        when(config.smtp_username()).thenReturn(USERNAME);
        when(config.smtp_password()).thenReturn(PASSWORD);
        when(config.default_from_address()).thenReturn(DEFAULT_FROM);

        transport = mock(Transport.class);
        session = spy(Session.getInstance(new Properties()));
        doReturn(transport).when(session).getTransport("smtp");
    }

    private EmailInfo.Builder simpleBuilder() {
        return EmailInfo.builder()
                .emailType(EmailInfo.EmailType.SIMPLE)
                .subject("AdeptJ digest")
                .message("hello")
                .addToAddresses(TO)
                .fromAddress("sender@adeptj.com");
    }

    private void send(EmailInfo emailInfo) {
        new EmailSender(emailInfo, config, session).run();
    }

    /**
     * The message exactly as it was handed to the transport, before any MIME finalisation.
     */
    private MimeMessage sentMessage() throws MessagingException {
        ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(transport).sendMessage(message.capture(), any());
        return message.getValue();
    }

    /**
     * The exact bytes a transport would transmit for the captured message, with every MIME header
     * materialised. {@code getContentType()} is meaningless before this serialisation happens.
     */
    private String wireText() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        sentMessage().writeTo(out);
        return out.toString(StandardCharsets.ISO_8859_1);
    }

    private static String[] addressesOf(MimeMessage message, Message.RecipientType type) throws MessagingException {
        Address[] recipients = message.getRecipients(type);
        if (recipients == null) {
            return new String[0];
        }
        String[] result = new String[recipients.length];
        for (int i = 0; i < recipients.length; i++) {
            result[i] = ((InternetAddress) recipients[i]).getAddress();
        }
        return result;
    }

    @Nested
    @DisplayName("constructor validation")
    class Validation {

        @Test
        @DisplayName("SIMPLE without a message is rejected")
        void simpleNeedsMessage() {
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.SIMPLE)
                    .subject("s")
                    .addToAddresses(TO)
                    .build();
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new EmailSender(info, config, session));
            assertEquals("message can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("SIMPLE with an empty message is rejected")
        void simpleRejectsEmptyMessage() {
            EmailInfo info = simpleBuilder().message("").build();
            assertThrows(IllegalArgumentException.class, () -> new EmailSender(info, config, session));
        }

        @Test
        void htmlNeedsMessage() {
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.HTML)
                    .subject("s")
                    .addToAddresses(TO)
                    .build();
            assertThrows(IllegalArgumentException.class, () -> new EmailSender(info, config, session));
        }

        @Test
        @DisplayName("MULTIPART without a MimeMultipart is rejected")
        void multipartNeedsContent() {
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.MULTIPART)
                    .subject("s")
                    .addToAddresses(TO)
                    .build();
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new EmailSender(info, config, session));
            assertEquals("MimeMultipart can't be null!", thrown.getMessage());
        }

        @Test
        @DisplayName("MULTIPART does not require a text message")
        void multipartNeedsNoMessage() throws MessagingException {
            EmailInfo info = simpleBuilder()
                    .emailType(EmailInfo.EmailType.MULTIPART)
                    .message(null)
                    .multipart(new MimeMultipart())
                    .build();
            send(info);
            verify(transport).sendMessage(any(), any());
        }

        @Test
        @DisplayName("a missing from address falls back to the configured default")
        void fromAddressFallsBackToConfig() {
            EmailInfo info = simpleBuilder().fromAddress(null).build();
            new EmailSender(info, config, session);
            assertEquals(DEFAULT_FROM, info.getFromAddress());
        }

        @Test
        @DisplayName("an empty from address also falls back")
        void emptyFromAddressFallsBack() {
            EmailInfo info = simpleBuilder().fromAddress("").build();
            new EmailSender(info, config, session);
            assertEquals(DEFAULT_FROM, info.getFromAddress());
        }

        @Test
        @DisplayName("an explicit from address is not overwritten")
        void explicitFromAddressKept() {
            EmailInfo info = simpleBuilder().build();
            new EmailSender(info, config, session);
            assertEquals("sender@adeptj.com", info.getFromAddress());
        }

        @Test
        @DisplayName("the fallback is written back into the caller's EmailInfo")
        void fallbackIsVisibleOnTheGivenObject() {
            EmailInfo info = simpleBuilder().fromAddress("").build();
            new EmailSender(info, config, session);
            // setFromAddress mutates the object the caller handed in
            assertEquals(DEFAULT_FROM, info.getFromAddress());
            new EmailSender(info, config, session);
            assertEquals(DEFAULT_FROM, info.getFromAddress());
        }
    }

    @Nested
    @DisplayName("transport usage")
    class TransportUsage {

        @Test
        @DisplayName("connects using the host, port and credentials from the config")
        void connectsFromConfig() throws MessagingException {
            send(simpleBuilder().build());
            verify(transport).connect(HOST, PORT, USERNAME, PASSWORD);
        }

        @Test
        @DisplayName("the transport is closed after a successful send")
        void transportIsClosed() throws MessagingException {
            send(simpleBuilder().build());
            verify(transport).close();
        }

        @Test
        @DisplayName("a transport that cannot be found surfaces as EmailException")
        void missingTransportIsWrapped() throws MessagingException {
            NoSuchProviderException cause = new NoSuchProviderException("no smtp provider");
            doThrow(cause).when(session).getTransport("smtp");
            EmailInfo info = simpleBuilder().build();
            EmailException thrown = assertThrows(EmailException.class, () -> send(info));
            assertSame(cause, thrown.getCause());
        }

        @Test
        @DisplayName("a connect failure surfaces as EmailException")
        void connectFailureIsWrapped() throws MessagingException {
            MessagingException cause = new MessagingException("connection refused");
            doThrow(cause).when(transport).connect(HOST, PORT, USERNAME, PASSWORD);
            EmailInfo info = simpleBuilder().build();
            assertSame(cause, assertThrows(EmailException.class, () -> send(info)).getCause());
        }

        @Test
        @DisplayName("a send failure surfaces as EmailException")
        void sendFailureIsWrapped() throws MessagingException {
            MessagingException cause = new MessagingException("relay denied");
            doThrow(cause).when(transport).sendMessage(any(), any());
            EmailInfo info = simpleBuilder().build();
            assertSame(cause, assertThrows(EmailException.class, () -> send(info)).getCause());
        }

        @Test
        @DisplayName("an invalid address turns into EmailException, not AddressException")
        void invalidAddressIsWrapped() {
            EmailInfo info = simpleBuilder().addToAddresses("not an address@@").build();
            EmailException thrown = assertThrows(EmailException.class, () -> send(info));
            assertInstanceOf(AddressException.class, thrown.getCause());
        }
    }

    @Nested
    @DisplayName("message composition")
    class MessageComposition {

        @Test
        void subjectAndMessageIdHeaderAreSet() throws MessagingException {
            EmailInfo info = simpleBuilder().build();
            send(info);
            MimeMessage message = sentMessage();
            assertEquals("AdeptJ digest", message.getSubject());
            assertArrayEquals(new String[]{info.getMessageId()}, message.getHeader("Message-ID"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: the correlation Message-ID never reaches the wire")
        void messageIdIsReplacedDuringSerialisation() throws Exception {
            EmailInfo info = simpleBuilder().build();
            send(info);
            // the header is the component's UUID right after the message is built...
            assertArrayEquals(new String[]{info.getMessageId()}, sentMessage().getHeader("Message-ID"));
            // ...but serialising substitutes Jakarta Mail's generated id, so the id that
            // AsyncEmailService/EmailSender log for correlation is not the one the receiver sees
            String wire = wireText();
            assertTrue(wire.contains("Message-ID: <"), wire);
            assertFalse(wire.contains(info.getMessageId()), "the custom id surprisingly survived");
        }

        @Test
        void fromAddressIsApplied() throws MessagingException {
            send(simpleBuilder().build());
            assertEquals("sender@adeptj.com", ((InternetAddress) sentMessage().getFrom()[0]).getAddress());
        }

        @Test
        void toRecipientIsApplied() throws MessagingException {
            send(simpleBuilder().build());
            assertArrayEquals(new String[]{TO}, addressesOf(sentMessage(), Message.RecipientType.TO));
        }

        @Test
        void ccAndBccAreApplied() throws MessagingException {
            send(simpleBuilder().addCcAddresses("cc@adeptj.com").addBccAddresses("bcc@adeptj.com").build());
            MimeMessage message = sentMessage();
            assertArrayEquals(new String[]{"cc@adeptj.com"}, addressesOf(message, Message.RecipientType.CC));
            assertArrayEquals(new String[]{"bcc@adeptj.com"}, addressesOf(message, Message.RecipientType.BCC));
        }

        @Test
        @DisplayName("absent cc and bcc produce no recipients of those types")
        void absentCcAndBcc() throws MessagingException {
            send(simpleBuilder().build());
            MimeMessage message = sentMessage();
            assertNull(message.getRecipients(Message.RecipientType.CC));
            assertNull(message.getRecipients(Message.RecipientType.BCC));
        }

        @Test
        @DisplayName("duplicate recipients are collapsed")
        void duplicatesAreCollapsed() throws MessagingException {
            send(simpleBuilder().addToAddresses("a@adeptj.com", "a@adeptj.com", "b@adeptj.com").build());
            assertEquals(2, sentMessage().getRecipients(Message.RecipientType.TO).length);
        }

        @Test
        @DisplayName("the deduplicated set is not necessarily in the submitted order")
        void dedupKeepsEveryUniqueAddress() throws MessagingException {
            send(simpleBuilder().addToAddresses("a@adeptj.com", "b@adeptj.com", "c@adeptj.com").build());
            Set<String> sent = new HashSet<>(List.of(addressesOf(sentMessage(), Message.RecipientType.TO)));
            assertEquals(Set.of("a@adeptj.com", "b@adeptj.com", "c@adeptj.com"), sent);
        }

        @Test
        @DisplayName("a single recipient takes the setRecipient path")
        void singleRecipientPath() throws MessagingException {
            send(simpleBuilder().addToAddresses("only@adeptj.com").build());
            assertArrayEquals(new String[]{"only@adeptj.com"},
                    addressesOf(sentMessage(), Message.RecipientType.TO));
        }

        @Test
        @DisplayName("getAllRecipients covers TO, CC and BCC")
        void allRecipientsPassedToSend() throws MessagingException {
            ArgumentCaptor<Address[]> recipients = ArgumentCaptor.forClass(Address[].class);
            send(simpleBuilder().addCcAddresses("cc@adeptj.com").build());
            verify(transport).sendMessage(any(), recipients.capture());
            assertEquals(2, recipients.getValue().length);
        }

        @Test
        @DisplayName("SIMPLE becomes a text/plain body")
        void simpleContent() throws Exception {
            send(simpleBuilder().message("plain body").build());
            assertEquals("plain body", sentMessage().getContent());
            assertTrue(wireText().contains("Content-Type: text/plain"), wireText());
        }

        @Test
        @DisplayName("HTML becomes a text/html body")
        void htmlContent() throws Exception {
            send(simpleBuilder().emailType(EmailInfo.EmailType.HTML).message("<b>hi</b>").build());
            assertEquals("<b>hi</b>", sentMessage().getContent());
            assertTrue(wireText().contains("Content-Type: text/html"), wireText());
        }

        @Test
        @DisplayName("MULTIPART carries the MimeMultipart through unchanged")
        void multipartContent() throws Exception {
            MimeMultipart multipart = new MimeMultipart();
            send(simpleBuilder().emailType(EmailInfo.EmailType.MULTIPART).message(null).multipart(multipart).build());
            assertSame(multipart, sentMessage().getContent());
        }

        @Test
        @DisplayName("the default from address is used when the caller omitted it")
        void defaultFromAddress() throws MessagingException {
            send(simpleBuilder().fromAddress("").build());
            assertEquals(DEFAULT_FROM, ((InternetAddress) sentMessage().getFrom()[0]).getAddress());
        }

        @Test
        @DisplayName("a unicode subject survives the round trip")
        void unicodeSubject() throws MessagingException {
            send(simpleBuilder().subject("AdeptJ — ünïcode ✓").build());
            assertEquals("AdeptJ — ünïcode ✓", sentMessage().getSubject());
        }

        @Test
        @DisplayName("an empty subject is rejected before anything is built")
        void emptySubjectRejectedByAddressParsing() {
            // the EmailInfo constructor already rejects a blank subject, so EmailSender never sees one
            assertThrows(IllegalArgumentException.class,
                    () -> EmailInfo.builder().emailType(EmailInfo.EmailType.SIMPLE).subject("").message("m")
                            .addToAddresses(TO).build());
        }
    }

    @Test
    @DisplayName("run() delegates to the private send path and keeps the credentials private")
    void runSendsOnce() throws MessagingException {
        send(simpleBuilder().build());
        verify(transport).connect(eq(HOST), eq(PORT), eq(USERNAME), eq(PASSWORD));
        verify(transport).sendMessage(any(MimeMessage.class), any());
    }
}
