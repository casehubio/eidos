# A2A v1.0 Agent Card Bridge — Design Spec

**Issue:** casehubio/eidos#289
**Date:** 2026-12-08
**Branch:** issue-289-a2a-agent-card-bridge

## Summary

Emit spec-compliant A2A v1.0 signed Agent Cards from `AgentDescriptor`. The bridge is an external exchange adapter — CaseHub's internal identity card (`RenderFormat.A2A_CARD`) remains unchanged for LLM-to-LLM communication within the platform. The bridge maps eidos's richer identity model to the A2A v1.0 standard schema, with eidos-specific data preserved in a `casehub-eidos` extension block.

## Motivation

A2A v1.0 is a Linux Foundation standard (March 2026) with 150+ member organisations and production deployments across all three major clouds. Eidos has the richest structured agent description model in the ecosystem, but its internal `A2A_CARD` format is a CaseHub-native rendering — not spec-compliant. Bridging this means any agent described in eidos is automatically discoverable by any A2A-compatible system.

**Why not replace the internal format?** A2A v1.0 is semantically flatter than eidos. Disposition profiles, cognitive functions, archetype hierarchies, vocabulary-grounded subsumption, and per-capability routing signals have no A2A equivalent. The internal format serves CaseHub's nuanced identity-aware dispatch; the bridge serves external discoverability. Two formats, two audiences.

## Architecture

The bridge lives in `eidos-core`, subpackage `io.casehub.eidos.core.a2a`. It delegates to the existing `EidosRenderPipeline` for descriptor-to-JSON mapping, then adds A2A-specific structure, extensions, and signing.

```
AgentDescriptor + A2AServerConfig
        │
   A2ACardEmitter (thin orchestrator in eidos-core)
        ├── delegates to EidosRenderPipeline for descriptor→JSON
        ├── maps to A2A v1.0 schema (skills, description, etc.)
        ├── assembles casehub-eidos extension block
        ├── signs via DocumentSigningService
        │
   A2AAgentCard (spec-compliant, optionally signed)
```

The existing `RenderFormat.A2A_CARD` and `assembleA2aCard()` are unchanged. The bridge is additive — no existing code is modified, no existing tests break.

## Data Model

### New types in `io.casehub.eidos.core.a2a`

#### `A2AAgentCard` — spec-compliant output record

| Field | Type | Required | Source |
|---|---|---|---|
| `name` | String | Y | `descriptor.name()` |
| `description` | String | Y | Priority chain (see below) |
| `version` | String | Y | `descriptor.version()` |
| `supportedInterfaces` | `List<A2AInterface>` | Y | `A2AServerConfig` |
| `capabilities` | `A2ACapabilities` | Y | Protocol flags from config + extensions |
| `defaultInputModes` | `List<String>` | Y | Union of capability inputTypes |
| `defaultOutputModes` | `List<String>` | Y | Union of capability outputTypes |
| `skills` | `List<A2ASkill>` | Y | Mapped from `AgentCapability` |
| `provider` | `A2AProvider` | N | `descriptor.provider()` |
| `signatures` | `List<A2ASignature>` | N | From `DocumentSigningService` |

#### `A2AServerConfig` — runtime deployment config

| Field | Type | Required | Description |
|---|---|---|---|
| `interfaces` | `List<A2AInterface>` | Y | Endpoints with protocol bindings |
| `streaming` | `boolean` | N | Protocol streaming support |
| `pushNotifications` | `boolean` | N | Protocol push notification support |

#### `A2AInterface`

| Field | Type | Required |
|---|---|---|
| `url` | `String` | Y |
| `protocolBinding` | `ProtocolBinding` (enum: JSONRPC, GRPC, HTTP_JSON) | Y |
| `protocolVersion` | `String` | Y |
| `tenant` | `String` | N |

#### `A2ASkill` — mapped from `AgentCapability`

| Field | Type | Required | Source |
|---|---|---|---|
| `id` | `String` | Y | Capability name |
| `name` | `String` | Y | Capability name |
| `description` | `String` | Y | Enriched (LLM) → declared → synthesized |
| `tags` | `List<String>` | Y | Vocabulary ancestors + epistemicDomains keys |
| `inputModes` | `List<String>` | N | Capability inputTypes |
| `outputModes` | `List<String>` | N | Capability outputTypes |

#### `A2ACapabilities` — protocol feature flags

| Field | Type | Description |
|---|---|---|
| `streaming` | `Boolean` | From A2AServerConfig |
| `pushNotifications` | `Boolean` | From A2AServerConfig |
| `extendedAgentCard` | `boolean` | Always `true` (eidos extensions present) |
| `extensions` | `List<A2AExtension>` | Contains `casehub-eidos` extension |

#### `A2ASignature` — JWS wrapper

| Field | Type | Description |
|---|---|---|
| `protectedHeader` | `String` | Base64url-encoded JWS header |
| `signature` | `String` | Base64url-encoded JWS signature |

### Extension block: `casehub-eidos`

Lives inside `capabilities.extensions` as an `AgentExtension` with name `casehub-eidos`. Contains the full eidos identity data that standard A2A fields cannot represent.

| Field | Type | Description |
|---|---|---|
| `schemaVersion` | `String` | Extension schema version (initially "1.0") |
| `slot` | `Object` | value, vocabularyUri, label, vocabularyName |
| `avatar` | `String` | Visual identity code |
| `archetype` | `Object` | value, label, description, adjectives |
| `disposition` | `Object` | Per-axis weighted values with vocabulary URIs |
| `dispositionProfile` | `Object` | Jungian cognitive functions, MBTI derivation |
| `frameworks` | `Array` | Deduplicated vocabulary URI index |
| `goals` | `Array` | PUBLIC goals with priority |
| `constraints` | `Array` | PUBLIC constraints with severity |
| `routingSignals` | `Object` | Per-skill: qualityHint, latencyHintP50Ms, costHint, epistemicDomains |
| `providerConfigs` | `Array` | Per-provider config maps |

The extension block structure mirrors the existing `assembleA2aCard()` output — CaseHub-aware external consumers can read it with the same parsing logic they'd use for the internal format.

## Field Mapping

### Standard A2A fields

| Eidos (AgentDescriptor) | A2A v1.0 field | Mapping |
|---|---|---|
| `name()` | `name` | Direct copy |
| — | `description` | Synthesized via priority chain |
| `version()` | `version` | Direct copy |
| — | `supportedInterfaces` | From A2AServerConfig.interfaces |
| — | `capabilities` | Protocol flags from A2AServerConfig |
| All capability inputTypes | `defaultInputModes` | Union, deduplicated. A2A expects MIME types; eidos uses semantic labels. Map known labels to MIME types (e.g. "text" → "text/plain", "code" → "text/plain", "json" → "application/json"). Unknown labels pass through as `application/x-eidos-{label}`. |
| All capability outputTypes | `defaultOutputModes` | Same mapping as inputModes |
| `capabilities[]` | `skills[]` | Per-capability mapping (see below) |
| `provider()` | `provider.organization` | Direct copy |
| — | `signatures` | From DocumentSigningService |

### Extension fields

| Eidos (AgentDescriptor) | Extension path | Mapping |
|---|---|---|
| `disposition()` | `disposition` | Full per-axis weighted values with vocab URIs |
| `disposition().dispositionProfile()` | `dispositionProfile` | Cognitive functions + derived MBTI |
| `archetype()` | `archetype` | Value, label, description, adjectives |
| Vocabulary URIs | `frameworks` | Deduplicated active vocabulary index |
| `publicGoals()` | `goals` | PUBLIC only, sorted by priority |
| `publicConstraints()` | `constraints` | PUBLIC only, sorted by severity |
| Per-capability routing signals | `routingSignals` | Keyed by capability name |
| `providerConfigs()` | `providerConfigs` | Direct copy |
| `slot()` | `slot` | With vocabulary grounding |
| `avatar()` | `avatar` | Direct copy |

## Description Priority Chain

The A2A `description` field (required) is synthesized from available descriptor data:

1. **Briefing excerpt:** If `descriptor.briefing()` is present and ≤200 characters, use it directly. Human-authored content is the highest quality source.
2. **LLM-generated:** If a `ChatModel` is available (injected via CDI), generate a description from briefing + slot + capabilities. Follows the existing dual-path pattern in `EidosSystemPromptRenderer`.
3. **Structural fallback:** Compose deterministically: `"A {slot} agent with {cap1, cap2, ...} capabilities"`, appending `", embodying the {archetype} archetype"` if present.

The structural fallback guarantees a description always exists, independent of LLM availability.

## Tag Derivation

For each `AgentCapability`, tags are derived as follows:

1. Start with the capability name as a tag
2. If `capabilityVocabulary` is set and registered in `VocabularyRegistry`:
   - Resolve the capability name to a `VocabularyTerm`
   - Walk `specializes()` ancestors up to **depth 3**
   - Add each ancestor's value as a tag
3. If `epistemicDomains` is present: add each domain key as a tag
4. Deduplicate the tag list

Capabilities without vocabulary grounding get the capability name as the sole tag. This is acceptable — vocabulary grounding is encouraged but not required.

## Signing Pipeline

1. `A2ACardEmitter` assembles the complete card JSON (all fields except `signatures`)
2. Canonicalize via **JCS (RFC 8785)** — deterministic JSON serialization
3. Call `DocumentSigningService.signDetached(canonicalizedBytes, signingIdentity)`
4. If signature returned: wrap as JWS (RFC 7515) — `protected` (base64url JWS header) + `signature` (base64url JWS signature), add to `signatures` array
5. If `NoOpDocumentSigningService` (default): `signatures` field omitted — unsigned card

No key management infrastructure is designed in this issue. Production signing requires a `DocumentSigningService` implementation — that's a deployment concern.

## Caching

The emitter does **not** use the existing `RenderedPromptCache`. Card output depends on descriptor + server config + signing key state — different invalidation triggers from the render pipeline's cache. Initial implementation: no caching. Cards are emitted on demand. Caching is a follow-up optimization if card emission becomes a hot path.

## Emitter API

```java
@ApplicationScoped
public class A2ACardEmitter {

    // Injected: EidosRenderPipeline, VocabularyRegistry, 
    //           Instance<ChatModel>, DocumentSigningService

    public A2AAgentCard emit(AgentDescriptor descriptor,
                             A2AServerConfig serverConfig) {
        // 1. Delegate to pipeline for descriptor→JSON mapping
        // 2. Synthesize description (priority chain)
        // 3. Map capabilities → skills with tag derivation
        // 4. Aggregate defaultInputModes/defaultOutputModes
        // 5. Assemble casehub-eidos extension block
        // 6. Build A2A capabilities (protocol flags + extensions)
        // 7. Compose full card JSON
        // 8. Sign via DocumentSigningService
        // 9. Return A2AAgentCard
    }
}
```

## Testing Strategy

- **Unit tests:** `A2ACardEmitter` with mock pipeline and no-op signer. Verify field mapping, tag derivation, description priority chain, extension structure.
- **Integration tests:** Full CDI wiring with vocabulary registry and real descriptors. Verify spec compliance of output JSON against A2A v1.0 schema structure.
- **Roundtrip tests:** Parse emitted card JSON and verify all eidos data is recoverable from extensions.
- **Existing tests:** No changes to existing `A2A_CARD` / `assembleA2aCard()` tests — internal format is unchanged.

## Deferred Concerns

- **Card hosting/discovery endpoint:** Who serves `/.well-known/agent.json`, multi-tenancy URL mapping, card freshness — deployment concern, separate issue.
- **Multi-tenancy model:** Per-tenancy card variants, tenancyId in external cards — the emitter receives a specific descriptor (already tenancy-scoped); multi-tenancy routing is a hosting concern.
- **Alternative interop targets:** MCP metadata, OASF, EU AI Act agent identification — A2A v1.0 is the dominant standard; additional targets are future work.
- **Card caching:** Follow-up optimization if card emission becomes a hot path.
- **Card validation:** Schema validation of emitted cards against A2A v1.0 proto definition — follow-up.

## References

- A2A v1.0 spec — https://a2a-protocol.org/latest/specification/
- A2A Agent Card schema — https://www.agentcard.net/agent-card-schema
- ADR-0002 — Separate A2A enrichment from narrative enrichment
- ADR-0006 — No compliance status in A2A_CARD rendering
- Protocol PP-20260611-228599 — Capability numeric metadata renders only in A2A_CARD
- Protocol PP-20260613-608684 — A2A structural assembly hash coverage
- `EidosRenderPipeline.assembleA2aCard()` — existing internal card rendering
- `A2ASemanticEnrichmentStep` — existing LLM enrichment for capability descriptions
- `DocumentSigningService` — platform signing SPI in casehub-platform-api
- Decision review: `/Users/mdproctor/reviews/casehub-eidos/issue-289-decision-20261208-140240/`
