package com.baylorgenetics.core;

import com.baylorgenetics.core.registry.CoreTestRunner;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.registry.InitDagger;
import com.baylorgenetics.core.registry.Ordered;
import com.baylorgenetics.core.scheduler.CoreScheduler;
import com.baylorgenetics.core.thread.CoreThreadPool;
import com.baylorgenetics.core.thread.ProcessMonitor;
import dagger.Component;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Slf4j
@RunWith(CoreTestRunner.class)
public class ProcessMonitorTest {

    @Inject
    ImplementationRegistry implementationRegistry;

    @Inject
    CoreThreadPool coreThreadPool;
    @Inject
    ProcessMonitor processMonitor;

    @Inject
    CoreScheduler scheduler;

    @Singleton
    @Component(modules = {  DroneCoreModule.class})
    public interface TestComponent {
        void inject(ProcessMonitorTest inst);
        DroneCoreApp core();
    }

    @InitDagger
    public TestComponent initDagger() {
        TestComponent comp = DaggerProcessMonitorTest_TestComponent.builder().build();
        comp.inject(this);
        comp.core().init();
        return comp;
    }

    @Test
    @Ordered(1)
    public void testInject() {
        Assert.assertNotNull(implementationRegistry);
    }

    @SneakyThrows
    @Test
    @Ordered(2)
    public void testSubmitMonitor() {
        Future<String> future = coreThreadPool.submit(() -> {
            try {
                log.info("Inside submit");
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
            return "Done";
        });
        String result = future.get(3000, TimeUnit.SECONDS);
        Assert.assertEquals("Done",result);
    }

    @SneakyThrows
    @Test
    @Ordered(3)
    public void testExecuteMonitor() {
        coreThreadPool.execute(() -> {
            try {
                log.info("Inside execute");
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        });
        Thread.sleep(2000);
        Assert.assertNotNull(implementationRegistry);
    }

    @SneakyThrows
    @Test
    @Ordered(3)
    public void testScheduleMonitor() {
        scheduler.execute(() -> {
            try {
                log.info("Inside Scheduled execute");
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        });
        Thread.sleep(2000);
        Assert.assertNotNull(implementationRegistry);
    }

    @SneakyThrows
    @Test
    @Ordered(5)
    public void testStalledMonitor() {
        int countBefore = processMonitor.activeProcesses.size();
        log.info("ProcCount Before: {}",countBefore);

        Future<String> future = coreThreadPool.submit(() -> {
            try {
                log.info("Inside submit");
                Thread.sleep(11000);
                ProcessMonitor.tick();
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
            return "Done";
        });
        Thread.sleep(1000);
        int countDuring =processMonitor.activeProcesses.size();
        log.info("ProcCount During: {}",countDuring);

        String result = future.get(3000, TimeUnit.SECONDS);
        int countAfter =processMonitor.activeProcesses.size();

        Thread.sleep(1000);

        log.info("ProcCount After: {}",countAfter);

        Assert.assertEquals("Done",result);
    }
}
