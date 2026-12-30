package com.baylorgenetics.core.observer;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class Observable<ObservedType> {

	private Set<Observer<ObservedType>> observers = Collections
			.synchronizedSet(new HashSet<Observer<ObservedType>>());

	public boolean addObserver(Observer<ObservedType> obs) {
		// if (obs == null) {
		// throw new IllegalArgumentException("Tried to add a null observer");
		// }
		if (obs != null)
			return observers.add(obs);
		return false;
	}

	public boolean removeObserver(Observer<ObservedType> obs) {
		// if (obs == null) {
		// throw new
		// IllegalArgumentException("Tried to remove a null observer");
		// }
		if (obs != null)
			return observers.remove(obs);
		return false;
	}

	public void notifyObservers(ObservedType data) {
		for (Observer<ObservedType> obs : observers) {
			obs.onEvent(data);
		}
	}
}