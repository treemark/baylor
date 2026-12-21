package com.baylorgenetics.core.registry;

import java.util.Collection;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public interface ImplementationList<T> extends Iterable<T> {

	boolean add(T e);

	boolean addAll(Collection<? extends T> c);

	int size();

	default Stream<T> stream() {
		return StreamSupport.stream(spliterator(), false);
	}
}
