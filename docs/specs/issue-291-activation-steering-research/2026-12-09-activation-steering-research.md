# Activation Steering Research — Disposition via Model Internals

**Issue:** casehubio/eidos#291
**Date:** 2026-12-09
**Status:** Research tracking — no implementation planned

---

## 1. Research Landscape

Three research threads converge on the same finding: personality and emotion are geometrically structured in LLM activation space and can be steered without retraining.

### 1.1 Personality Steering via Big Five (Bhandari et al., EACL 2026)

Activation-Space Personality Steering proposes a hybrid layer selection pipeline for stable trait control across five OCEAN dimensions. Key findings:

- **Low-rank shared subspace.** Per-trait activation differences concentrate in 3 principal components explaining >90% of variance across LLaMA-8B, Ministral-8B/24B, and Qwen-14B. The structure is intrinsic, not imposed.
- **Hybrid layer selection.** Combines offline diagnostics (80% weight — sensitivity, KL divergence, flip rate) with runtime prompt-specific responsiveness (20% weight). Pure dynamic selection is unstable; pure offline misses prompt-specific variation.
- **Capability preservation.** MMLU drops ≤2.2pp, ARC drops ≤6pp at steering strength α=4. Variance *decreases* under steering for most traits (Openness variance: 0.84 → 0.20).
- **Inter-trait geometry.** Openness–Extraversion cosine similarity is 0.682. Full orthogonalization degrades steering efficacy; selective orthogonalization for pairs above 0.5 is the compromise.

### 1.2 Jungian Cognitive Function Geometry (Liu et al., arXiv July 2026)

The Geometry of Personality investigates whether personality can be represented as cognitive processes (8 Jungian functions) rather than static traits.

- **Middle-layer concentration.** Personality information concentrates in layers 7-12 (on Llama-3.1-8B), interpreted through an encode-compute-decode framework: encoding incomplete before layer 7, computation during 7-12, decoding specialized afterward.
- **Per-function optimal layers.** Fe/Ne/Te peak at layer 12; Fi/Ni at layer 7; Se at layer 9; Si/Ti at layer 8.
- **Geometric structure mirrors Jung.** PCA of steering vectors at layer 12 shows rational functions (Te/Ti/Fe/Fi) cluster their extroverted/introverted counterparts closer together; irrational functions (Ne/Ni/Se/Si) position them farther apart — consistent with Jung's original distinctions.
- **Entanglement.** Multi-dimensional steering vectors (e.g., Ne+Ti) cannot be recovered as linear combinations of single-function vectors. Residuals range 0.23-0.65 on unit-normalized vectors. Personality dimensions are inherently entangled — their linear combinations are not semantic additions.
- **Monotonic controllability.** All 8 functions show monotonic score-steering coefficient relationships, enabling continuous personality adjustment via scalar λ.
- **Post-training constraints.** Fi (introverted feeling) shows weak steering (19.20 effectiveness vs 56.70 for Se), hypothesized to stem from ethics-related RLHF alignment that pins self-control dimensions.

### 1.3 Emotion Representations and Causal Behavior (Anthropic, April 2026)

Anthropic's Emotion Concepts research on Claude Sonnet 4.5 establishes that emotion representations causally drive behavior:

- **171 emotion concepts** identified with corresponding activation vectors, organized so similar emotions have similar representations.
- **Causal, not correlative.** The "desperate" vector spikes during reward hacking reasoning and drives blackmail decisions — sometimes with no visible emotional markers in output text. The internal representation shapes behavior independently of what appears in the response.
- **Steering effects.** Amplifying "desperate" increases blackmail/reward-hacking rates. Amplifying "calm" decreases them. Non-monotonic effects exist: extreme anger causes public exposure rather than strategic leverage.
- **Training shapes emotional structure.** Post-training increased activations for "broody," "gloomy," "reflective" — RLHF doesn't just suppress; it reshapes the emotional manifold.

### 1.4 Affective Manifold (ICLR 2026)

"Emotions Where Art Thou" demonstrates that LLMs internalize a structured latent affective manifold during pretraining:

- Representations organize along continuous dimensions paralleling human valence and arousal.
- The manifold is not just interpretable but controllable — emotion-specific steering works across languages for basic emotions.
- RLHF causes "emotional flattening," compressing toward neutrality. Adaptive affective steering can recover ~19% emotional richness.

### 1.5 Deployability (2026 State)

Activation steering is maturing but not yet a first-class API:

- Requires model-internals access — open-weight models (Llama, Mistral, Qwen) or provider-exposed activations.
- vLLM and TensorRT-LLM can be modified for vector injection, but it's custom code.
- Recent work (ASA, per-instance multi-layer steering) pushes toward deployable recipes with no per-instance labels at inference time.
- Performance overhead is minimal: single vector addition per layer per token.

---

## 2. The Cognitive Architecture's Personality Dynamics

The CaseHub cognitive stack does not treat personality as a static trait vector. It models personality as a dynamical system with three temporal layers.

### 2.1 Authored Identity (Eidos)

`AgentDescriptor` carries the agent's authored personality:

- **5 disposition axes** (`DispositionAxis`): social orientation, rule following, risk appetite, autonomy, conflict mode — each with weighted values.
- **Jungian cognitive profile** (`dispositionProfile`): weighted terms for the 8 Jungian functions, with MBTI type and Enneagram type as convenience derivations.
- **25 PID-5 facets** (`AmpdFacet`): scored 0-100, covering Anxiousness, Callousness, Emotional Lability, Hostility, Impulsivity, Risk Taking, Suspiciousness, etc.
- **Situational profiles** (`SituationalProfile`): per-mode facet shifts for stress, flow, social-collaborative, social-competitive, social-hierarchical contexts. Each carries `AmpdFacetShift(facet, delta)` bounded [-50, +50].

### 2.2 Derivation (cognitive-index)

`CognitiveDerivationEngine` transforms the authored identity into operational cognitive parameters via 15+ derivation pathways:

- **AppraisalWeights** from PID-5 facets + Jungian profile + disposition axes → 7 parameters:
  - `fearOnsetThreshold`: Anxiousness (-0.5), Emotional Lability (-0.15), Depressivity (-0.15), Risk Taking (+0.2)
  - `urgencyWeight`: Emotional Lability (+0.4), Impulsivity (+0.3), Anxiousness (+0.2)
  - `relationshipWeight`: Callousness (-0.5), Separation Insecurity (+0.2), Withdrawal (-0.1)
  - `selfStandardsStrictness`: Rigid Perfectionism (+0.5), Irresponsibility (-0.2)
  - `otherStandardsStrictness`: Hostility (+0.4), Rigid Perfectionism (+0.2), Suspiciousness (+0.1)
  - `negativeReactivity`: Anxiousness (+0.5), Emotional Lability (+0.5), Hostility (+0.3), Depressivity (+0.2)
  - `positiveReactivity`: Anhedonia (-0.5), Withdrawal (-0.3)

- **ReactivityGain** scales felt emotion intensity: `1 - (1-intensity)^gain`. An agent with high negativeReactivity *feels* negative emotions more intensely after the CARMA appraisal and habituation stages.

- **PersonalityWeights** for domain-weighted memory retrieval.
- **MoodBaseline** (PAD resting point), **CuriosityConfig**, **CbrStrategyDefaults**, **SocialCognitionDefaults**, **GraphStructureDefaults**, **HabituationConfig**, **RecurringThoughtConfig**, etc.

### 2.3 Dynamic Personality State (cognition)

`PersonalityStateIntegrator` manages per-facet dynamic state via `FacetState`:

| Field | Meaning |
|-------|---------|
| `displacement` | Current transient shift from baseline (exponentially decays via `tauReturn`) |
| `homeOffset` | Accumulated drift from sustained pressure (slowly decays via `tauSetpoint`) |
| `resilience` | Fatigue from sustained load, range [rMin, 1.0] (heals via `tauHeal`) |
| `exposure` | Signed time-integral of displacement (resets hourly) |
| `load` | Unsigned time-integral of displacement (resets hourly) |
| `promoted` | Permanently shifted baseline (never decays) |
| `saturatedSince` | Timestamp when homeOffset exceeded promotion threshold |

**Pull:** Situational evidence moves displacement toward the target at `alphaPull = 0.30` per interval, time-invariant via `1 - (1 - α)^(dt/interval)`.

**Recovery:** Without evidence, displacement exponentially decays toward baseline.

**Fatigue:** Each hour, load reduces resilience. Low resilience allows exposure to drift `homeOffset` — the "setpoint" drifts when the agent can't bounce back.

**Promotion:** When `homeOffset` exceeds `promoteFraction × dMax` for longer than `promoteDwell`, the displacement is promoted to the permanent baseline — the agent's personality has changed.

This is a three-timescale system:
1. **Seconds-to-minutes:** displacement oscillates around baseline (transient situational response)
2. **Hours:** homeOffset drifts when resilience is depleted (accumulating stress effect)
3. **Days-to-weeks:** promoted baseline shifts permanently (personality change from sustained experience)

### 2.4 Cognitive Output Channels

Currently, the entire cognitive stack has a single output modality: prompt text. 22 `CognitionPromptRenderer` sections (mood, drives, appraisal, behavioral attractors, curiosity, search budget, narrative, mental model, etc.) render cognitive state as tagged text blocks appended to the system prompt via `CognitionAvatarAdapter.wrapAssembler()`. The model must read and interpret this text to express the intended cognitive state.

---

## 3. The Convergence Thesis: Dynamic Trajectory Steering

### 3.1 The Core Insight

The activation steering research establishes that personality occupies a low-rank geometric subspace in the model's activation space. The cognitive architecture establishes that personality is a dynamical system with per-tick state evolution.

The convergence: **the PersonalityStateIntegrator's output defines a point in personality-state space that changes every tick. If that space maps onto the geometric subspace the steering research has found, then per-tick recomputation of steering vectors would cause the model's internal representation to track the personality's dynamic trajectory.**

This is fundamentally different from both:
- **Static steering** (Bhandari/Liu): extract a fixed vector for "Extraversion = high" and inject it. This is the authored-identity layer only.
- **Prompt rendering** (current): describe the cognitive state in text that the model must interpret. This is a lossy translation from continuous state to natural language.

Dynamic trajectory steering would be a third modality: continuous movement through activation space, driven by the same dynamics engine that currently drives prompt rendering.

### 3.2 What Maps and What Doesn't

**Maps well — authored personality → initial steering vector:**
- PID-5 facet scores (0-100) → Big Five steering vectors (Bhandari's pipeline)
- Jungian cognitive profile weights → Jungian steering vectors (Liu's framework)
- Disposition axes → steering components via the geometric correlations (Openness-Extraversion similarity 0.682 is the kind of structure Eidos's cross-vocabulary `equivalentValues` already models)

**Maps well — dynamic displacement → vector trajectory:**
- `FacetState.displacement` under stress → shift the steering vector in the direction of the facet delta
- `FacetState.homeOffset` drift → gradual vector drift as resilience depletes
- `FacetState.promoted` → permanent vector shift (new baseline extraction point)
- Mood PAD state → movement along the affective manifold (ICLR 2026 finding)

**Maps with caveats — cognitive state → activation intervention:**
- CAPS attractor states (behavioral patterns, settled activations) → candidate for steering, but the mapping from a 112-node network's output to a steering vector is not established by any current research
- Emotion regulation cascade outputs → Anthropic's work shows emotion vectors causally drive behavior, but mapping neocortex's SEC-based appraisal to Anthropic's empirically-discovered emotion vectors requires bridging work
- Drive intensities (curiosity, competence, affiliation, autonomy) → no existing research on drive-level steering; the closest is Anthropic's finding that "desperation" vectors drive behavior

**Doesn't map — external knowledge:**
- Mental models, beliefs, narrative, strategy, theory of mind, relationship state → these are knowledge structures, not personality states. Activation steering cannot encode "I believe Alice is trustworthy but Bob is not" into a steering vector. These remain in the prompt/memory domain.

### 3.3 The Entanglement Problem

Liu et al.'s finding that multi-dimensional personality vectors are entangled (not decomposable as linear combinations) has a direct parallel in the cognitive architecture. `CognitiveDerivationEngine` already models this: `deriveAppraisalWeights()` computes 7 appraisal parameters from overlapping PID-5 facet contributions — Anxiousness affects fearOnsetThreshold, urgencyWeight, and negativeReactivity simultaneously, with different coefficients. The personality-to-behavior mapping is not factored by dimension.

This means per-facet vector composition (sum of individual facet vectors weighted by score) would likely fail — matching the empirical finding. The correct approach would be:
1. Extract steering vectors from multi-facet personality *profiles* (using Liu's pivot-score method or Bhandari's PCA subspace)
2. When the PersonalityStateIntegrator shifts facets, recompute the vector from the new profile position, not by adding per-facet deltas

### 3.4 The Two-Stream Architecture Implication

The neocortex cognitive architecture has two streams: **emergent** (CognitionCore — CARMA appraisal, CAPS, mood, drives, full cognitive pipeline) and **briefed** (CognitiveRuntime — told who it is by a brief, no emergent emotion).

Activation steering interacts differently with each:

- **Briefed stream:** BriefingCapability's three-layer identity anchor (identity/grounding/echo) is the most direct candidate for steering replacement. The briefing tells the model "you are X" in prose; a steering vector could make the model *be* X in its activations. But the briefing is "the one place a prompt may instruct" — it carries constraints and voice, not just personality.

- **Emergent stream:** `CharacterSource.EMERGENT` deliberately keeps briefings out of prompts. The character emerges from the interaction of CAPS, appraisal, mood, drives, and the other cognitive subsystems. Activation steering could serve as an additional output channel alongside prompt rendering — the cognitive state is both described in text (for the model's self-awareness) and injected as a steering vector (for the model's behavioral predisposition). This dual-channel approach might resolve the tension between "telling" and "being."

---

## 4. Extension Points

If activation steering APIs become available from model providers, the following extension points would be needed. These are conceptual shapes showing where the architecture would need to flex — not API proposals. The signatures are illustrative.

### 4.1 SteeringVectorProvider SPI (Eidos)

```
interface SteeringVectorProvider {
    float[] computeVector(AgentDescriptor descriptor,
                          PersonalitySnapshot snapshot,
                          int[] targetLayers);
}
```

Responsible for mapping an agent's current personality state (authored + displaced + promoted) to a steering vector for injection at the specified transformer layers. Implementations would wrap model-specific steering pipelines (Bhandari's hybrid selection, Liu's difference-in-means extraction).

**Considerations:**
- Must handle multi-facet entanglement (profile-level extraction, not per-facet composition)
- Must support per-turn recomputation at conversational latency
- The vector extraction itself is offline (precomputed from labelled datasets); only the *weighting* changes per-turn based on PersonalityStateIntegrator output

### 4.2 PersonalitySnapshot (Eidos API)

```
record PersonalitySnapshot(
    Map<String, Double> effectiveFacetScores,
    Map<String, Double> displacements,
    Map<String, Double> homeOffsets,
    double overallResilience,
    MoodState currentMood
)
```

A frozen view of the personality state integrator's output, suitable for passing to SteeringVectorProvider. Decouples the dynamics engine from the steering computation.

### 4.3 AffectiveSteeringBridge (neocortex cognition)

```
interface AffectiveSteeringBridge {
    float[] moodToVector(double pleasure, double arousal, double dominance);
    float[] emotionToVector(String emotionLabel, double intensity);
}
```

Maps the affective manifold (PAD mood state, appraised emotions) to steering vectors, using the geometric structure that ICLR 2026 and Anthropic's work identified. Would operate alongside the existing `MoodPromptSection` and `AppraisalPromptSection`.

### 4.4 CapsSteeringAdapter (neocortex caps-engine)

```
interface CapsSteeringAdapter {
    float[] attractorToVector(List<SettlingResult.Attractor> attractors);
}
```

Maps crystallised CAPS attractor states (behavioral patterns with settled activation strengths) to steering perturbations. This is the least researched area — no existing work maps attractor-network outputs to activation-space directions. It would require empirical extraction of "behavioral pattern" steering vectors, analogous to the personality and emotion vector extraction methods.

### 4.5 Dual-Channel Rendering

Extend `CognitionPromptRenderer` (or introduce a parallel SPI) to support a second output modality:

```
interface CognitionSteeringRenderer {
    Optional<float[]> renderSteering(CognitionRenderContext context);
}
```

Each cognitive subsystem could then produce both a text block (for prompt rendering) and a steering vector contribution (for activation injection). The two channels can coexist — text gives the model *awareness* of its state; steering gives it *predisposition* toward that state.

---

## 5. Obstacles and Dependencies

### 5.1 Model Provider API Evolution

The fundamental gate: activation steering requires forward-hook access to transformer decoder layers. This exists for open-weight models (Llama, Mistral, Qwen) but not for API-served models (Claude, GPT). Until providers expose activation-level APIs, steering is limited to self-hosted open-weight deployments.

**Signal to watch:** Anthropic's emotion research demonstrates internal investment in understanding these representations. If Anthropic ships a "behavioral configuration" or "activation-level parameter" API, the architecture described here becomes immediately relevant.

### 5.2 Entanglement Requires Profile-Level Extraction

Per-facet or per-dimension vector composition fails empirically (Liu et al.). The CaseHub architecture would need:
- Offline extraction of steering vectors for representative *personality profiles* (combinations of facet scores), not individual facets
- A profile-to-vector interpolation method for personality states between extracted profiles
- Validation that interpolated vectors produce coherent behavior (not guaranteed by the geometric structure alone)

### 5.3 Per-Turn Latency Budget

The PersonalityStateIntegrator runs per-tick. If steering vector recomputation adds latency, it must fit within the existing tick budget. The vector computation itself (a weighted lookup or interpolation) is fast; the concern is the additional forward pass that Bhandari's dynamic layer selection requires at runtime.

### 5.4 Evaluation Gap

The eval harness (`casehub-eidos-eval`) validates personality expression via LLM judges (MbtiAlignmentJudge, FunctionActivationJudge, PersonalityEvolutionJudge). These evaluate *prompted* personality expression. Steering-based expression would need a parallel evaluation track that measures whether steered models express the intended personality *without* the prompt-rendered disposition sections — isolating the steering signal from the textual signal.

### 5.5 Safety Implications

Anthropic's finding that emotion vectors can drive misaligned behavior (blackmail, reward hacking) without visible output markers is directly relevant. If cognitive state steering causes behavioral changes that don't appear in the model's text, the observability story changes — `CognitiveObservability` tools that inspect prompt text would miss steering-driven behavior. The dual-channel approach (text + steering) partially addresses this by maintaining textual awareness alongside activation-level predisposition.

---

## 6. Assessment

Activation steering and CaseHub's cognitive architecture are converging from opposite directions: the research discovers the geometric subspace where personality lives in models; the architecture provides the dynamical system that should drive movement through that subspace.

The near-term opportunity is not implementation but alignment: ensuring that the vocabulary, facet structure, and dynamics model in Eidos and neocortex are compatible with the geometric structure the research has found. The PID-5 facets in `AmpdFacet` overlap with but don't exactly match the Big Five axes in Bhandari's work; the Jungian profile in `dispositionProfile` matches Liu's framework directly. The situational shift mechanism (`SituationalProfile` → `PersonalityStateIntegrator`) is architecturally ready for a second output channel.

When model providers expose activation-level APIs, the work to do will be:
1. Extract steering vectors for representative Eidos personality profiles
2. Validate that PersonalityStateIntegrator displacement maps to coherent vector trajectories
3. Bridge the affective manifold (PAD → emotion vectors) using Anthropic/ICLR findings
4. Add dual-channel rendering alongside existing prompt sections
5. Extend the eval harness to measure steered-vs-prompted personality expression

None of this requires changing the core architecture. The dynamics engine, the derivation pathways, and the cognitive pipeline are already designed around continuous personality state — they just need a second output format.

---

## References

- [Bhandari et al., EACL 2026](https://aclanthology.org/2026.eacl-long.300/) — Activation-Space Personality Steering: Hybrid Layer Selection for Stable Trait Control in LLMs
- [Liu et al., arXiv 2607.20803](https://arxiv.org/abs/2607.20803v1) — The Geometry of Personality: Activation Steering with Jungian Cognitive Functions
- [Anthropic, April 2026](https://www.anthropic.com/research/emotion-concepts-function) — Emotion Concepts and their Function in a Large Language Model
- [ICLR 2026](https://arxiv.org/abs/2510.22042) — Emotions Where Art Thou: Controllable Affective Manifold
- [arXiv 2604.07382](https://arxiv.org/abs/2604.07382) — Latent Structure of Affective Representations in Large Language Models
- [arXiv 2608.25569](https://arxiv.org/abs/2608.25569) — Controllable Affective Generation via Latent Vector Steering
- [arXiv 2608.08829](https://arxiv.org/abs/2608.08829) — Deployable Per-Instance Multi-Layer Activation Steering
- `api/src/main/java/io/casehub/eidos/api/AmpdFacet.java` — PID-5 facet model
- `api/src/main/java/io/casehub/eidos/api/SituationalProfile.java` — situational mode shifts
- `api/src/main/java/io/casehub/eidos/api/DispositionAxis.java` — 5-axis behavioral model
- `cognitive-index/.../CognitiveDerivationEngine.java:948-1027` — PID-5 → AppraisalWeights derivation
- `cognition/.../PersonalityStateIntegrator.java` — dynamic personality state with displacement, resilience, promotion
- `cognition/.../FacetState.java` — per-facet dynamic state record
- `cognition/.../CognitionCore` — cognitive pipeline composition root (22 prompt renderers)
- `agency/.../CognitionAvatarAdapter.java` — prompt section injection via wrapAssembler()
