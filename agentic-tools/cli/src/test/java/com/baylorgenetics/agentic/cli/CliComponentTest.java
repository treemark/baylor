package com.baylorgenetics.agentic.cli;

import static org.junit.Assert.assertNotNull;

import org.junit.Test;

/** Verifies the CLI Dagger graph assembles and exposes its app + core roots. */
public class CliComponentTest {

    @Test
    public void graphWiresCliAppAndCore() {
        CliComponent component = DaggerCliComponent.create();
        assertNotNull(component.app());
        assertNotNull(component.core());
        assertNotNull(component.core().getRegistry());
    }
}
