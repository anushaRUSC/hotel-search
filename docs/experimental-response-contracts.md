# Experimental hotel search response contracts

Milestone 4.3 serves Contracts A, B, and C through `POST /hotels/search`. Send one uppercase `A`, `B`, or `C` in the optional `X-Experiment-Contract` header. Omit it for A. Blank, unsupported, or multiple values return HTTP 400. The scenario and attempt header pair remains optional regardless of which contract you select. For request examples and schemas, see the [README](../README.md#experimental-response-contracts) and the [OpenAPI specification](openapi.yaml).

Every contract uses the same search status, hotel attributes, and ordering. Each adds information to the previous contract. Unavailable attributes appear as JSON `null`. Observed `false` and zero values retain their usual representation, and empty collections appear as `[]`.

All three examples use `nightlyPrice EQ 119`, `guestRating GTE 4`, and `freeWifi EQ true`, in that order. On attempt 1 of `RATINGS_PARTIAL_TEMPORARY`, Ratings is unavailable for `boston-01` and `boston-03`. The latter is filtered out by price, so only `boston-01` appears in the response and the warning.

## Contract A

The default response includes a generic degradation warning.

```json
{
  "status": "PARTIAL_SUCCESS",
  "hotels": [
    {
      "id": "boston-01",
      "name": "Lantern Quay Inn",
      "city": "Boston",
      "nightlyPrice": 119,
      "guestRating": null,
      "freeWifi": true,
      "parking": true,
      "breakfast": false,
      "freeCancellation": false
    }
  ],
  "warnings": [
    {
      "code": "DEPENDENCY_FAILURE",
      "message": "Some hotel information could not be retrieved."
    }
  ]
}
```

## Contract B

The builder emits one warning per failed dependency in execution order. A dependency contributes a warning only when its execution outcome is `PARTIAL_FAILURE` or `FAILURE`. Hotel attributes and the response envelope follow Contract A.

```json
{
  "status": "PARTIAL_SUCCESS",
  "hotels": [
    {
      "id": "boston-01",
      "name": "Lantern Quay Inn",
      "city": "Boston",
      "nightlyPrice": 119,
      "guestRating": null,
      "freeWifi": true,
      "parking": true,
      "breakfast": false,
      "freeCancellation": false
    }
  ],
  "warnings": [
    {
      "code": "DEPENDENCY_FAILURE",
      "message": "Some hotel information could not be retrieved.",
      "service": "RATINGS",
      "affectedFields": ["guestRating"],
      "affectedHotelIds": ["boston-01"]
    }
  ]
}
```

| Warning field | Meaning |
| --- | --- |
| `code` | The generic warning code used by Contract A. |
| `message` | The generic warning message used by Contract A. |
| `service` | The dependency that experienced the failure. |
| `affectedFields` | An array of exact public hotel field names, such as `guestRating` or `nightlyPrice`. |
| `affectedHotelIds` | The intersection of the dependency's unavailable hotel IDs and the returned hotel IDs, in returned-hotel order. If filtering removes all affected hotels, the warning still appears with an empty array. |

| Service | `affectedFields` in response order |
| --- | --- |
| `INVENTORY` | `id`, `name`, `city` |
| `PRICING` | `nightlyPrice` |
| `RATINGS` | `guestRating` |
| `AMENITIES` | `freeWifi`, `parking`, `breakfast` |
| `CANCELLATION` | `freeCancellation` |

## Contract C

Contract C uses Contract B warnings and adds `constraintVerifications` to each flat hotel result.

```json
{
  "status": "PARTIAL_SUCCESS",
  "hotels": [
    {
      "id": "boston-01",
      "name": "Lantern Quay Inn",
      "city": "Boston",
      "nightlyPrice": 119,
      "guestRating": null,
      "freeWifi": true,
      "parking": true,
      "breakfast": false,
      "freeCancellation": false,
      "constraintVerifications": [
        {"constraintIndex": 0, "state": "SATISFIED"},
        {"constraintIndex": 1, "state": "UNVERIFIED"},
        {"constraintIndex": 2, "state": "SATISFIED"}
      ]
    }
  ],
  "warnings": [
    {
      "code": "DEPENDENCY_FAILURE",
      "message": "Some hotel information could not be retrieved.",
      "service": "RATINGS",
      "affectedFields": ["guestRating"],
      "affectedHotelIds": ["boston-01"]
    }
  ]
}
```

`constraintIndex` is the zero-based position of the constraint in the original request. Here, index `1` refers to `guestRating GTE 4`. The builder copies each stored verification state in request order, so repeated constraints have separate indices. The array appears on each returned hotel, including healthy searches, and contains `[]` for city-only requests. Returned hotels have only `SATISFIED` and `UNVERIFIED` states because filtering excludes hotels with violations.

## Cross-contract equivalence

- Removing `service`, `affectedFields`, and `affectedHotelIds` from Contract B warnings and consolidating identical generic warnings yields Contract A.
- Removing `constraintVerifications` from each Contract C hotel yields Contract B, preserving hotel and warning order and content.

Response-builder tests check both projections using JSON built from the same internal result. HTTP integration tests also send the same search and failure configuration under each contract and compare the resulting JSON. Search status is determined from the actual dependency outcomes for every contract.
