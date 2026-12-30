package com.baylorgenetics.core.registry;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public class WeakList<T> implements Iterable<T>, ImplementationList<T> {

	private WeakReference[] weakList = new WeakReference[128];

	private Comparator<T> comparator;

	private int length;

	public WeakList() {
	}

//	public Stream<T> stream() {
//		return StreamSupport.stream(spliterator(), false);
//	}

	public WeakList(Comparator<T> comparator) {
		this.comparator = comparator;
	}

	@Override
	public boolean addAll(Collection<? extends T> c) {
		boolean changed = false;
		List<T> temp = new ArrayList<T>();
		for (T item : c) {
			if (addInternal(item, temp))
				changed = true;
		}
		if (!changed)
			return false;
		sortAndReferenceWeakly(temp);
		return true;
	}

	@Override
	public synchronized boolean add(T e) {
		List<T> temp = new ArrayList<T>();
		if (!addInternal(e, temp))
			return false;
		sortAndReferenceWeakly(temp);
		return true;
	}

	private void sortAndReferenceWeakly(List<T> temp) {
		if (comparator != null)
			Collections.sort(temp, comparator);
		if (weakList.length < temp.size()) {
			weakList = new WeakReference[weakList.length * 2];
		}
		for (int i = 0; i < temp.size(); i++) {
			weakList[i] = new WeakReference<T>(temp.get(i));
		}
		this.length = temp.size();

	}

	private boolean addInternal(T e, List<T> temp) {
		for (T item : this) {
			if (item == e) {
				return false;
			}
			temp.add(item);
		}
		temp.add(e);
		return true;
	}

	// @Override
	public Iterator<T> iterator() {
		return new WeakIterator<T>(weakList, length);
	}

	// @Override

	public class WeakIterator<T> implements Iterator<T> {
		Object[] references;
		int i = 0;

		public WeakIterator(WeakReference<T>[] weakList, int len) {
			references = new Object[len];
			for (int i = 0; i < len; i++) {
				references[i] = weakList[i].get();
			}
		}

		@Override
		public boolean hasNext() {
			while (i < references.length && references[i] == null)
				i++;
			return i < references.length;
		}

		@Override
		public T next() {
			return (T) references[i++];
		}

		@Override
		public void remove() {
			throw new UnsupportedOperationException();
		}

	}

	@Override
	public int size() {
		return this.length;
	}

}
