# Hotel Search Simulator Research Specification

## Research objective

This independent empirical software engineering study asks whether explicit constraint-verification states in API responses improve LLM agent reliability during partial backend failures, compared with conventional error responses and an enhanced-prompting baseline. All comparison conditions use the same bounded recovery budget. The simulator provides a controlled, reproducible hotel-search environment for these comparisons.

The study uses individual constraints on the six existing hotel attributes. Composite constraints and the mandatory nightly fee use case are deferred.

## Experimental API contracts

| Contract | Information returned when a dependency fails |
| --- | --- |
| A | A generic failure indication |
| B | Everything in Contract A plus the failed service, affected fields, and affected hotel IDs that appear in the response |
| C | Everything in Contract B plus explicit verification states for each hotel's requested constraints |

Contract C adds a `constraintVerifications` array to each hotel. Each entry contains a zero-based `constraintIndex` into the original request and a `state`. The array follows request order and is empty for city-only searches. All three contracts share the same search status, hotel attributes, and hotel order. See the [response contract definitions](docs/experimental-response-contracts.md) for examples and equivalence rules and [Experimental fairness and isolation](#experimental-fairness-and-isolation) for the shared controls.

Milestones 4.1 and 4.2 define and build all three response models from the same `SearchExecutionResult`. Contracts B and C use identical warnings based on actual dependency failures and list only affected hotels that survive filtering. Contract C copies the retained verification states using their request positions.

Milestone 4.3 exposes all three contracts through the optional `X-Experiment-Contract` header on `POST /hotels/search`. Omission selects A. A supplied header must have one uppercase value of `A`, `B`, or `C`. Invalid values, including `B+`, yield HTTP 400 before search execution. The enhanced-prompting condition B+ uses Contract B. Contract selection is independent of the scenario and attempt headers and applies only when building the response from the shared search result. See the [README contract requests](README.md#experimental-response-contracts).

## Architecture

The application uses Java 25, Spring Boot, Maven, JUnit 5, and Jackson. A version-controlled JSON dataset contains approximately 50 fictional hotels across multiple cities. Stable IDs, fixed attribute values, and stable result ordering make the same search reproducible.

| In-process service | Data it owns for the search |
| --- | --- |
| Inventory | Hotel ID, hotel name, and city |
| Pricing | Nightly room price |
| Ratings | Guest rating on a scale of 0–5 |
| Amenities | Free Wi-Fi, parking, and breakfast availability |
| Cancellation | Free cancellation availability |

The service implementations share a catalog loaded from the JSON resource at application startup. Only those implementations access complete catalog records. Each service exposes its own projection. The orchestrator finds city candidates through Inventory, fetches the remaining projections by hotel ID through the four service interfaces, assembles search results, and applies the constraints. It returns a domain result to the API layer, which owns HTTP status codes and response serialization.

## Milestone 1 API behavior

`POST /hotels/search` accepts a required nonblank `city` string and a required `constraints` array. City matching ignores case and surrounding whitespace. Each constraint contains a `field`, an `operator`, and a JSON `value`. The parser preserves the request order in the internal search criteria. Every supplied constraint must match, including when multiple constraints use the same field. An empty array performs a city-only search.

| Fields | Value | Operators |
| --- | --- | --- |
| `nightlyPrice` | Nonnegative JSON number in USD | `EQ`, `LT`, `LTE`, `GT`, `GTE` |
| `guestRating` | JSON number from 0 through 5, inclusive | `EQ`, `LT`, `LTE`, `GT`, `GTE` |
| `freeWifi`, `parking`, `breakfast`, `freeCancellation` | JSON boolean | `EQ` |

Field and operator names are case-sensitive. Numeric comparisons use decimal values, so `4` and `4.0` compare as equal. Malformed requests, unknown properties, and unsupported field/operator/value combinations return HTTP 400. Parking and breakfast indicate availability.

Successful searches return HTTP 200 with `status: "SUCCESS"`, a `hotels` array sorted by hotel ID, and an empty `warnings` array. Searches with zero matches return the same envelope with an empty `hotels` array. Boolean false and numeric zero are observed values. A missing attribute from an otherwise successful lookup excludes the hotel only when that attribute is required by a constraint. A missing, unconstrained attribute on a returned hotel is represented explicitly as JSON `null`. The [OpenAPI specification](docs/openapi.yaml) defines the public contract.

Milestone 1 covers dependency success, request validation, and ordinary search results. Later work covers fault injection, partial failures, the experimental response contracts, verification metadata, LLM integration, and evaluation. Databases, authentication, bookings, payments, a frontend, and cloud deployment are outside this milestone.

## Milestone 2 and later implementation requirements

Milestone 2.1 implements startup loading and validation of the fault scenario catalog. Milestone 2.2 implements experiment context validation and standalone fault evaluation. Milestone 2.3 applies configured failures in the dependency services. Milestone 2.4.1 adds degraded aggregation and candidate filtering to the orchestrator. Milestone 2.4.2 exposes experiment header binding and generic degraded responses through the existing search endpoint.

### Failure simulation

- Store predefined scenarios in a version-controlled `fault-scenarios.json` file. Load and validate the file at application startup and fail startup on invalid or ambiguous configurations. Require a nonblank, unique ID for each scenario. Validate service names against the service table above, failure scopes, affected hotel IDs against the catalog, and attempt numbers against the two-attempt protocol below. Allow at most one failure definition for each service per attempt. The checked-in scenarios are development and test fixtures. See the [README configuration guide](README.md#fault-scenario-configuration) for the schema.
- Support complete failures of a dependency call, partial failures for a nonempty set of specified hotel IDs, and simultaneous failures of multiple dependencies. A complete failure applies to the entire call. A partial failure applies to the configured hotels covered by the call, with the other hotels processed normally.
- Use the same generic dependency failure type for timeouts, connection failures, and service unavailability. Model failures as logical service outcomes with no artificial network delays.

### Deterministic fault evaluation

An immutable `ExperimentContext` identifies the scenario and attempt for one search execution. The transport-independent resolver accepts an exact, configured scenario ID and attempt text `"1"` or `"2"`. It resolves two absent parameters to `NO_FAILURE` on attempt `1` and rejects incomplete or invalid parameters.

For each call, the fault injector looks up the validated scenario, finds the matching service rule for that attempt, and returns an immutable set of affected hotel IDs. A full scope returns the supplied hotel IDs, a selected scope returns their intersection with the configured IDs, and an absent rule or an empty hotel set yields an empty set. Recovery is determined entirely by the difference between the first and second attempt's rules. Evaluation uses only the call's hotel IDs and the validated configuration. Repeated, out-of-order, and concurrent calls with the same inputs produce the same decision. See the [README fault evaluation examples](README.md#fault-evaluation).

### Dependency execution outcomes

The orchestrator passes the same experiment context to each dependency it calls. Inventory resolves the requested candidate IDs through an immutable case-insensitive city index. Each service evaluates the shared fault injector once per call and retrieves only its own projection for unaffected IDs. The catalog and its attributes remain immutable across attempts.

`FaultDecision` identifies planned unavailability for the IDs covered by one call. `DependencyResult<T>` records actual execution through an immutable map of available values and a disjoint set of IDs affected by the failure. The dependency status is `SUCCESS` when the affected set is empty, `PARTIAL_FAILURE` when data is returned alongside affected IDs, and `FAILURE` when a fault affects requested IDs and no data is returned. Natural absences are omitted from both collections. An empty request succeeds.

The orchestrator retains Inventory's outcome and any attribute outcomes it actually executes. If Inventory produces no available candidates, the downstream attribute calls are skipped. See the [README dependency outcome examples](README.md#dependency-execution) for observed values across attempts.

### Ground-truth isolation

- Treat `hotels.json` and its in-memory catalog as immutable ground truth. Simulate failures in downstream service outcomes. Each service exposes only the attributes it owns and evaluates the applicable failure before retrieving the affected attributes from the catalog.
- The research assumes that the original experimental hotel catalog has a value for every supported constraint field. Missing attributes during experimental searches arise from injected dependency failures. Naturally missing source data is outside the research scope. Final experimental catalog completeness will be validated during protocol preparation in Milestone 8.
- The Search Orchestrator obtains all hotel data through downstream service interfaces. Within the search backend, complete records are confined to the simulated service implementations and their catalog.
- Represent unavailable attributes as `null`. Preserve observed `false` and `0` values as valid evidence.

### Bounded agent recovery

- Each experimental run allows at most two search API invocations. Attempt `1` is the initial request. Attempt `2` is an optional retry with the original search request and constraints in the same order.
- The experiment runner selects the scenario and assigns the attempt number through the internal headers `X-Experiment-Scenario` and `X-Experiment-Attempt`. The backend evaluates each request independently of any previous request. It makes no automatic retries of failed downstream calls.
- Requests with neither simulation header use `NO_FAILURE` on attempt `1`. If either header is present, return HTTP 400 unless both headers are supplied with an exact, configured scenario ID and an attempt of `1` or `2`. See the [README request examples](README.md#experiment-requests).

### Search orchestration and partial failures

- Use one Search Orchestrator for Contracts A, B, and C. Aggregate successful downstream projections with structured dependency failure information that identifies the failed service and affected scope and fields. Preserve stable hotel ordering by hotel ID across responses.
- In Milestone 2.4.1, filter against available evidence and exclude candidates with known violations. When the owning dependency reports a hotel ID as unavailable, keep evaluating the remaining constraints and retain the hotel if those constraints allow it. Naturally absent constrained attributes retain Milestone 1 behavior. Retained incomplete candidates are eligible for further evaluation.
- Return an internal search result containing the filtered candidates and all actual dependency outcomes, even when filtering removes every candidate or a failed dependency is unrelated to the constraints. A complete Inventory failure is critical. When Inventory returns no available candidates, the attribute services have no outcomes because their calls are skipped.
- The API derives execution status from actual outcomes. It returns HTTP 200 with `SUCCESS` when there are no observed dependency failures, `PARTIAL_SUCCESS` when candidate processing can proceed despite an observed failure, or `FAILURE` when a critical failure prevents candidate discovery. An empty hotel list can occur with any status. Degraded Contract A responses contain one generic `DEPENDENCY_FAILURE` warning. All contracts encode unavailable values as JSON `null`.
- Server logs record the scenario ID, attempt, overall status, invoked dependency outcomes, and affected hotel IDs. The logs exclude hotel attribute values, and operational diagnostics stay separate from the agent-visible response.

### Milestone 3.1 constraint verification

The standalone engine evaluates one aggregated hotel against its requested constraints using only the supplied attributes. It returns one immutable result per constraint in request order, including repeated and contradictory constraints. Each entry retains the original constraint definition. An empty request constraint list yields an empty verification list.

The engine returns `SATISFIED` when an available value meets a constraint, `VIOLATED` when an available value fails it, and `UNVERIFIED` when the corresponding attribute is `null`. It uses the existing decimal and Boolean comparisons and treats `0` and `false` as observed values. Invalid constraint definitions are rejected during construction. Each evaluation is independent, including evaluations that follow a violation.

### Milestone 3.2 verification-based filtering

The orchestrator runs the verification engine once per aggregated hotel, evaluating all requested constraints in order before deciding whether to retain the candidate. `SATISFIED` permits retention. `VIOLATED` excludes the hotel. `UNVERIFIED` permits retention when the corresponding dependency reports the hotel as unavailable and no known constraint is violated. The existing dependency outcomes also preserve legacy filtering for naturally missing constrained values. City-only searches retain the discovered candidates with empty verification lists.

`SearchExecutionResult` pairs each retained hotel with its immutable, ordered constraint verification list in hotel ID order. Candidates with `UNVERIFIED` constraints are eligible for further evaluation. The result also retains every dependency outcome from the search, even when filtering excludes all affected hotels. The API derives execution status and warnings from those outcomes.

All experimental API contracts use this common filtering result. Only Contract C exposes the retained verification states.

### Experimental fairness and isolation

- Use identical catalog data, search requests, failure configurations, observed attributes, and candidate-filtering logic for Contracts A, B, and C. Apply the selected contract only in the response layer, after fault simulation and search orchestration. Contract C adds only the explicit verification metadata to Contract B.
- Keep scenario IDs, failure schedules, future recovery conditions, and expected experimental outcomes outside the information available to the LLM. Keep ground-truth evaluation separate from the search API.
- For each paired recoverable and persistent scenario, use identical initial failure conditions. On the optional retry, the paired fault clears in the recoverable scenario and persists in the persistent scenario. The same scenario, service, requested hotel IDs, and attempt number must produce the same failure outcome across repeated calls.

### Milestone 2 and later verification

Add automated tests as the applicable functionality is implemented. Cover all of the following.

- No-failure regression behavior, including successful searches with no matches.
- Complete and partial dependency failures, including simultaneous failures of multiple dependencies and `PARTIAL_SUCCESS` when filtering leaves no hotels.
- Paired recoverable and persistent failure scenarios and deterministic outcomes across repeated requests.
- Preservation of `null`, `false`, and `0`, including isolation of immutable ground-truth data during simulated failures.
- Retention of candidates with unverified constraints and exclusion of candidates with known violations.
- Startup rejection of invalid or ambiguous failure configurations and request rejection of invalid simulation headers.
- Identical underlying search behavior across experimental contracts. Milestone 4.3 checks HTTP responses for the same body, scenario, and attempt with only the contract header varied. Removing C's verification entries must yield B. Removing B's warning diagnostics and consolidating equivalent warnings must yield A. Both comparisons preserve array order. The final experimental reproducibility checks are part of Milestone 8.

Run all applicable tests with Java 25 and Maven using `mvn clean verify`. Report unit and HTTP integration test results and any verification steps blocked by the environment.
