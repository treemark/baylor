package com.baylorgenetics.core.bean;


import java.lang.reflect.Field;
import java.util.Comparator;

public class FieldComparitor implements Comparator<Field> {

	@Override
	public int compare(Field arg0, Field arg1) {
		return arg0.getName().compareTo(arg1.getName());
	}

}
