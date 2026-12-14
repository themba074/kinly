# Feature 3C synthetic provider-adapter fixtures

These fixtures define the provider-neutral outcomes required before a concrete
adapter is selected. They contain no coordinates, addresses, tokens, or real
provider payloads.

| Capability | Fixture | Required outcome |
|---|---|---|
| MapRenderer | bounded success metadata | Renderable metadata only; no provider secret or raw location in logs |
| MapRenderer | timeout | `PROVIDER_UNAVAILABLE`, retryable, stale UI state |
| Geocoder | synthetic success | Bounded display label and confidence; no unvalidated provider fields |
| Geocoder | no result | `NOT_FOUND`, no guessed address |
| Geocoder | rate limit | `RATE_LIMITED`, retry-after bounded and provider-neutral |
| RouteEstimator | malformed response | `INVALID_PROVIDER_RESPONSE`, no route persisted |
| RouteEstimator | outage | `PROVIDER_UNAVAILABLE`, journey remains truthful and usable offline |
| All | oversized response | `INVALID_PROVIDER_RESPONSE`, payload discarded |

Every adapter test must assert that coordinates, query text, tokens, and raw
request/response bodies are absent from logs and audit records.
