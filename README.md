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

Send JSON to `POST /hotels/search`. City matching ignores case and surrounding whitespace. Each constraint contains `field`, `operator`, and `value`. The API preserves constraint order and requires every constraint to match, including when multiple constraints use the same field. Pass `constraints: []` for a city-only search. See the [OpenAPI specification](docs/openapi.yaml) for the full contract.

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

## Architecture

The five in-process service implementations own access to the checked-in [JSON catalog](src/main/resources/hotels.json). The shared orchestrator uses Inventory to select city candidates and fetches the remaining fields through the Pricing, Ratings, Amenities, and Cancellation interfaces. It joins the projections by hotel ID and filters the assembled results. The request parser validates the public DTOs and converts them to internal search criteria. The response builder maps internal hotels to public results and constructs the search envelope.

The application-wide Jackson settings are unchanged. The search request uses a dedicated copy of the existing HTTP mapper that rejects unknown properties, numeric enum ordinals, and number or boolean coercion to strings. Its decimal and trailing-token handling come from the existing mapper. The response DTOs explicitly include empty arrays and null hotel attributes.

The service interfaces provide substitution points for future deterministic failures. The planned response contracts use the same search orchestration and catalog. See [RESEARCH_SPEC.md](RESEARCH_SPEC.md) for the research objective and milestone boundaries.
