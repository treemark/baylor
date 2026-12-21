package com.baylorgenetics.core.test;

import com.rits.cloning.Cloner;
import org.junit.Test;

public class ClonerTest {
    @Test
    public void testCloner() {
        Cloner cloner = new Cloner();
    }

    @Test(expected = NullPointerException.class)
    public void testFailed() {}
}
