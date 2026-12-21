package com.baylorgenetics.core.registry;

import com.baylorgenetics.core.logger.DroneLogConfigurator;
import lombok.SneakyThrows;
import org.junit.runner.manipulation.Filter;
import org.junit.runner.manipulation.Filterable;
import org.junit.runner.manipulation.NoTestsRemainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.junit.Test;
import org.junit.runner.Description;
import org.junit.runner.Runner;
import org.junit.runner.notification.Failure;
import org.junit.runner.notification.RunNotifier;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class CoreTestRunner extends Runner implements Filterable {
    public Class testClass;

    Logger logger = LoggerFactory.getLogger(this.getClass().getName());
    private Filter filter;

    public CoreTestRunner(Class testClass) {
        super();
        this.testClass = testClass;
        DroneLogConfigurator.configure();
    }

    @Override
    public Description getDescription() {
        Description suite = Description.createSuiteDescription(testClass);
        for (Method m : testClass.getMethods()) {
            if (m.isAnnotationPresent(Test.class)) {
                suite.addChild(Description.createTestDescription(testClass, m.getName()));
            }
        }
        return suite;
    }


    @SneakyThrows
    @Override
//    @SneakyThrows
    public void run(RunNotifier notifier) {
        try {
           logger.info("running the tests from MyRunner: " + testClass);
            Object testObject = testClass.newInstance();
            List<Method> testMethods = orderMethods();
            initDagger(testMethods, testObject);
            List<Method> filtered = filterMethods(testMethods);
            runTests(notifier, filtered, testObject);
        } catch (Exception e) {
            logger.error("Failed to initialize tests", e);
            throw e;
        }
    }

    public List<Method> filterMethods(List<Method> methods) {
        return methods.stream().filter(
                m -> m.isAnnotationPresent(Test.class) && (filter == null || filter.shouldRun(Description.createTestDescription(testClass, m.getName() )))  ).collect(Collectors.toUnmodifiableList());

    }

    public List<Method> orderMethods() {
        List<Method> testMethods = new ArrayList<>(List.of(testClass.getMethods()));
        testMethods.sort((m1, m2) -> {
            Ordered o1 = m1.getAnnotation(Ordered.class);
            Ordered o2 = m2.getAnnotation(Ordered.class);
            if (o1 != null && o2 != null) {
                return Integer.compare(o1.value(), o2.value());
            } else if (o1 != null) {
                return -1;
            } else if (o2 != null) {
                return 1;
            } else {
                return m1.getName().compareTo(m2.getName());
            }
        });
        return testMethods;
    }

    public void runTests(RunNotifier notifier, List<Method> testMethods, Object testObject) {
        for (Method method : testMethods) {

            if (method.isAnnotationPresent(Test.class)) {
                Class<? extends Throwable> expectedException = method.getAnnotation(Test.class).expected();
                notifier.fireTestStarted(Description
                        .createTestDescription(testClass, method.getName()));
                try {
                    method.invoke(testObject);
                    if (expectedException != org.junit.Test.None.class) {
                        notifier.fireTestFailure(new Failure(Description.createTestDescription(testClass, method.getName()),new AssertionError("Expected exception not thrown: " + expectedException.getName())));
                    } else {
                        notifier.fireTestFinished(Description
                                .createTestDescription(testClass, method.getName()));
                    }
                } catch (InvocationTargetException e) {
                    if (expectedException != null && expectedException.isAssignableFrom(e.getTargetException().getClass())) {
                        notifier.fireTestFinished(Description
                                .createTestDescription(testClass, method.getName()));
                    } else {
                        notifier.fireTestFailure(new Failure(Description.createTestDescription(testClass, method.getName()), e.getTargetException()));
                    }
                } catch (Exception e) {
                    notifier.fireTestFailure(new Failure(Description.createTestDescription(testClass, method.getName()), e));
                } finally {

                }
            }
        }
    }

    public void initDagger(List<Method> testMethods, Object testObject) throws IllegalAccessException, InvocationTargetException {
        for (Method method : testMethods) {
            if (method.isAnnotationPresent(InitDagger.class)) {
                method.setAccessible(true);
                method.invoke(testObject);
            }
        }
    }

    @Override
    public void filter(Filter filter) throws NoTestsRemainException {
//        logger.info("Filtering tests");
        this.filter = filter;

    }
}
