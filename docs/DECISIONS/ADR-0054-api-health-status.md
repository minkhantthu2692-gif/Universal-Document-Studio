# ADR-0054: API health/status diagnostics storage

## Status
Completed (2026-12-18). Implemented as P5.6.

## Context
P5.1-P5.5 provide an encrypted key vault, provider contracts, catalog discovery,
multiple keys and routing configuration. The vault metadata previously omitted
health and last-tested state because no real lightweight provider test existed.
P5.6 adds only storage and typed update semantics; it does not add a network
probe or claim provider health without evidence.

## Decision
Add `ApiKeyHealthStatus` with `UNKNOWN`, `VALID`, `INVALID`, `RATE_LIMITED` and
`UNAVAILABLE`, and add nullable `lastTestedAtEpochMillis` to
`ApiKeyCredential`.

Expose `ApiKeyVault.updateHealth(...)` and typed
`ApiKeyHealthUpdateResult`. `UNKNOWN` requires a null timestamp and clears prior
state. Real statuses require a non-negative timestamp. Repeat updates are
no-ops. Unknown credentials and invalid requests are reported explicitly.

Upgrade `ApiKeyVaultCodec` to version 3. Read versions 1, 2 and 3; v1/v2 records
decode with unknown health. Rewriting the index on a later change persists v3.
Fail closed for invalid status/timestamp combinations, malformed indexes,
unsupported versions and invalid existing fields. Unknown JSON fields remain
tolerated.

Renaming preserves health metadata. Replacing or moving a credential resets stale
health because the tested secret or provider context may no longer be the same.

## Consequences
- Health is an explicitly recorded result, never inferred from secret encryption,
  decryption, save, routing or provider availability.
- No network client or concrete provider probe belongs to this task.
- Later P5.7-P5.10 and UI.10 can display or consume health only as externally
  supplied test state.
- Existing v1/v2 vault indexes remain readable; corrupt or unsupported v3 indexes
  continue to block mutations.
