package com.baylorgenetics.core.property;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

@Singleton
public class EmptyPropertyListener implements PropertyListener {

	@Inject
	public EmptyPropertyListener() {
		// TODO Auto-generated constructor stub
	}

	@Override
	public void onPropertiesChanged() {
		// TODO Auto-generated method stub

	}

}
