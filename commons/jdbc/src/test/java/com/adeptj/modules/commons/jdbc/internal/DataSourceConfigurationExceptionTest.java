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

package com.adeptj.modules.commons.jdbc.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link DataSourceConfigurationException}.
 */
@DisplayName("DataSourceConfigurationException")
class DataSourceConfigurationExceptionTest {

    @Test
    @DisplayName("is unchecked so OSGi activation can fail with it")
    void isUnchecked() {
        assertInstanceOf(RuntimeException.class, new DataSourceConfigurationException(new IOException("boom")));
    }

    @Test
    void keepsTheOriginalCause() {
        IOException cause = new IOException("driver missing");
        assertSame(cause, new DataSourceConfigurationException(cause).getCause());
    }

    @Test
    @DisplayName("the message is derived from the cause")
    void messageComesFromTheCause() {
        IOException cause = new IOException("driver missing");
        assertEquals(cause.toString(), new DataSourceConfigurationException(cause).getMessage());
    }
}
