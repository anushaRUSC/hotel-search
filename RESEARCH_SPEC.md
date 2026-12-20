# Hotel Search Simulator Research Specification

## Research objective

This independent empirical software engineering study asks whether reporting explicit constraint-verification states in API responses improves the reliability of LLM agents during partial backend failures. The simulator provides a controlled, reproducible hotel-search environment for comparing response contracts.

## Planned experimental contracts

| Contract | Information returned when a dependency fails |
| --- | --- |
| A | A generic failure indication |
| B | The failed dependency, the failure reason, and the affected fields |
| C | Everything in Contract B plus an explicit verification state for each requested constraint |

Contract C will include an ordered `constraintVerification` array with one entry per requested constraint, in request order. Each entry will contain the complete constraint definition (`field`, `operator`, and `value`) and its `state`. The planned verification states are `SATISFIED` when available evidence confirms a constraint, `VIOLATED` when available evidence contradicts it, and `UNVERIFIED` when available evidence cannot establish either outcome. The comparison will use the same dataset, search orchestration, and failure conditions for all three contracts. The API response layer will vary the information communicated to the agent. Details such as the experimental response schemas and fault scenarios belong to later milestones.

## Architecture

The application uses Java 25, Spring Boot, Maven, JUnit 5, and Jackson. A version-controlled JSON dataset contains approximately 50 fictional hotels across multiple cities. Stable IDs, fixed attribute values, and stable result ordering make the same search reproducible.

| In-process service | Data it owns for the search |
| --- | --- |
| Inventory | Hotel ID, hotel name, and city |
| Pricing | Nightly room price |
| Ratings | Guest rating on a scale of 0–5 |
| Amenities | Free Wi-Fi, parking, and breakfast availability |
| Cancellation | Free cancellation availability |

The service implementations share a catalog loaded from the JSON resource at application startup. Only those implementations access complete catalog records. Each service exposes its own projection. The orchestrator finds city candidates through Inventory, fetches the remaining projections by hotel ID through the four service interfaces, assembles search results, and applies the constraints. It returns a domain result to the API layer, which owns HTTP status codes and response serialization. The service interfaces provide a boundary where future fault injection can supply controlled dependency outcomes.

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
