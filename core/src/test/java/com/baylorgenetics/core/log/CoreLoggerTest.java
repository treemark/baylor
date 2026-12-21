package com.baylorgenetics.core.log;

import com.baylorgenetics.core.logger.DroneLogConfigurator;
import lombok.extern.slf4j.Slf4j;
import org.junit.Test;

@Slf4j
public class CoreLoggerTest {

    @Test
    public void testLogger() {
        DroneLogConfigurator.configure();
        log.info("Hello World");
    }
}
