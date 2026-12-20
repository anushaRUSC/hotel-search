# Repository implementation guidelines

## Scope and approval

- Use [RESEARCH_SPEC.md](RESEARCH_SPEC.md) as the reference for the research controls, service boundaries, and search behavior.
- For Milestone 1, obtain the researcher's approval of the proposed implementation plan before writing any Java source, including tests.
- Keep the implementation within the approved milestone. Update the specification and README when an approved change affects documented search behavior.

## Implementation

- Target Java 25. Use Spring Boot and Maven for the application, Jackson for JSON, and JUnit 5 for tests. Keep dependencies limited to those needed for the approved milestone.
- Keep candidate selection, dependency calls, aggregation, and filtering in one shared orchestrator. Keep HTTP validation and response construction in the API package.
- Access inventory, prices, ratings, amenities, and cancellation data through their service interfaces. Restrict complete JSON records to the simulated service implementations and their catalog.
- Use stable hotel IDs and result ordering. Keep the checked-in catalog synthetic and deterministic. Use fictitious hotel identities and avoid proprietary datasets and code.
- Preserve the distinctions among missing attributes, false, and zero. Validate constraint field names, operators, JSON types, and ranges. Compare numbers as decimals. Preserve constraint order and support multiple constraints on the same field.
- Use ordinary in-process service implementations and straightforward Java types. Keep dependency interfaces suitable for substituting controlled implementations in tests and future experiments.

## Verification

- Run `mvn clean verify` with Java 25 before reporting the milestone complete. Include results for unit tests and HTTP integration tests, along with any checks blocked by the environment.
- Cover comparison boundaries, false and zero, missing data, service aggregation, deterministic ordering, invalid requests, successful searches, and empty results.
- Keep build and run instructions and reproducible API examples in the README.
