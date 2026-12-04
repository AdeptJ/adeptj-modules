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

package com.adeptj.modules.commons.utils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ClassLoaders}.
 */
@DisplayName("ClassLoaders")
class ClassLoadersTest {

    private ClassLoader originalContextClassLoader;

    private ClassLoader targetClassLoader;

    @BeforeEach
    void captureContextClassLoader() {
        this.originalContextClassLoader = Thread.currentThread().getContextClassLoader();
        this.targetClassLoader = new URLClassLoader(new URL[0], null);
    }

    @AfterEach
    void restoreContextClassLoader() {
        Thread.currentThread().setContextClassLoader(this.originalContextClassLoader);
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(VoidFunction) runs the function under the given loader")
    void voidFunctionSeesGivenClassLoader() {
        AtomicReference<ClassLoader> seen = new AtomicReference<>();
        ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> {
            seen.set(Thread.currentThread().getContextClassLoader());
        });
        assertSame(this.targetClassLoader, seen.get());
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(VoidFunction) restores the previous loader afterwards")
    void voidFunctionRestoresPreviousClassLoader() {
        ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> {
        });
        assertSame(this.originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(VoidFunction) restores the loader when the function throws")
    void voidFunctionRestoresClassLoaderOnFailure() {
        assertThrows(IllegalStateException.class, () ->
                ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> {
                    throw new IllegalStateException("failure inside the function");
                }));
        assertSame(this.originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(ValueFunction) returns the function result")
    void valueFunctionReturnsResult() {
        String result = ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> "computed");
        assertEquals("computed", result);
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(ValueFunction) exposes the given loader to the function")
    void valueFunctionSeesGivenClassLoader() {
        ClassLoader seen = ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader,
                () -> Thread.currentThread().getContextClassLoader());
        assertSame(this.targetClassLoader, seen);
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(ValueFunction) restores the previous loader")
    void valueFunctionRestoresPreviousClassLoader() {
        ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> "value");
        assertSame(this.originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    @DisplayName("#executeUnderContextClassLoader(ValueFunction) restores the loader when it throws")
    void valueFunctionRestoresClassLoaderOnFailure() {
        assertThrows(IllegalArgumentException.class, () ->
                ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> {
                    throw new IllegalArgumentException("bad value");
                }));
        assertSame(this.originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    @DisplayName("a null class loader is rejected for the void variant")
    void nullClassLoaderRejectedForVoidFunction() {
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> ClassLoaders.executeUnderContextClassLoader(null, () -> {
                }));
        assertTrue(thrown.getMessage().contains("ClassLoader can't be null"));
    }

    @Test
    @DisplayName("a null class loader is rejected for the value variant")
    void nullClassLoaderRejectedForValueFunction() {
        assertThrows(IllegalArgumentException.class,
                () -> ClassLoaders.executeUnderContextClassLoader(null, () -> "value"));
    }

    @Test
    @DisplayName("nested execution restores each loader in reverse order")
    void nestedExecutionUnwindsCorrectly() {
        ClassLoader outer = new URLClassLoader(new URL[0], null);
        ClassLoader inner = new URLClassLoader(new URL[0], null);
        AtomicReference<ClassLoader> innerSaw = new AtomicReference<>();
        AtomicReference<ClassLoader> outerSeesAfterInnerReturns = new AtomicReference<>();

        ClassLoaders.executeUnderContextClassLoader(outer, () -> {
            ClassLoader returnedByInner = ClassLoaders.executeUnderContextClassLoader(inner,
                    () -> Thread.currentThread().getContextClassLoader());
            innerSaw.set(returnedByInner);
            // the inner execution must have put the outer loader back before we continue here
            outerSeesAfterInnerReturns.set(Thread.currentThread().getContextClassLoader());
        });

        assertSame(inner, innerSaw.get());
        assertSame(outer, outerSeesAfterInnerReturns.get());
        assertSame(this.originalContextClassLoader, Thread.currentThread().getContextClassLoader());
    }

    @Test
    @DisplayName("the original context class loader is untouched by a no-op run")
    void originalClassLoaderMayBeNullAndIsStillRestored() {
        Thread.currentThread().setContextClassLoader(null);
        ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> {
        });
        assertNull(Thread.currentThread().getContextClassLoader());
    }

    @Test
    @DisplayName("the same loader instance is used for both overloads")
    void loaderIsNotWrappedOrCopied() {
        ClassLoader viaValue = ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader,
                () -> Thread.currentThread().getContextClassLoader());
        AtomicReference<ClassLoader> viaVoid = new AtomicReference<>();
        ClassLoaders.executeUnderContextClassLoader(this.targetClassLoader, () -> viaVoid.set(
                Thread.currentThread().getContextClassLoader()));
        assertSame(viaValue, viaVoid.get());
    }
}
