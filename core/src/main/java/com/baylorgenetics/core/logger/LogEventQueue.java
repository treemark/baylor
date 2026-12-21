package com.baylorgenetics.core.logger;


import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.perf.StackAwareStopWatch;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.thread.ProcessInfo;

import javax.inject.Inject;
import javax.inject.Singleton;

@Singleton
public class LogEventQueue implements LifeCycleListener {

    static LogEventQueue instance;
    @Inject
    LogEventQueue(ImplementationRegistry reg) {
        reg.register(this);
         instance = this;
    }
    
    @Override
    public void onStartup() {

    }

    public void logWatch(StackAwareStopWatch watch) {
    }

    public void logProcessStart(ProcessInfo info) {

    }
}
