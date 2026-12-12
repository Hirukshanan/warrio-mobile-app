# Retailer warranty issuance

`issueWarranty` is a Firebase callable function. An authorized retailer passes
`customerId` and `productId` and receives a `warrantyId`. Use the `firestore.rules`
file in the repository root with this function.

## Authorization

An administrator using trusted Firebase tools prepares both records after
confirming the retailer and reviewing the product:

| Document path | Required fields |
| --- | --- |
| `retailers/{retailerUid}` | `active` set to `true` |
| `users/{customerId}/warrantyIssuanceGrants/{productId}` | `retailerId` set to the retailer UID and `productUpdatedAt` set to the reviewed product snapshot's Firestore `updateTime` |

Set `active` to `false` to disable a retailer, or remove the individual grant to
withdraw permission for that product. Review any changes to the product before
updating the grant. Retailers cannot issue warranties for their own accounts.

The function checks the role, grant, and product version in a Firestore transaction.
It writes `warrantyId`, `retailerId`, and a server-generated `verifiedAt` timestamp
at `users/{customerId}/warranties/{productId}`. Retries by the assigned retailer
return the existing ID. Only the customer can read that warranty from the client.
Firestore allows the app to sync identical data for an issued product and prevents
client edits or deletes that would change what the warranty covers.

## Local verification

Use Node.js 24.12 or later in the Node 24 release line and install the function
dependencies with `npm --prefix functions ci`. With the Firebase CLI and JDK 21
installed, run from the repository root:

```sh
firebase emulators:exec --only firestore --project demo-warranty-issuance "npm --prefix functions test"
```

Tests use synthetic accounts and a local Firestore emulator. The handler tests
pass synthetic authenticated requests to the callable handler.
