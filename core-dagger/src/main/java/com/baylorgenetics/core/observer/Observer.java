package com.baylorgenetics.core.observer;

public interface Observer<ObservedType> {
	public void onEvent(ObservedType data);
}