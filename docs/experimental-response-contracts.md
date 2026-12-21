# Experimental hotel search response contracts

Milestone 4.1 defines the response models for Contracts A, B, and C. `POST /hotels/search` serves Contract A today. Contract B and C examples describe planned responses. The formal schemas are in the [OpenAPI specification](openapi.yaml).

Every contract uses the same search status, hotel attributes, and ordering. Each adds information to the previous contract. Unavailable attributes appear as JSON `null`. Observed `false` and zero values retain their usual representation, and empty collections appear as `[]`.

All three examples use `nightlyPrice EQ 119`, `guestRating GTE 4`, and `freeWifi EQ true`, in that order. Ratings is unavailable for the returned Boston hotel.

## Contract A

The current response includes a generic degradation warning.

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

Each dependency warning adds details to the generic warning. Hotel attributes and the response envelope follow Contract A.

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
| `affectedHotelIds` | An array containing the affected hotel IDs that appear in the response. If filtering removes all affected hotels, the warning still appears with an empty array. |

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

`constraintIndex` is the zero-based position of the constraint in the original request. Here, index `1` refers to `guestRating GTE 4`. Repeated constraints have separate indices. The array appears on each returned hotel, including healthy searches, and contains `[]` for city-only requests. Returned hotels have only `SATISFIED` and `UNVERIFIED` states because filtering excludes hotels with violations.

## Cross-contract equivalence

- Removing `service`, `affectedFields`, and `affectedHotelIds` from Contract B warnings and consolidating identical generic warnings yields Contract A.
- Removing `constraintVerifications` from each Contract C hotel yields Contract B, preserving hotel and warning order and content.
