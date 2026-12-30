package com.baylorgenetics.core.registry;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ ElementType.TYPE,ElementType.METHOD })
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Ordered {

	public int value();

	public static int HIGHEST_PRIOITY = Integer.MIN_VALUE;
	public static int LOWEST_PRIOITY = Integer.MAX_VALUE;

}
