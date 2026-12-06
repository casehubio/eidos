# EffectiveAgentResolver — Composed Identity with Overlay Support

**Issue:** eidos#287
**Branch:** `issue-287-effective-agent-resolver-spi`
**Cross-repo:** neocortex#1304 (participant), agency#487 (consumer migration)

## Problem

Eidos owns authored agent identity (`AgentDescriptor` in `AgentRegistry`).
Neocortex owns lived personality state (evolved disposition from cognitive
processing). Consumers that call `agentRegistry.findById()` see only the
authored descriptor — lived personality is invisible without depending on
neocortex internals.

The current workaround is `AgentRegistry.findEffective()`, which composes
disposition via `LivedDispositionSource`. This has three problems:

1. **Coupled to AgentRegistry** — composition logic is duplicated in
   `JpaAgentRegistry` and `InMemoryAgentRegistry`
2. **Disposition-only** — no mechanism for overlays that modify other
   fields (capabilities, goals, briefing)
3. **Not discoverable** — consumers must know to call `findEffective()`
   instead of `findById()`; most don't (zero callers outside tests)

## Design

### New types in eidos-api

#### `AgentIdentityOverlay`

```java
public interface AgentIdentityOverlay {

    AgentDescriptor apply(AgentDescriptor authored);

    default int priority() { return 0; }
}
```

- **Descriptor-in, descriptor-out.** Each overlay receives the full
  descriptor (or the previous overlay's output in a chain) and returns a
  modified copy via `toBuilder()`. Matches the established composition
  pattern used by `ArchetypeDeriver`, `SituationalProfileDeriver`, and
  privacy filtering in `EidosAgentApi`.
- **Pipeline semantics.** When multiple overlays are registered, they
  chain: overlay N's output becomes overlay N+1's input. This is not
  parallel-apply — each overlay sees the cumulative result of all
  preceding overlays.
- **Priority ordering.** Lower `priority()` values run first. Default is
  0. The resolver detects duplicate priorities at startup and fails fast,
  naming the conflicting overlays.
- **Same-reference-return contract.** An overlay that makes no
  modification MUST return the input descriptor unchanged (same object
  reference). This enables identity optimization — the resolver and
  callers can use `==` to detect no-op composition without deep
  comparison.
- **Context-independent by design.** Overlays compose identity, which is
  inherently context-free. Context-dependent composition (render format,
  dispatch scenario) belongs in consumers of the composed descriptor, not
  in overlays. This is a deliberate constraint — the overlay SPI
  signature intentionally omits a context parameter.

#### `LivedDispositionSource` (unchanged)

```java
@FunctionalInterface
public interface LivedDispositionSource {
    AgentDisposition resolveEffective(String agentId, String tenancyId,
                                      AgentDisposition authored);
}
```

Stays in eidos-api as a narrow typed facade for disposition-only
overlays. Implementors who only modify disposition use this simpler API
instead of `AgentIdentityOverlay`. The runtime adapts it into the overlay
chain (see `DispositionOverlayAdapter` below).

### Runtime implementation

#### `EffectiveAgentResolver` (concrete class)

```java
@ApplicationScoped
public class EffectiveAgentResolver {

    @Inject AgentRegistry agentRegistry;
    @Inject Instance<AgentIdentityOverlay> overlays;

    // sorted overlay list, built at @PostConstruct
    private List<AgentIdentityOverlay> sortedOverlays;

    @PostConstruct
    void init() {
        sortedOverlays = /* sort by priority, fail-fast on duplicates */;
    }

    public Optional<AgentDescriptor> resolve(String agentId,
                                              String tenancyId) {
        return agentRegistry.findById(agentId, tenancyId)
                            .map(this::applyOverlays);
    }

    private AgentDescriptor applyOverlays(AgentDescriptor descriptor) {
        var result = descriptor;
        for (var overlay : sortedOverlays) {
            result = overlay.apply(result);
        }
        assertIdentityInvariance(descriptor, result);
        return result;
    }

    private void assertIdentityInvariance(AgentDescriptor original,
                                           AgentDescriptor result) {
        if (!original.agentId().equals(result.agentId())
            || !original.tenancyId().equals(result.tenancyId())) {
            throw new IllegalStateException(
                "Overlay chain mutated identity fields: agentId or tenancyId");
        }
    }
}
```

- **Concrete `@ApplicationScoped` class, not an SPI interface.** The
  overlays are the extension point, not the resolver. Follows the
  `CdiPromptAssembler` pattern — a concrete class that discovers and
  chains SPI participants.
- **Single-agent resolution.** `resolve(agentId, tenancyId)` is the only
  method. Consumers who query via `find(AgentQuery)` and want effective
  descriptors call the resolver per result. We commit to per-agent
  resolution; bulk optimization (I/O batching at the overlay level)
  would require a future API change if needed.
- **Post-chain identity assertion.** After all overlays run, the resolver
  asserts that `agentId` and `tenancyId` are unchanged. Tenancy isolation
  is enforced structurally throughout the platform — the overlay chain
  must not be an exception. A buggy overlay that mutates identity fields
  would cause a cross-tenant data leak; the assertion prevents this.
- **Fail-fast on duplicate priorities.** `@PostConstruct` sorts overlays
  and throws if two overlays share the same priority value.

#### `DispositionOverlayAdapter`

```java
@ApplicationScoped
public class DispositionOverlayAdapter implements AgentIdentityOverlay {

    @Inject Instance<LivedDispositionSource> source;

    @Override
    public AgentDescriptor apply(AgentDescriptor authored) {
        if (!source.isResolvable()) return authored;
        var effective = source.get().resolveEffective(
            authored.agentId(), authored.tenancyId(),
            authored.disposition());
        if (effective == authored.disposition()) return authored;
        return authored.toBuilder().disposition(effective).build();
    }

    @Override
    public int priority() { return 1000; }
}
```

- **Bridges `LivedDispositionSource` → `AgentIdentityOverlay`.** This is
  the exact logic currently duplicated in `JpaAgentRegistry.findEffective()`
  and `InMemoryAgentRegistry.findEffective()`, lifted into a standalone
  adapter.
- **Priority 1000.** Disposition overlay runs late — personality
  composition should see structural modifications from earlier overlays
  first (if any). The high default leaves room for other overlays at
  lower priorities.
- **Identity optimization preserved.** Uses `==` on disposition to avoid
  unnecessary `toBuilder().build()` when the source returns the authored
  disposition unchanged. Follows the same-reference-return contract.
- **Absent source = no-op.** When no `LivedDispositionSource` bean is
  registered, the adapter returns the authored descriptor unchanged.
  This replaces the `NoOpLivedDispositionSource` `@DefaultBean` — absence
  is the no-op.

### Removals

| What | Where | Why |
|------|-------|-----|
| `findEffective()` default method | `AgentRegistry.java` | Replaced by `EffectiveAgentResolver.resolve()` |
| `findEffective()` override | `JpaAgentRegistry.java` | Logic moved to `DispositionOverlayAdapter` |
| `findEffective()` override | `InMemoryAgentRegistry.java` | Logic moved to `DispositionOverlayAdapter` |
| `Instance<LivedDispositionSource>` injection | `JpaAgentRegistry`, `InMemoryAgentRegistry` | No longer needed — adapter handles it |
| `NoOpLivedDispositionSource` class | `eidos-core` | Replaced by absence of `LivedDispositionSource` bean |
| `livedDispositionSource()` `@DefaultBean` producer | `EidosCoreProducer.java` | No longer needed |
| `findEffective` test methods | `AgentRegistrySpiTest.java` | Migrate to `EffectiveAgentResolverTest` |

**Cross-repo callers verified:** grep for `findEffective` across agency,
engine, neocortex, and claudony returned zero hits. agency#487 tracks
*future* migration to `EffectiveAgentResolver`, not existing calls to
`findEffective()`.

### Test plan

#### `EffectiveAgentResolverTest` (new, in runtime tests)

| Test | What it verifies |
|------|------------------|
| No overlays registered | Returns authored descriptor unchanged |
| Single overlay modifies disposition | Composed descriptor returned with new disposition |
| Multiple overlays in priority order | Lower priority runs first, pipeline chains correctly |
| Overlay returns authored unchanged | Same reference passthrough, no rebuild |
| Agent not found | `Optional.empty()` |
| Overlay mutates agentId | `IllegalStateException` thrown |
| Overlay mutates tenancyId | `IllegalStateException` thrown |
| Duplicate overlay priorities | Fail-fast at startup |

#### `DispositionOverlayAdapterTest` (new, in runtime tests)

| Test | What it verifies |
|------|------------------|
| `LivedDispositionSource` not resolvable | Returns authored unchanged |
| Source returns same disposition (`==`) | No `toBuilder()` rebuild |
| Source returns different disposition | Rebuild via `toBuilder()` |
| Priority is 1000 | Explicit priority assertion |

#### Existing test migration

- `AgentRegistrySpiTest` — remove `findEffective` test methods (lines
  ~92, ~112, ~118, ~176). Leave `findById` and `find` tests intact.

## Module placement

| Type | Module | Package |
|------|--------|---------|
| `AgentIdentityOverlay` | `casehub-eidos-api` | `io.casehub.eidos.api` |
| `LivedDispositionSource` | `casehub-eidos-api` (unchanged) | `io.casehub.eidos.api` |
| `EffectiveAgentResolver` | `casehub-eidos` (runtime) | `io.casehub.eidos.runtime` |
| `DispositionOverlayAdapter` | `casehub-eidos` (runtime) | `io.casehub.eidos.runtime` |

## Cross-repo impact

| Repo | Action | Issue |
|------|--------|-------|
| **neocortex** | Migrate `LivedDispositionSource` impl (no change needed — interface unchanged). Optionally implement `AgentIdentityOverlay` directly for broader overlays. | neocortex#1304 |
| **agency** | Migrate from `agentRegistry.findById()` + manual `EffectiveCognitiveDefaults` to `effectiveAgentResolver.resolve()`. | agency#487 |
| **engine** | Consumers that need composed identity switch to `EffectiveAgentResolver`. | — |

Neocortex's existing `LivedDispositionSource` implementation requires no
code changes — the interface is unchanged. The `DispositionOverlayAdapter`
in eidos runtime discovers it automatically.

## References

- `AgentRegistry.java` — existing `findEffective()` default method and `LivedDispositionSource` Javadoc
- `JpaAgentRegistry.java:96-106` — existing `findEffective()` override with disposition composition
- `InMemoryAgentRegistry.java:78-86` — duplicate implementation
- `LivedDispositionSource.java` — narrow typed SPI for disposition overlays
- `NoOpLivedDispositionSource.java` — default no-op implementation (to be deleted)
- `EidosCoreProducer.java:127-131` — `@DefaultBean` producer (to be deleted)
- `CdiPromptAssembler` — precedent for concrete class + SPI participant pattern
- `ArchetypeDeriver.java`, `SituationalProfileDeriver.java` — `toBuilder()` composition precedents
- neocortex#1304 — cross-repo design issue
- neocortex#1107 — store-of-record decision (option A)
- agency#487 — consumer migration tracking
- Decision review R1-02 (identity guardrail), R1-03 (priority collision), R1-06 (concrete class)
