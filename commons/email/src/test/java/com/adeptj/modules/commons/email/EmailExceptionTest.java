package com.adeptj.modules.commons.email;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link EmailException}.
 */
@DisplayName("EmailException")
class EmailExceptionTest {

    @Test
    @DisplayName("is unchecked so an async send can fail without a declared exception")
    void isUnchecked() {
        assertInstanceOf(RuntimeException.class, new EmailException(new IOException("smtp down")));
    }

    @Test
    void keepsTheOriginalCause() {
        IOException cause = new IOException("smtp down");
        assertSame(cause, new EmailException(cause).getCause());
    }

    @Test
    @DisplayName("the message is derived from the cause")
    void messageComesFromTheCause() {
        IOException cause = new IOException("smtp down");
        assertEquals(cause.toString(), new EmailException(cause).getMessage());
    }

    @Test
    void nullCauseIsTolerated() {
        assertNull(new EmailException(null).getCause());
    }
}
