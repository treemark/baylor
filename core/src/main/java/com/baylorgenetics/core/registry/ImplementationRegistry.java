package com.baylorgenetics.core.registry;

/**
 * Runtime registry of live instantiated implementations.
 *
 * <p>This interface complements Dagger's lazy dependency graph. Dagger defines which
 * objects can be created; {@code ImplementationRegistry} tracks which objects have
 * actually been instantiated and registered at runtime.</p>
 *
 * <p>For design rationale and lifecycle semantics, see:</p>
 * <ul>
 *   <li>{@code core/README.md}</li>
 *   <li>{@code core/DESIGN.md}</li>
 *   <li>{@code graphics/README.md} for graphical app bootstrap ordering</li>
 * </ul>
 */
public interface ImplementationRegistry {

	// void deregister(Object o);

	void register(Object o);

	<T> ImplementationList<T> getListByClass(Class<T> theClass);

	ImplementationList getAnnoList(Class anno);

	<T> ImplementationList<T> getSet(Class<T> theInterface);

	<T> ImplementationList<T> getList(Class<T> theInterface);

	public void initializeNewInstances();

	void registerListener(ImplementationListener listener);
}
