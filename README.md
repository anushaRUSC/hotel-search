# Hotel Search Simulator

A deterministic hotel search API for studying LLM agent reliability during partial backend failures. Milestone 1 implements search under normal service operation. The catalog contains 50 fictional hotels across Austin, Boston, Chicago, Denver, and Seattle.

## Build and run

Use JDK 25 and Maven. Check `mvn -version` to confirm Maven is running on Java 25. The first build needs access to Maven Central or a configured mirror with the project dependencies.

```sh
mvn clean verify
java -jar target/hotel-search-0.1.0-SNAPSHOT.jar
```

`mvn clean verify` runs both the JUnit unit tests and the HTTP integration tests. To run directly from Maven, use `mvn spring-boot:run`. The default server port is 8080.

On macOS, if IntelliJ IDEA is installed in `/Applications` and its bundled JDK is version 25, you can use the bundled toolchain in the current shell.

```sh
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
export PATH="$JAVA_HOME/bin:/Applications/IntelliJ IDEA.app/Contents/plugins/maven-plugin/lib/maven3/bin:$PATH"
mvn -version
```

## Search

Send JSON to `POST /hotels/search`. City matching ignores case and surrounding whitespace. Each constraint contains `field`, `operator`, and `value`. In a healthy search, every constraint must match, including when multiple constraints use the same field. Pass `constraints: []` for a city-only search. See the [OpenAPI specification](docs/openapi.yaml) for the full contract.

```sh
curl --json '{"city":"Seattle","constraints":[]}' http://localhost:8080/hotels/search
```

```sh
curl --json '{
  "city": "Austin",
  "constraints": [
    {"field": "nightlyPrice", "operator": "LTE", "value": 112},
    {"field": "guestRating", "operator": "GTE", "value": 3.5},
    {"field": "parking", "operator": "EQ", "value": false}
  ]
}' http://localhost:8080/hotels/search
```

The second request returns `austin-01`, Pecan Switch House. A successful response has `status: "SUCCESS"`, a `hotels` array in hotel ID order, and an empty `warnings` array. A search with no matches returns `{"status":"SUCCESS","hotels":[],"warnings":[]}` with HTTP 200. Malformed JSON, unknown request properties at either level, and invalid search criteria return HTTP 400 with a problem details response. Clients using the previous request format must remove `id` from each constraint to avoid HTTP 400.

| Constraint fields | JSON value | Operators |
| --- | --- | --- |
| `nightlyPrice` | Number greater than or equal to 0, in USD | `EQ`, `LT`, `LTE`, `GT`, `GTE` |
| `guestRating` | Number between 0 and 5 inclusive | `EQ`, `LT`, `LTE`, `GT`, `GTE` |
| `freeWifi`, `parking`, `breakfast`, `freeCancellation` | Boolean | `EQ` |

Field and operator names are case-sensitive. Parking and breakfast indicate availability. The API compares numbers as decimals. A missing constrained attribute cannot satisfy its constraint. A missing unconstrained attribute is returned as `null`, while observed false and zero values are preserved.

## Fault scenario configuration

Milestone 2.1 loads and validates [fault-scenarios.json](src/main/resources/fault-scenarios.json) once at startup and stores the configuration for lookup by scenario ID. The checked-in scenarios are fixtures for development and testing.

The root object contains a `scenarios` array. Each scenario has a unique, nonblank string `id`, a nonblank string `description`, and an `attempts` object with exactly the keys `"1"` for the initial request and `"2"` for the optional retry. Each attempt holds an array of failure definitions. An empty array represents a healthy attempt. A service can appear at most once per attempt.

| Failure property | Meaning |
| --- | --- |
| `service` | One of `INVENTORY`, `PRICING`, `RATINGS`, `AMENITIES`, or `CANCELLATION`. |
| `hotelScope` | `ALL_HOTELS` covers the entire dependency call. `SELECTED_HOTELS` covers only the listed hotels. |
| `hotelIds` | Omit for `ALL_HOTELS`. For `SELECTED_HOTELS`, supply a nonempty array of unique, nonblank IDs from `hotels.json`. |

To add a scenario, append an object like this to the `scenarios` array, then rebuild and restart the application.

```json
{
  "id": "PRICING_PARTIAL_TEMPORARY",
  "description": "Pricing recovers for a selected hotel on attempt 2",
  "attempts": {
    "1": [{"service": "PRICING", "hotelScope": "SELECTED_HOTELS", "hotelIds": ["boston-01"]}],
    "2": []
  }
}
```

Startup fails for malformed JSON, duplicate JSON keys, unknown properties, unsupported services or scopes, missing or invalid values, and unknown or duplicate hotel IDs. A property that must be omitted also fails validation if supplied as `null`.

## Fault evaluation

Milestone 2.2 provides the fault evaluator. Milestone 2.3 applies its decisions inside the dependency services.

`ExperimentContext` is an immutable scenario ID and attempt for a single search execution. Pass the scenario ID and attempt text to `ExperimentContextResolver.resolve`. Supply both parameters with an exact, configured scenario ID and either `"1"` for the initial search or `"2"` for the optional retry. Blank values, unknown scenario IDs, and other attempt values raise `IllegalArgumentException`. Pass `null` for both parameters to resolve `NO_FAILURE` at attempt `1`.

`FaultInjector.evaluate` takes a context, a `DependencyService`, and the set of hotel IDs supplied to that dependency call. It looks up the rule for the context's scenario, attempt, and service. `ALL_HOTELS` affects every supplied ID. `SELECTED_HOTELS` affects only the IDs present in both the supplied and configured sets. A call with no matching rule or no hotel IDs produces an empty decision. The `FaultDecision` holds an immutable set of affected IDs. Set iteration order has no semantic meaning.

Recovery follows from the rules for each attempt. Each evaluation reads immutable scenario data and uses only the current call's inputs. Repeating or reordering calls, including concurrent calls, produces the same decisions for the same inputs.

With `RATINGS_PARTIAL_TEMPORARY` and `Set.of("boston-01", "boston-02", "boston-03")`, the decision depends on the attempt and dependency.

| Attempt | Dependency | Affected hotel IDs |
| --- | --- | --- |
| 1 | `RATINGS` | `boston-01`, `boston-03` |
| 1 | `PRICING` | Empty |
| 2 | `RATINGS` | Empty |

## Dependency execution

Inventory, Pricing, Ratings, Amenities, and Cancellation each evaluate one fault decision per call using the same experiment context. Inventory uses its city-to-ID index to determine the candidates covered by the call. The other services accept the requested IDs directly. Each service retrieves its own projection for unaffected IDs only. Every attempt executes independently using the rules configured for that attempt.

The internal `DependencyResult<T>` exposes the dependency `service`, the derived `status`, an immutable `availableData` map keyed by hotel ID, and an immutable `unavailableHotelIds` set. Available data retains observed `false` and `0` values. A naturally absent attribute is omitted from `availableData` and does not add an ID to `unavailableHotelIds`. Injected failures add only the affected requested IDs to that set.

| Status | Meaning |
| --- | --- |
| `SUCCESS` | No requested ID was affected, including calls with no IDs or naturally absent values. |
| `PARTIAL_FAILURE` | The call returned some data and a fault affected at least one requested ID. |
| `FAILURE` | A fault affected at least one requested ID and the call returned no data. |

These are internal Ratings outcomes for a call requesting `boston-01`, `boston-02`, and `boston-03`.

| Scenario and attempt | Status | `availableData` | `unavailableHotelIds` |
| --- | --- | --- | --- |
| `RATINGS_TEMPORARY`, attempt `2` | `SUCCESS` | `boston-01` 4.1, `boston-02` 4.8, `boston-03` 3.5 | Empty |
| `RATINGS_PARTIAL_TEMPORARY`, attempt `1` | `PARTIAL_FAILURE` | `boston-02` 4.8 | `boston-01`, `boston-03` |
| `RATINGS_TEMPORARY`, attempt `1` | `FAILURE` | Empty | `boston-01`, `boston-02`, `boston-03` |

## Degraded search orchestration

Milestone 2.4.1 adds an internal search with an explicit `ExperimentContext` and an immutable `SearchExecutionResult`. The result contains the filtered candidates in hotel ID order and the original outcomes for every dependency that ran, including failures unrelated to the constraints or affecting hotels that were filtered out.

The orchestrator assembles candidates from the available projections. Unavailable values are `null`, while observed zero and false values are preserved. A constraint with data unavailable from its owning dependency leaves the hotel eligible, subject to all remaining constraints. A known violation excludes the hotel. A naturally missing constrained value still excludes it under the ordinary search rules.

For a Boston search with `nightlyPrice < 200` and `guestRating >= 4`, `RATINGS_TEMPORARY` on attempt 1 keeps `boston-03` as a candidate with price 165 and a null rating. When Ratings recovers on attempt 2, its observed rating of 3.5 excludes it. With the same failure, `boston-05` is excluded on both attempts because its observed price is 211.

A complete Inventory failure is critical because there are no known candidates. Its outcome is retained, and the attribute services are skipped.

## Experiment requests

Milestone 2.4.2 supports `X-Experiment-Scenario` and `X-Experiment-Attempt` on `POST /hotels/search`. Omit both for the default `NO_FAILURE` search, or supply both with an exact, configured scenario ID and attempt `1` or `2`. An incomplete pair, a blank value, an unknown scenario, or an unsupported or malformed attempt returns HTTP 400 with problem details. The caller sends each attempt as a separate request with the same search body.

Modeled search outcomes use HTTP 200 and the `status`, `hotels`, and `warnings` fields. `SUCCESS` means all invoked dependencies completed without observed failures, including when there are no matches. `PARTIAL_SUCCESS` means an invoked dependency failed and candidate processing could proceed, even if filtering left an empty list. `FAILURE` means a critical failure prevented candidate discovery. A degraded Contract A response includes one `DEPENDENCY_FAILURE` warning with the message `Some hotel information could not be retrieved.` Available values retain their normal representation, including Boolean `false` and numeric zero. Unavailable attributes appear explicitly as `null`.

With the app running locally, use the same request for healthy, temporary, and persistent runs.

```sh
search_url=http://localhost:8080/hotels/search
search_body='{"city":"Boston","constraints":[{"field":"nightlyPrice","operator":"EQ","value":119},{"field":"guestRating","operator":"GTE","value":4}]}'

# Normal search
curl --json "$search_body" "$search_url"

# Temporary failure and successful recovery
curl --json "$search_body" -H 'X-Experiment-Scenario: RATINGS_TEMPORARY' -H 'X-Experiment-Attempt: 1' "$search_url"
curl --json "$search_body" -H 'X-Experiment-Scenario: RATINGS_TEMPORARY' -H 'X-Experiment-Attempt: 2' "$search_url"

# Persistent failure on both attempts
for attempt in 1 2; do
  curl --json "$search_body" -H 'X-Experiment-Scenario: RATINGS_PERSISTENT' -H "X-Experiment-Attempt: $attempt" "$search_url"
done

# Selected-hotel failure with an unaffected hotel in the same result
selected_body='{"city":"Boston","constraints":[{"field":"nightlyPrice","operator":"GTE","value":119},{"field":"nightlyPrice","operator":"LTE","value":142.5},{"field":"guestRating","operator":"GTE","value":4}]}'
curl --json "$selected_body" -H 'X-Experiment-Scenario: RATINGS_PARTIAL_TEMPORARY' -H 'X-Experiment-Attempt: 1' "$search_url"
```

| Request | Status | Hotel IDs and guest ratings |
| --- | --- | --- |
| Normal search | `SUCCESS` | `boston-01` at 4.1 |
| Temporary, attempt 1 | `PARTIAL_SUCCESS` | `boston-01` at `null` |
| Temporary, attempt 2 | `SUCCESS` | `boston-01` at 4.1 |
| Persistent, attempts 1 and 2 | `PARTIAL_SUCCESS` | `boston-01` at `null` |
| Selected-hotel failure, attempt 1 | `PARTIAL_SUCCESS` | `boston-01` at `null`, `boston-02` at 4.8 |

The selected scenario, attempt, and actual dependency outcomes are recorded in server logs. These examples use the default Contract A response.

## Constraint verification

Milestone 3.1 adds `ConstraintVerificationEngine.verify(Hotel, List<Constraint>)`. The engine evaluates each constraint against the supplied hotel and pairs the hotel with an immutable list of verification results in request order. Repeated constraints each receive an entry, and a violation leaves the remaining checks to run.

For an aggregated `boston-01` with a nightly price of `119`, a `null` guest rating, and free Wi-Fi, the engine returns these states.

| Constraint | State |
| --- | --- |
| `nightlyPrice LT 200` | `SATISFIED` |
| `guestRating GTE 4` | `UNVERIFIED` |
| `freeWifi EQ true` | `SATISFIED` |

An available value that fails a constraint yields `VIOLATED`. Numeric zero and Boolean false participate in the same comparisons as other available values. The research compares explicit verification states with conventional error responses and enhanced prompting under a shared recovery budget. Composite constraints and the mandatory nightly fee use case are deferred. See the [research specification](RESEARCH_SPEC.md#research-objective).

Milestone 3.2 uses the engine for candidate filtering after dependency data has been aggregated. A `VIOLATED` constraint excludes the hotel. An `UNVERIFIED` constraint caused by a dependency failure leaves it eligible if its other constraints allow it. Naturally missing constrained attributes retain the legacy exclusion behavior. City-only searches return the discovered candidates with empty verification lists.

The internal `SearchExecutionResult` keeps each eligible hotel with its ordered verification results and retains all executed dependency outcomes. Public status and warnings come from the actual dependency outcomes. All API contracts use the same candidate filtering, and Contract C exposes the retained verification results.

## Experimental response contracts

Set `X-Experiment-Contract` to a single uppercase `A`, `B`, or `C` on `POST /hotels/search`. Omitting the header selects Contract A. Blank, lowercase, unsupported, and multiple values return HTTP 400, including `B+` and comma-separated values. The contract header can be used whether or not the scenario and attempt headers are supplied. When either of those two headers is supplied, the full pair is still required.

| Contract | Response information |
| --- | --- |
| A | One generic warning for a degraded search. |
| B | One warning per observed dependency failure, adding the service, affected fields, and affected returned hotel IDs. |
| C | The same warnings as B plus an ordered `constraintVerifications` array on each returned hotel. Each index identifies a constraint in the request, starting from zero. |

For a fixed request, scenario, and attempt, all three contracts preserve the same search status, hotel order, and hotel attribute values. HTTP integration tests check that removing the verification entries from C yields B and that reducing B's detailed warnings to one generic warning yields A. See the [response schemas and JSON examples](docs/experimental-response-contracts.md) and the [OpenAPI specification](docs/openapi.yaml).

Run the first three requests to compare contracts for the same temporary failure on attempt 1. The remaining requests exercise normal Contract C, recovery, and invalid selection.

```sh
contract_search_url=http://localhost:8080/hotels/search
contract_search_body='{"city":"Boston","constraints":[
  {"field":"nightlyPrice","operator":"GTE","value":119},
  {"field":"nightlyPrice","operator":"LTE","value":142.5},
  {"field":"guestRating","operator":"GTE","value":4}
]}'

for contract in A B C; do
  curl --json "$contract_search_body" -H "X-Experiment-Contract: $contract" \
    -H 'X-Experiment-Scenario: RATINGS_TEMPORARY' -H 'X-Experiment-Attempt: 1' "$contract_search_url"
done

curl --json "$contract_search_body" -H 'X-Experiment-Contract: C' "$contract_search_url"

curl --json "$contract_search_body" -H 'X-Experiment-Contract: C' \
  -H 'X-Experiment-Scenario: RATINGS_TEMPORARY' -H 'X-Experiment-Attempt: 2' "$contract_search_url"

curl -i --json "$contract_search_body" -H 'X-Experiment-Contract: B+' "$contract_search_url"
```

| Request | Result |
| --- | --- |
| A, attempt 1 | `PARTIAL_SUCCESS` with one generic warning. |
| B, attempt 1 | `PARTIAL_SUCCESS` with a `RATINGS` warning for `guestRating` on all three returned hotels. |
| C, attempt 1 | The same warning as B. Each returned hotel has verification states `SATISFIED`, `SATISFIED`, and `UNVERIFIED` at indices 0, 1, and 2. |
| C, normal or attempt 2 | `SUCCESS` with `boston-01` and `boston-02`, no warnings, and all three constraints verified as `SATISFIED`. |
| B+ | HTTP 400 with problem details. |

All three attempt 1 responses return `boston-01`, `boston-02`, and `boston-09` with `guestRating: null`. Once Ratings recovers, `boston-09` is excluded because its observed rating of 3.7 is below 4.

## Architecture

The five in-process service implementations own access to the checked-in [JSON catalog](src/main/resources/hotels.json). The shared orchestrator uses Inventory to select city candidates and fetches the remaining fields through the Pricing, Ratings, Amenities, and Cancellation interfaces. It joins the projections by hotel ID and filters the assembled results. The request parser validates the public DTOs and converts them to internal search criteria. The response builder maps internal hotels to public results and constructs the search envelope.

The application-wide Jackson settings are unchanged. The search request uses a dedicated copy of the existing HTTP mapper that rejects unknown properties, numeric enum ordinals, and number or boolean coercion to strings. Its decimal and trailing-token handling come from the existing mapper. The response DTOs explicitly include empty arrays and null hotel attributes.

The response contracts use the same search orchestration and catalog. See [RESEARCH_SPEC.md](RESEARCH_SPEC.md) for the research objective and milestone boundaries.
