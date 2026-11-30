# io.casehub.eidos.api.EvidenceDiversityAssessment

**Package:** `io.casehub.eidos.api`

**Kind:** `record`

## Fields

### `UNKNOWN` (`io.casehub.eidos.api.EvidenceDiversityAssessment`)

### `actorTypes` (`java.util.Set<ActorType>`)

### `crossUnitCount` (`int`)

### `distinctUnitCount` (`int`)

### `maxOrgDistance` (`int`)

### `meanOrgDistance` (`double`)

### `sameUnitCount` (`int`)

### `unitDiversityLevel` (`io.casehub.eidos.api.EvidenceDiversityLevel`)

### `unknownCount` (`int`)

### `warnings` (`java.util.List<java.lang.String>`)

## Record Components

### `actorTypes` (`java.util.Set<ActorType>`)

### `crossUnitCount` (`int`)

### `distinctUnitCount` (`int`)

### `maxOrgDistance` (`int`)

### `meanOrgDistance` (`double`)

### `sameUnitCount` (`int`)

### `unitDiversityLevel` (`io.casehub.eidos.api.EvidenceDiversityLevel`)

### `unknownCount` (`int`)

### `warnings` (`java.util.List<java.lang.String>`)

## Constructors

### `public EvidenceDiversityAssessment(int sameUnitCount, int crossUnitCount, int unknownCount, int distinctUnitCount, double meanOrgDistance, int maxOrgDistance, java.util.Set<ActorType> actorTypes, io.casehub.eidos.api.EvidenceDiversityLevel unitDiversityLevel, java.util.List<java.lang.String> warnings)`

#### Parameters

- `sameUnitCount` (`int`)
- `crossUnitCount` (`int`)
- `unknownCount` (`int`)
- `distinctUnitCount` (`int`)
- `meanOrgDistance` (`double`)
- `maxOrgDistance` (`int`)
- `actorTypes` (`java.util.Set<ActorType>`)
- `unitDiversityLevel` (`io.casehub.eidos.api.EvidenceDiversityLevel`)
- `warnings` (`java.util.List<java.lang.String>`)

## Methods

### `public java.util.Set<ActorType> actorTypes()`

### `public int crossUnitCount()`

### `public int distinctUnitCount()`

### `public final boolean equals(java.lang.Object o)`

#### Parameters

- `o` (`java.lang.Object`)

### `public final int hashCode()`

### `public int maxOrgDistance()`

### `public double meanOrgDistance()`

### `public int sameUnitCount()`

### `public final java.lang.String toString()`

### `public io.casehub.eidos.api.EvidenceDiversityLevel unitDiversityLevel()`

### `public int unknownCount()`

### `public java.util.List<java.lang.String> warnings()`
