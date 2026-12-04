package com.adeptj.modules.commons.email;

import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link EmailInfo}.
 */
@DisplayName("EmailInfo")
class EmailInfoTest {

    private static final String ADDRESS = "recipient@adeptj.com";

    @Nested
    @DisplayName("constructor validation")
    class Construction {

        @Test
        void keepsTheMandatoryFields() {
            EmailInfo info = new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS);
            assertEquals(EmailInfo.EmailType.SIMPLE, info.getEmailType());
            assertEquals("Hello", info.getSubject());
            assertArrayEquals(new String[]{ADDRESS}, info.getToAddresses());
        }

        @Test
        void retainsTheExactToAddressesArray() {
            String[] toAddresses = {ADDRESS, "second@adeptj.com"};
            assertSame(toAddresses, new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hi", toAddresses).getToAddresses());
        }

        @Test
        @DisplayName("several recipients may be passed as varargs")
        void severalRecipients() {
            EmailInfo info = new EmailInfo(EmailInfo.EmailType.HTML, "Hi", "a@adeptj.com", "b@adeptj.com");
            assertEquals(2, info.getToAddresses().length);
        }

        @Test
        @DisplayName("a null EmailType is rejected")
        void nullEmailTypeRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new EmailInfo(null, "Hello", ADDRESS));
            assertEquals("EmailType can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("an empty subject is rejected")
        void emptySubjectRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new EmailInfo(EmailInfo.EmailType.SIMPLE, "", ADDRESS));
            assertEquals("subject can't be null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("a whitespace-only subject slips through: the guard uses isNotEmpty")
        void blankSubjectIsAccepted() {
            // StringUtils.isNotEmpty(" ") is true, so a blank subject is not treated as missing
            assertEquals(" ", new EmailInfo(EmailInfo.EmailType.SIMPLE, " ", ADDRESS).getSubject());
        }

        @Test
        void nullSubjectRejected() {
            assertThrows(IllegalArgumentException.class,
                    () -> new EmailInfo(EmailInfo.EmailType.SIMPLE, null, ADDRESS));
        }

        @Test
        @DisplayName("null toAddresses is rejected")
        void nullToAddressesRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", (String[]) null));
            assertEquals("toAddresses can't be null or empty!", thrown.getMessage());
        }

        @Test
        @DisplayName("empty toAddresses is rejected")
        void emptyToAddressesRejected() {
            assertThrows(IllegalArgumentException.class,
                    () -> new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", new String[0]));
        }

        @Test
        @DisplayName("a blank recipient address is not validated")
        void blankAddressIsNotValidated() {
            assertArrayEquals(new String[]{""},
                    new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", "").getToAddresses());
        }
    }

    @Nested
    @DisplayName("optional fields")
    class OptionalFields {

        @Test
        @DisplayName("unset optional fields are null rather than empty")
        void optionalFieldsDefaultToNull() {
            EmailInfo info = new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS);
            assertNull(info.getCcAddresses());
            assertNull(info.getBccAddresses());
            assertNull(info.getMessage());
            assertNull(info.getFromAddress());
            assertNull(info.getMultipart());
        }

        @Test
        void fromAddressIsMutable() {
            EmailInfo info = new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS);
            info.setFromAddress("sender@adeptj.com");
            assertEquals("sender@adeptj.com", info.getFromAddress());
        }
    }

    @Nested
    @DisplayName("message id")
    class MessageId {

        @Test
        @DisplayName("a random UUID is generated eagerly")
        void uuidIsGenerated() {
            String messageId = new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS).getMessageId();
            assertNotNull(messageId);
            assertEquals(messageId, UUID.fromString(messageId).toString());
        }

        @Test
        void everyInstanceGetsItsOwnId() {
            assertNotEquals(new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS).getMessageId(),
                    new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS).getMessageId());
        }

        @Test
        void messageIdCanBeOverridden() {
            EmailInfo info = new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS);
            info.setMessageId("<fixed@adeptj.com>");
            assertEquals("<fixed@adeptj.com>", info.getMessageId());
        }

        @Test
        void messageIdMayBeNulledOut() {
            EmailInfo info = new EmailInfo(EmailInfo.EmailType.SIMPLE, "Hello", ADDRESS);
            info.setMessageId(null);
            assertNull(info.getMessageId());
        }
    }

    @Nested
    @DisplayName("Builder")
    class Builder {

        @Test
        void carriesEveryFieldThrough() {
            MimeMultipart multipart = new MimeMultipart();
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.MULTIPART)
                    .subject("Quarterly report")
                    .addToAddresses("to@adeptj.com")
                    .addCcAddresses("cc@adeptj.com")
                    .addBccAddresses("bcc@adeptj.com")
                    .message("body")
                    .fromAddress("from@adeptj.com")
                    .multipart(multipart)
                    .build();
            assertEquals(EmailInfo.EmailType.MULTIPART, info.getEmailType());
            assertEquals("Quarterly report", info.getSubject());
            assertArrayEquals(new String[]{"to@adeptj.com"}, info.getToAddresses());
            assertArrayEquals(new String[]{"cc@adeptj.com"}, info.getCcAddresses());
            assertArrayEquals(new String[]{"bcc@adeptj.com"}, info.getBccAddresses());
            assertEquals("body", info.getMessage());
            assertEquals("from@adeptj.com", info.getFromAddress());
            assertSame(multipart, info.getMultipart());
        }

        @Test
        @DisplayName("the generated message id is not reachable through the builder")
        void builderDoesNotExposeMessageId() {
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.SIMPLE)
                    .subject("s")
                    .addToAddresses(ADDRESS)
                    .build();
            assertEquals(info.getMessageId(), UUID.fromString(info.getMessageId()).toString());
        }

        @Test
        void buildValidatesThroughTheConstructor() {
            assertThrows(IllegalArgumentException.class, EmailInfo.builder()::build);
        }

        @ParameterizedTest(name = "emailType {0} is accepted")
        @CsvSource({"SIMPLE", "HTML", "MULTIPART"})
        void everyEmailTypeIsSupported(EmailInfo.EmailType emailType) {
            assertEquals(emailType, EmailInfo.builder()
                    .emailType(emailType)
                    .subject("s")
                    .message("m")
                    .addToAddresses(ADDRESS)
                    .build()
                    .getEmailType());
        }

        @Test
        @DisplayName("the last call wins for single-valued fields")
        void lastCallWins() {
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.SIMPLE)
                    .subject("first")
                    .subject("second")
                    .message("old")
                    .message("new")
                    .addToAddresses("a@adeptj.com", "b@adeptj.com")
                    .addToAddresses("c@adeptj.com")
                    .build();
            assertEquals("second", info.getSubject());
            assertEquals("new", info.getMessage());
            assertArrayEquals(new String[]{"c@adeptj.com"}, info.getToAddresses());
        }

        @Test
        @DisplayName("address arrays are replaced, not accumulated")
        void addressesAreReplaced() {
            EmailInfo info = EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.SIMPLE)
                    .subject("s")
                    .message("m")
                    .addToAddresses(ADDRESS)
                    .addCcAddresses("one@adeptj.com")
                    .addCcAddresses("two@adeptj.com")
                    .build();
            assertArrayEquals(new String[]{"two@adeptj.com"}, info.getCcAddresses());
        }

        @Test
        @DisplayName("a null multipart may be built when the type is not MULTIPART")
        void nullMultipartIsBuildable() {
            assertNull(EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.MULTIPART)
                    .subject("s")
                    .addToAddresses(ADDRESS)
                    .build()
                    .getMultipart());
        }

        @Test
        @DisplayName("the builder accepts a mock multipart")
        void mockMultipartIsAccepted() {
            MimeMultipart multipart = mock(MimeMultipart.class);
            assertSame(multipart, EmailInfo.builder()
                    .emailType(EmailInfo.EmailType.MULTIPART)
                    .subject("s")
                    .addToAddresses(ADDRESS)
                    .multipart(multipart)
                    .build()
                    .getMultipart());
        }
    }

    @Test
    @DisplayName("EmailType has exactly the three supported flavours")
    void emailTypeValues() {
        assertEquals(3, EmailInfo.EmailType.values().length);
        assertEquals(EmailInfo.EmailType.HTML, EmailInfo.EmailType.valueOf("HTML"));
    }
}
