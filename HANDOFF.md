# HANDOFF — eidos

## Last Session

Research session: audited eidos capabilities, consumer usage (qhorus, agency), and internet/scholar landscape. Key finding: consumers barely use eidos's rich signals (vocabulary subsumption, epistemic domains, routing metadata). Discovered qhorus's speech act taxonomy (11 types, Searle hierarchy in ADR-0005) is the highest-impact candidate for eidos-vocab. Filed 5 issues (#288–#292), queued 4.

## Immediate Next Step

Implement #288 — InteractionTypeTerm vocabulary: move qhorus MessageType into eidos-vocab as VocabularyTerm with specializes() hierarchy from ADR-0005.

## References

- Blog: `docs/blog/2026-12-07-mdp01-the-feature-nobody-uses.md`
- Queue: `.notes/.plan` — #288 (InteractionTypeTerm), #290 (routing facade), #289 (A2A cards, punted), #291 (activation steering, tracking)
- Issues not queued: #292 (identity drift detection, punted)
