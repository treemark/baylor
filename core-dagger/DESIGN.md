# ImplementationRegistry design

This document explains why `ImplementationRegistry` exists in `core`, how it complements Dagger, and why the weak-reference registry pattern is a major part of the framework's value for embedded systems, game-like applications, and other memory-constrained Java runtimes.

## Problem statement

Dagger is excellent at describing object graphs and building them efficiently, but by design it does **not** provide a runtime model for discovering all currently instantiated implementations of an interface, broadcasting events to those live implementations, or letting whole subgraphs quietly disappear when nothing in the application still cares about them.

That gap matters a lot in this codebase.

Typical examples:

- A `LifeCycleListener` needs to receive `onStartup()` after the full graph is built.
- A shell or debug tool wants to inspect the live implementations of a service interface.
- A game or embedded application wants to switch between modes by holding strong references to some feature roots and releasing others.
- A system wants event receivers to naturally stop receiving events once they are no longer strongly referenced, without explicit deregistration bookkeeping.

`ImplementationRegistry` exists to solve those runtime problems.

## Core idea

`ImplementationRegistry` is the runtime complement to Dagger.

- **Dagger defines what can exist.** Bindings, scopes, modules, and components describe the object graph that may be created.
- **The registry tracks what does exist right now.** Objects become visible to the runtime only after they have actually been instantiated and registered.

This is the key architectural idea behind `core`:

> Dagger is the static graph definition layer. `ImplementationRegistry` is the live-object discovery and event-routing layer.

That distinction is especially valuable on embedded JVMs where heap is limited and features cannot always remain resident at once.

## Why Dagger alone is not enough

Dagger instantiates lazily. Even `@Singleton` bindings are not created until something requests them from the component or from some other already-created object in the graph.

That means a bound type may be **available** in the graph but still have no live instance in memory.

For this framework, that is not enough. The runtime needs to know:

- Which implementations of an interface are alive right now.
- Which objects should receive framework events.
- Which objects have just been instantiated.
- Which objects have fallen out of memory and should stop participating.

Dagger does not try to answer those questions. `ImplementationRegistry` does.

## Registration model

The normal pattern is:

1. A Dagger-managed object is instantiated.
2. Its `@Inject` constructor calls `reg.register(this)`.
3. The registry indexes that instance by class, interface, and annotation.
4. If it implements `LifeCycleListener`, it is placed into the pending startup set.
5. If any `ImplementationListener` is listening for new instances, they are notified immediately.

This means that **constructor execution is the moment an object enters the runtime event universe**.

Until that constructor runs, the object is only a Dagger binding. After registration, it becomes discoverable and event-addressable.

## Bootstrap implications

This is why application bootstrap ordering matters so much.

An entry point that only builds a component and calls `core().init()` is not enough. If the application root has not been requested yet, then Dagger has not instantiated the root object or anything owned by that subgraph. As a result:

- constructors have not run,
- `reg.register(this)` has not executed,
- `LifeCycleListener`s in that subgraph are not present in the registry,
- and `onStartup()` will not reach them.

That is why the documented pattern is:

```java
MyComponent component = DaggerMyComponent.builder().build();
component.app();
component.core().init();
```

`component.app()` is not just a convenience. It is the step that turns a potential graph into a live graph.

## Weak-reference architecture

The most important implementation choice is that registry lookups are backed by `WeakList`, which stores entries through `WeakReference`s.

This means the registry does **not** own the lifetime of registered objects.

Instead, lifetime is controlled by ordinary Java reachability:

- If some other part of the application holds a strong reference to an object, that object stays alive and remains visible through the registry.
- If the last strong reference is dropped, the object becomes garbage-collectable.
- Once collected, the weak entry effectively disappears from registry traversal and event dispatch.

This is deliberate. The registry is designed to observe and route to live objects, not to keep them alive.

## Why this matters for embedded systems and games

In an embedded or game-like application, it is often undesirable to keep every feature graph resident all the time.

For example, a host application may support several interaction modes:

- `AlphaMode`
- `BetaMode`
- `GammaMode`

If memory is tight, the app may not want all three mode graphs resident simultaneously. With the registry design used here, the application root can manage this simply by controlling strong references to the mode roots.

### Example

```java
@Singleton
public class ExampleApp {

    private AlphaMode alpha;
    private BetaMode beta;
    private GammaMode gamma;

    @Inject
    public ExampleApp(AlphaMode alpha, BetaMode beta) {
        this.alpha = alpha;
        this.beta = beta;
    }

    public void loadGamma(GammaMode gamma) {
        this.gamma = gamma;
    }

    public void unloadAlpha() {
        this.alpha = null;
    }
}
```

As long as `alpha` is strongly referenced, `AlphaMode`'s registered services remain live and continue participating in registry-based events. Once that reference is cleared and the GC collects the graph, those objects naturally stop appearing in lookups and stop receiving interface-driven events.

No explicit deregistration is required.

## Lifecycle as a memory-sensitive event system

This gives `core` a property that most DI frameworks do not provide: **event participation follows memory ownership**.

That applies to `LifeCycleListener.onStartup()` and to any other event pattern built on top of registry-managed interface lookups.

Benefits:

- No explicit unsubscribe bookkeeping for collected objects.
- No stale listeners pinned in memory by the event system.
- Feature graphs can be loaded and released by ordinary reference management.
- Runtime behavior aligns naturally with GC and limited heap budgets.

In other words, object lifetime, discoverability, and event participation all line up.

## What the registry indexes

`ImplementationRegistryImpl.register(Object o)` indexes an object in several ways:

- by its concrete class and superclasses,
- by all implemented interfaces,
- by all class annotations,
- and, if applicable, by lifecycle-listener status.

This enables several runtime patterns:

- find all live implementations of a service interface,
- find implementations marked by a given annotation,
- inspect currently live objects from a shell,
- notify listeners when new instances appear,
- initialize newly created lifecycle listeners at startup.

The registry therefore acts as a lightweight runtime directory of live in-memory capabilities.

## ImplementationListener and dynamic discovery

`ImplementationListener` extends the design beyond startup.

When a new object is registered, `ImplementationRegistryImpl` immediately notifies any registered `ImplementationListener`s with `onInstantiation(o)`. That lets systems react to dynamic graph growth in real time.

This matters because not all interesting subgraphs are created during process startup. Some are created later, on demand, by requesting new roots from the component or by instantiating feature-specific parts of the graph. The registry provides a way for runtime tools and systems to observe that.

## Shell integration

`ImplementationRegistryImpl` also self-registers a shell utility. That utility can list live implementations and retrieve implementations by simple class name.

This is a good illustration of the design philosophy: the registry is not just internal plumbing. It is intended to support runtime introspection, debugging, and operator tooling.

## Design tradeoffs

This pattern is powerful, but it is different from typical DI usage and should be understood clearly.

### Advantages

- Works naturally with Dagger's lazy instantiation.
- Avoids pinning listeners and feature graphs in memory.
- Makes feature lifetime a straightforward strong-reference decision.
- Supports embedded/edge deployments where memory is scarce.
- Enables runtime discovery of live capabilities.
- Keeps event delivery aligned with actual in-memory state.

### Costs and constraints

- Registration is opt-in: objects must actually call `reg.register(this)`.
- Startup ordering matters because only instantiated listeners can receive startup events.
- Debugging can be less obvious if a feature disappears because the last strong reference was dropped.
- Code must be written with the assumption that registry membership is dynamic and GC-sensitive.
- This pattern is intentionally different from frameworks that require explicit subscribe/unsubscribe lifecycles.

## Guidance for future modules

When building new modules on top of `core`:

- Put long-lived feature roots in the Dagger component interface so the app can instantiate them intentionally.
- Register runtime-discoverable services from `@Inject` constructors.
- Use `LifeCycleListener` for post-graph startup logic, not constructor side effects.
- Hold strong references to subgraph roots while those features should remain active.
- Release those references when the feature should become GC-eligible.
- Do not add explicit deregistration APIs unless there is a very strong reason; the weak-reference model is the preferred lifecycle mechanism.

## Why this makes `core` special

Many systems provide dependency injection. Many systems provide event buses. Some systems provide weak listeners.

What `core` does differently is combine:

- Dagger's compile-time DI graph,
- lazy instantiation,
- weak-reference-backed runtime discovery,
- interface-driven event dispatch,
- and GC-aligned subgraph lifetime management.

That combination makes `core` unusually well suited for:

- embedded Java runtimes,
- interactive installations,
- games and game-like mode systems,
- robotics and edge devices,
- long-running processes that need live introspection,
- and applications where feature sets may need to come and go without heavyweight orchestration.

## Related documentation

- `core-dagger/README.md`
- `core-dagger/src/main/java/com/baylorgenetics/core/registry/ImplementationRegistry.java`
- `core-dagger/src/main/java/com/baylorgenetics/core/registry/ImplementationRegistryImpl.java`
- `core-dagger/src/main/java/com/baylorgenetics/core/registry/WeakList.java`
