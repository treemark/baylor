# core

The foundation module of this repo. Every Java subproject depends on `core`. It establishes the Dagger 2 dependency injection graph, the runtime `ImplementationRegistry`, the thread pool, scheduler, logging pipeline, HTTP client, BeanShell scripting, property management, and lifecycle hooks that all other modules build upon.

For a deeper explanation of the registry architecture, weak-reference event model, and why this pattern is valuable for embedded and game-like runtimes, see [DESIGN.md](./DESIGN.md).

## Naming Note

`DroneCoreApp` and `DroneCoreModule` are legacy names — they originated when the framework was drone-specific. They should be understood (and eventually renamed) as `CoreApp` and `CoreModule`. Do not infer drone-specific behavior from their names.

## Lombok

Lombok annotations such as @Slf4j, @Data, @Getters should be used where appropriate. 

## Key Classes

| Class | Role |
|---|---|
| `CoreComponent` | The root Dagger 2 `@Component`. The single source of truth for all injectable singletons. |
| `DroneCoreModule` *(alias: CoreModule)* | The root Dagger `@Module`. Provides all core bindings: registry, thread pool, scheduler, HTTP client, property manager, cloner. |
| `DroneCoreApp` *(alias: CoreApp)* | Application entry point. Bootstraps the Dagger graph, configures logging, and fires `ImplementationRegistry.initializeNewInstances()`. |
| `ImplementationRegistry` | Runtime service locator. Modules register interface implementations here; the registry initializes them in post-DI order. |
| `CoreScheduler` | A `ScheduledThreadPoolExecutor` for periodic/delayed tasks. |
| `CoreThreadPool` | Monitored shared executor for async work, thread naming, and runtime task observability. |
| `BeanShellService` | Lifecycle-managed remote BeanShell runtime for live scripting, registry inspection, and shell utility import. |
| `ProcessMonitor` | Watches active work, snapshots process state, and emits `StalledProcessEventListener` notifications for stalled execution. |

## Subsystem Packages

| Package | Purpose |
|---|---|
| `boot` | Bootstrap classes (`CoreBootLoader`, `ScopedModule`) |
| `registry` | `ImplementationRegistry`, `ImplementationList`, `WeakList` |
| `scheduler` | `CoreScheduler` (scheduled thread pool) |
| `thread` | Execution, observability, and stall detection (`CoreThreadPool`, `ProcessMonitor`, `TimeLimitedCodeBlock`, `NamedThreadFactory`) |
| `lifecycle` | `LifeCycleListener` interface — implement to receive `onStartup()` callbacks |
| `shell` | BeanShell integration, `ShellUtility`, `BeanShellSessiond` |
| `logger` | Log event queuing, `DroneLogConfigurator`, performance event types |
| `property` | `PropertyManager`, `PropertyListener` — runtime configuration |
| `monitor` | `MonitorService`, `Monitored` interface — runtime sampling |
| `http` | `HttpClientI` abstraction and `HttpClientAltImpl` |
| `observer` | Observer/event pattern utilities |
| `stream` | Stream processing utilities |
| `mainloop` | Main loop abstractions for tick-based systems |
| `bean` | JavaBeans / reflection utilities |
| `dependency` | Additional dependency utilities |
| `dagger` | Dagger helper utilities |
| `perf` | Low-cost hierarchical runtime timing (`StopWatch`, `StackAwareStopWatch`) |
| `util` | General utilities (ByteUtil, FileUtil, DateUtil, LRUCache, MovingAverage, etc.) |
| `dylibloader` | Native library loader (`NativeLibLoader`) |

## DI Bootstrap Pattern

All java modules in this repo follow the same bootstrap convention:

### Singleton Classes

Classes that are only meant to have a single instance should be annotated with @Singleton, have a constructor annotated with @Inject and register with the ImplementationRegistry, see Lifecycle Convention section below.

Think carefully when creating new classes, not all classes require management by dagger, but if they need common singletons themselves, such as Executor, Scheduler or are entry points for subgraph construction, they probably should be.

### Required entry-point rules

Every Dagger-backed application entry point should follow these rules:

- The application root class belongs in the Dagger graph and should expose an `@Inject`-annotated constructor.
- The application `@Component` must include `DroneCoreModule.class`, either directly or through a component definition that already includes it.
- The application `@Component` must expose the application root object itself, not just `DroneCoreApp`, so the bootstrap can force creation of the full app graph.
- The bootstrap must instantiate the app root before calling `core().init()`. This ensures lifecycle listeners run only after the application graph is materialized.
- Feature modules (graphics, hardware, protocol) are layered in by adding their `@Module`s to the application `@Component`; `core` does not depend on them.

```java
// 1. Define a @Component that includes DroneCoreModule plus any module-specific @Modules
@Singleton
@Component(modules = { MyModule.class, DroneCoreModule.class })
public interface MyComponent {
    MyApp app();
    DroneCoreApp core();  // always expose core
}

@Singleton
public class MyApp {

    @Inject
    public MyApp(/* injected collaborators */) {
    }
}

// 2. In main(), build the Dagger graph, force app construction, then call core.init()
MyComponent comp = DaggerMyComponent.builder().build();
comp.app();          // triggers @Inject constructor, registers with ImplementationRegistry
comp.core().init();  // fires ImplementationRegistry.initializeNewInstances() -> onStartup()
```

## Lifecycle Convention

Classes that need to perform initialization after the full DI graph is constructed implement `LifeCycleListener` and register themselves with `ImplementationRegistry` in their `@Inject` constructor:

```java
@Singleton
public class MyService implements LifeCycleListener {

    @Inject
    public MyService(ImplementationRegistry reg) {
        reg.register(this);  // self-register
    }

    @Override
    public void onStartup() {
        // safe to use all injected dependencies here
    }
}
```

`DroneCoreApp.init()` calls `reg.initializeNewInstances()`, which invokes `onStartup()` on all registered listeners **in registration order**. Only listeners that have already been instantiated and registered before `init()` is called will receive `onStartup()`. This is why application roots must be forced into existence via `component.app()` before `component.core().init()` — any `LifeCycleListener` in the app subgraph that has not yet been constructed will silently miss startup.

## ImplementationRegistry and Dagger lazy instantiation

Dagger creates bindings lazily — a `@Singleton` object does not exist as a live instance until something requests it from the component. `ImplementationRegistry` is the runtime complement to this: it only knows about objects whose `@Inject` constructors have already executed and called `reg.register(this)`.

These two behaviors together mean that **Dagger defines what can exist, while `ImplementationRegistry` tracks what does exist right now.** An `@Inject`-annotated class that has never been requested from the component has no presence in the registry and cannot receive any registry-mediated event — including `LifeCycleListener.onStartup()`, `ImplementationListener.onInstantiation()`, or any other interface event dispatched through `getList()`.

This is particularly important on embedded JVMs (Raspberry Pi and similar) where heap is constrained. Features that are not active should not be allocated. Calling `component.app()` at startup is therefore not merely a style convention — it is the deliberate act of declaring which subgraph should be alive at this point in the application lifecycle.

## Weak-reference runtime architecture

`ImplementationRegistryImpl` stores all registrations in `WeakList` collections keyed by interface, class hierarchy, and annotation type. **A `WeakList` holds its entries through `WeakReference`s**, which means the registry never prevents garbage collection of a registered object.

This is a core architectural feature designed for embedded use. It means:

- **Registry visibility follows memory ownership.** As long as a root object is held by a strong reference somewhere in application code, it remains reachable through registry lookups and event dispatch. Once the last strong reference is dropped and the GC collects it, the weak entry becomes null and the object is naturally pruned from traversal without any explicit deregistration.
- **Feature subgraphs can be loaded and unloaded at runtime.** An application root — say, an interactive mode like `AlphaMode` — can be held strongly by the host app when active. When the host nulls its reference, the entire subgraph becomes GC-eligible and stops receiving events. No explicit shutdown protocol is required; the weak reference topology handles it.
- **`LifeCycleListener.onStartup()` and other interface-dispatched events are zero-cost for collected objects.** The registry iterates its `WeakList` on dispatch; entries whose referents have been collected are transparently skipped.
- **There is no explicit deregister.** Objects do not need to unregister themselves. Holding a strong reference is the act of opting in; releasing it is the act of opting out.

The application root class is therefore the right place to manage feature lifetime. It holds strong references to the roots of active feature subgraphs and releases them when memory pressure or mode transitions demand it.

```java
@Singleton
public class ExampleApp {

    // Strong references — these subgraphs are alive and receive events while held
    private AlphaMode alpha;
    private BetaMode beta;

    @Inject
    public ExampleApp(AlphaMode alpha, BetaMode beta) {
        this.alpha = alpha;
        this.beta = beta;
    }

    public void unloadAlpha() {
        // Null the reference. Once the GC collects AlphaMode and its subgraph,
        // those objects stop receiving LifeCycleListener events and registry lookups
        // automatically. No explicit deregistration needed.
        this.alpha = null;
    }
}
```

> **Note for AI coding agents:** Do not add explicit deregistration logic or try to remove objects from the registry. The weak-reference design intentionally replaces that pattern. Memory ownership is the only lifecycle signal needed.

## Thread execution and stall detection

The `core.thread` package is not just a convenience executor layer. It combines monitored async execution, readable thread naming, timed code execution helpers, active-process snapshots, and stalled-process detection so long-running systems can observe and diagnose live work instead of treating thread pools as opaque background machinery.

`CoreThreadPool` is the shared monitored executor, `NamedThreadFactory` improves dump readability and diagnostics, and `TimeLimitedCodeBlock` provides a way to bound risky blocking work. `ProcessMonitor`, `ProcessInfo`, and `StalledProcessEventListener` extend that into a runtime health layer that can watch active processes, detect stalled execution, and emit framework-level notifications when work appears wedged.

`AndroidOSProcess` adds optional Android thread-priority integration through reflection so the same package can tune execution behavior on Android-class targets without hard-linking the core module to Android APIs. `AggregateStopWatchData` is currently mostly dormant, but it shows that the thread package has also served as a home for low-cost aggregate runtime timing concepts.

## Runtime performance instrumentation

The `core.perf` package provides lightweight in-process timing tools intended for always-available runtime visibility rather than heavyweight external profiling. `StopWatch` is the base primitive for elapsed-time measurement, while `StackAwareStopWatch` builds nested, thread-local timing trees that capture parent-child structure, stack context, and JSON-friendly runtime timing data.

This makes the package useful for understanding not just that something is slow, but where time is being spent inside a live operation tree. It pairs naturally with `core.thread`: one package helps identify blocked or long-running work, while the other helps explain the internal timing shape of that work at low cost.

## BeanShell and remote shell

The `core.shell` package provides a lifecycle-managed remote operator shell built on BeanShell. `BeanShellService` registers with `ImplementationRegistry` as a `LifeCycleListener`, then starts the shell after core startup so shell availability follows the same bootstrap and runtime rules as the rest of the graph.

`BeanShellSessiond` hosts remote telnet sessions against a shared BeanShell namespace, binding to the first available port starting at `1234`. Each client imports built-in `ShellTools` helpers plus every live `ShellUtility` discovered from `ImplementationRegistry`, which makes the shell an extensible runtime console rather than a fixed REPL.

This tight integration with `ImplementationRegistry` is the important architectural point. Shell commands can inspect live singleton graphs, enumerate implementations, and interact with the currently instantiated runtime state, which is especially valuable on embedded devices, interactive installations, and long-running graphical applications where attaching a debugger may be awkward or impossible.

> **TODO:** Add an AI skill or MCP server that gives development agents direct access to the BeanShell runtime during debugging sessions. This would let agents inspect the live registry, query shell utilities, and reason about the in-memory graph without requiring bespoke one-off debug instrumentation.

## Headless / stdio embedding

`CoreProfile` (`core.boot`) makes `core` usable inside a stdio tool such as an MCP server. It reads system properties on every call, so a launcher only has to set them before `createCore()`:

- `baylor.core.profile` — `app` (default) or `headless`.
- Headless defaults: `baylor.core.log.target=stderr` (stdout stays pure protocol), `baylor.shell.enabled=false` (no telnetd port), `baylor.processmonitor.enabled=false` (no 1 s poll), `baylor.core.daemonThreads=true` (pools and `CoreScheduler` use daemon threads, so the JVM exits on stdin EOF).
- Overrides: `baylor.core.log.target` accepts `stdout` | `stderr` | `external` (`external` keeps the application's own `logback.xml`; `DroneLogConfigurator` never resets it), `baylor.core.log.level`, and the explicit `baylor.shell.enabled` / `baylor.processmonitor.enabled` / `baylor.core.daemonThreads` booleans.

Headless boot writes nothing outside stderr — keep it that way (`System.out` belongs to the protocol). `HeadlessBootTest` boots a child JVM with the profile and asserts clean stdout, no shell start, daemon pools and a natural exit.

## Notes for AI Coding Agents

- **`DroneCoreApp` / `DroneCoreModule` are misnamed.** Treat them as `CoreApp` / `CoreModule`. Do not create new classes that follow this naming pattern — use plain `Core*` prefixes.
- **Do not instantiate services with `new`.** All services must be `@Inject`-annotated and resolved through the Dagger component.
- **Use `ImplementationRegistry` for post-construction initialization**, not constructor logic or `static` initializers.
- **`CoreComponent` is the injection root.** Subproject components should include `DroneCoreModule` in their `@Component(modules = {...})` declaration to inherit core bindings.
- **Logging:** Use SLF4J (`LoggerFactory.getLogger(...)`) everywhere. Do not use `System.out` or Log4j directly.
- **Threading:** Submit async work to `CoreThreadPool` via `@Named("coreThreadPool") ExecutorService`. Use `CoreScheduler` for periodic tasks. Do not create raw threads.
- **Agentic tooling lives on this module:** MCP servers, agent skills and automation scripts are Java subprojects built on `core` (`@Inject` services + `ImplementationRegistry`) — see `AGENTS.md` §7.
