# Repository implementation guidelines

## Scope and approval

- Use [RESEARCH_SPEC.md](RESEARCH_SPEC.md) as the reference for the research controls, service boundaries, and search behavior.
- For Milestone 1, obtain the researcher's approval of the proposed implementation plan before writing any Java source, including tests.
- Keep the implementation within the approved milestone. Update the specification and README when an approved change affects documented search behavior.

## Implementation

- Target Java 25. Use Spring Boot and Maven for the application, Jackson for JSON, and JUnit 5 for tests. Keep dependencies limited to those needed for the approved milestone.
- Use explicit Java types in production code and tests, including local variables, loop variables, try-with-resources declarations, and record patterns. Do not use `var`.
- Keep candidate selection, dependency calls, aggregation, and filtering in one shared orchestrator. Keep HTTP validation and response construction in the API package.
- Access inventory, prices, ratings, amenities, and cancellation data through their service interfaces. Restrict complete JSON records to the simulated service implementations and their catalog.
- Use stable hotel IDs and result ordering. Keep the checked-in catalog synthetic and deterministic. Use fictitious hotel identities and avoid proprietary datasets and code.
- Preserve the distinctions among missing attributes, false, and zero. Validate constraint field names, operators, JSON types, and ranges. Compare numbers as decimals. Preserve constraint order and support multiple constraints on the same field.
- Use ordinary in-process service implementations and straightforward Java types. Keep dependency interfaces suitable for substituting controlled implementations in tests and future experiments.

## Milestone 2 and later implementation rules

- Keep deterministic scenarios in version-controlled `fault-scenarios.json`. Validate scenario IDs, services, scopes, hotel IDs, and attempts at startup and reject invalid or ambiguous configurations. Simulate complete, partial, and simultaneous failures with one generic dependency failure type and no artificial delays. See [Failure simulation](RESEARCH_SPEC.md#failure-simulation).
- Keep `hotels.json` and the in-memory catalog immutable. Evaluate faults before reading affected attributes. Access hotel data through service projections in the orchestrator and preserve `null`, `false`, and `0`. See [Ground-truth isolation](RESEARCH_SPEC.md#ground-truth-isolation).
- Let the experiment runner select the scenario and control the initial request and optional retry through the `X-Experiment-Scenario` and `X-Experiment-Attempt` headers. Use the original request for the retry. Keep the backend stateless across requests and make no automatic downstream retries. Reject invalid or incomplete simulation parameters and preserve normal searches when both are absent. See [Bounded agent recovery](RESEARCH_SPEC.md#bounded-agent-recovery).
- Use one orchestrator for all contracts. Aggregate structured failures and observed attributes, evaluate constraints as `SATISFIED`, `VIOLATED`, or `UNVERIFIED` during partial failure, retain unverified candidates without known violations, and preserve stable hotel ordering. Derive `PARTIAL_SUCCESS` or `SUCCESS` from actual dependency outcomes even when no hotels are returned. See [Search orchestration and partial failures](RESEARCH_SPEC.md#search-orchestration-and-partial-failures).
- Keep experimental inputs and underlying search behavior identical across contracts. Apply contract selection only in the response layer and limit the difference between Contracts B and C to verification metadata. Match the initial failures for paired scenarios. Keep scenario controls and expected outcomes from the LLM and ground-truth evaluation outside the search API. See [Experimental fairness and isolation](RESEARCH_SPEC.md#experimental-fairness-and-isolation).

## Verification

- Run `mvn clean verify` with Java 25 before reporting the milestone complete. Include results for unit tests and HTTP integration tests, along with any checks blocked by the environment.
- Cover comparison boundaries, false and zero, missing data, service aggregation, deterministic ordering, invalid requests, successful searches, and empty results.
- Add the applicable automated coverage in [Milestone 2 and later verification](RESEARCH_SPEC.md#milestone-2-and-later-verification), including parity checks once the experimental contracts are implemented.
- Keep build and run instructions and reproducible API examples in the README.
