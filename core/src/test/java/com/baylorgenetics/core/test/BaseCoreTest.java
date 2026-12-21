package com.baylorgenetics.core.test;

import com.baylorgenetics.core.CoreComponentWrapperModule;
import com.baylorgenetics.core.DroneCoreApp;
import com.baylorgenetics.core.registry.CoreTestRunner;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.registry.InitDagger;
import com.baylorgenetics.core.registry.Ordered;
import dagger.Component;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import javax.inject.Inject;
import javax.inject.Singleton;

@RunWith(CoreTestRunner.class)
public class BaseCoreTest {

    @Inject
    ImplementationRegistry implementationRegistry;

    @Singleton
    @Component(modules = {  CoreComponentWrapperModule.class})
    public interface TestComponent {
        void inject(BaseCoreTest inst);
        DroneCoreApp core();
    }

    @InitDagger
    public TestComponent initDagger() {
        TestComponent comp = DaggerBaseCoreTest_TestComponent.builder().coreComponentWrapperModule(new CoreComponentWrapperModule(DroneCoreApp.createCore())).build();
        comp.core().init();
        comp.inject(this);
        return comp;
    }

    @Test
    @Ordered(1)
    public void testInject() {
        Assert.assertNotNull(implementationRegistry);
    }
}
