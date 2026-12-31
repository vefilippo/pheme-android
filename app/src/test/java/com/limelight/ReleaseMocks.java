package com.limelight;

import org.junit.rules.ExternalResource;
import org.mockito.Mockito;

/**
 * Lets go of a test's mocks when it has ended, after its @After methods. Mockito remembers every mock with its answers
 * until then, and through them the closed screens of all tests before.
 */
public final class ReleaseMocks extends ExternalResource {
    @Override
    protected void after() {
        Mockito.framework().clearInlineMocks();
    }
}
