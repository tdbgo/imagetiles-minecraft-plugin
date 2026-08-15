# Clientless display scenarios

ImageTiles keeps packet-session decisions in deterministic Java classes so the highest-risk behavior can be exercised without a Minecraft client. These tests are not screenshots or protocol emulation; they verify the state and delivery invariants surrounding the packet adapter.

The 0.3.0-SNAPSHOT verification run executes 71 tests across 27 suites. In addition to the display scenarios below, the suite covers image limits and decoding, URL policy/import persistence, YAML and tile-cache integrity, virtual ID allocation, floor/ceiling orientation, language fallback, and the optional legacy database migration. Exact multi-version compile and runtime evidence is tracked in [COMPATIBILITY.md](COMPATIBILITY.md).

## Covered production-shaped cases

1. A maximum-default 256-tile display enters view. At the default budget of 64 map packets per tick, all map IDs arrive exactly once, in order, over four ticks.
2. Multiple placements reuse one image. Pending and already-sent map IDs are de-duplicated per player session, so placements do not multiply pixel traffic.
3. A player moves around the visibility boundary. Entering within 64 blocks displays the placement, remaining between 64 and 80 blocks keeps it displayed, and crossing 80 blocks removes it without boundary churn. Pending pixels are cancelled when the last placement using them leaves view, while shared placements keep their common queue alive.
4. A player leaves and re-enters the same placement during one session. Virtual frames are recreated, but map pixels already known by the client are not resent.
5. A reconnect or world change starts a new client map session. The sent set is cleared and every required tile becomes eligible for delivery again.
6. A packet send fails partway through a queue. Successfully delivered IDs remain committed, while the failed ID stays first in the queue for a delayed retry; no later ID is silently skipped.
7. Invalid tile lengths and partial batches fail before queue mutation. The `-1` unlimited setting remains supported, while zero and other negative budgets are rejected.
8. A deterministic 10,000-operation model mixes image entry, shared placements, partial drains, exits, and session resets across twelve image sizes. It checks reference counts continuously and rejects every duplicate delivery or missing pixel set for a still-visible image.

One map tile contains 16,384 palette bytes. The default 64-packet budget therefore schedules 1,048,576 raw pixel bytes per player per tick before protocol framing or compression. It is pacing, not a workload cap: every accepted tile stays queued and `-1` can disable pacing.

## What this cannot prove

- that a particular vanilla client visually renders every packet correctly;
- client-specific frame rotation, transparency, reconnect cache behavior, or ViaVersion translation;
- network compression ratios or latency on a production connection;
- BKCommonLib behavior beyond packet construction and isolated server startup.

Those risks remain covered indirectly by the multi-version compile gate and isolated Paper startup tests. A matching-client visual test is still the definitive protocol/render check, but it is no longer the only evidence for queue completeness, retry safety, re-entry behavior, or visibility transitions.
