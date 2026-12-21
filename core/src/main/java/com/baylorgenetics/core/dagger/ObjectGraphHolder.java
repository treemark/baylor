package com.baylorgenetics.core.dagger;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

@Singleton
@Deprecated
public class ObjectGraphHolder {

	// ObjectGraph objGraph;
	//
	@Inject
	public ObjectGraphHolder() {

	}
	//
	// public ObjectGraph getObjGraph() {
	// if (objGraph == null)
	// throw new IllegalStateException("obj graph not initialized");
	// return objGraph;
	// }
	//
	// public void setObjGraph(ObjectGraph objGraph) {
	// this.objGraph = objGraph;
	// }
	//
	// public <T> T get(Class<T> type) {
	// return getObjGraph().get(type);
	// }
	//
	// public <T> T inject(T instance) {
	// return getObjGraph().inject(instance);
	// }
	//
	// public ObjectGraph plus(Object... modules) {
	// return getObjGraph().plus(modules);
	// }
	//
	// public void validate() {
	// getObjGraph().validate();
	// }
	//
	// public void injectStatics() {
	// getObjGraph().injectStatics();
	// }
	//
	// public String toString() {
	// return getObjGraph().toString();
	// }

}
