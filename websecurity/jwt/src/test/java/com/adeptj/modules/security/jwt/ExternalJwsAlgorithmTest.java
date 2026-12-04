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

package com.adeptj.modules.security.jwt;

import com.adeptj.modules.security.jwt.internal.HmacExternalJwtVerificationService;
import com.adeptj.modules.security.jwt.internal.RsaExternalJwtVerificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ExternalJwsAlgorithm}.
 *
 * <p>The annotation is build time metadata: bnd turns it into the component property that consumers
 * use to pick a verification service. Because it is {@code CLASS} retained, the values are visible
 * in the class file but not through reflection at runtime, which is exactly what
 * {@link #notVisibleToReflection()} pins down.</p>
 */
@DisplayName("ExternalJwsAlgorithm")
class ExternalJwsAlgorithmTest {

    @Test
    @DisplayName("it is a type level annotation with a single String member")
    void annotationContract() throws Exception {
        assertTrue(ExternalJwsAlgorithm.class.isAnnotation());

        Method value = ExternalJwsAlgorithm.class.getDeclaredMethod("value");
        assertEquals(String.class, value.getReturnType());
        assertEquals(1, ExternalJwsAlgorithm.class.getDeclaredMethods().length);
    }

    @Test
    @DisplayName("it is CLASS retained and TYPE targeted, like the DS annotations it sits next to")
    void retentionAndTarget() {
        Retention retention = ExternalJwsAlgorithm.class.getAnnotation(Retention.class);
        assertNotNull(retention);
        assertEquals(RetentionPolicy.CLASS, retention.value());

        Target target = ExternalJwsAlgorithm.class.getAnnotation(Target.class);
        assertNotNull(target);
        assertArrayEquals(new ElementType[]{ElementType.TYPE}, target.value());
    }

    @Test
    @DisplayName("BUG-ish: the values cannot be discovered by reflection, only by the DS runtime")
    void notVisibleToReflection() {
        // HmacExternalJwtVerificationService carries @ExternalJwsAlgorithm("Hmac") and
        // RsaExternalJwtVerificationService carries @ExternalJwsAlgorithm("Rsa"), but CLASS
        // retention means a consumer that asks the class for the annotation gets null. Selection
        // therefore has to go through the OSGi service property, never through reflection.
        assertNull(HmacExternalJwtVerificationService.class.getAnnotation(ExternalJwsAlgorithm.class));
        assertNull(RsaExternalJwtVerificationService.class.getAnnotation(ExternalJwsAlgorithm.class));
    }
}
