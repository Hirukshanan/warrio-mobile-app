# Retailer warranty issuance and verification

The Android retailer dashboard uses three Firebase callable functions together
with the repository's `firestore.rules`. Configure all three in the same project.

1. `getRetailerAccess` returns only the signed-in user's active retailer flag.
   The customer dashboard shows **Retailer dashboard** for active retailers.
2. Enter the customer UID and product document ID supplied with the assignment.
   **Review product** calls `reviewWarrantyProduct`. It checks authorization and
   returns just the product fields shown on screen and a version string. An
   existing issuance by the same assigned retailer returns its warranty ID.
3. **Issue warranty** calls `issueWarranty` with `customerId`, `productId` and the
   displayed `version`. The server rechecks authorization and rejects a changed
   version even if an administrator refreshed the grant since preview. The
   original two-ID API still checks the grant against the current product.
   After a timeout, look up the product again to recover an existing issuance.

Retailer access requires Firebase sign-in. Local demo accounts have no retailer
permissions. The app cannot create roles or grants or browse customer records.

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

## Verify a scanned warranty

The server exposes a separate callable, `verifyWarranty({ warrantyId })`.
The Android retailer scanner passes only the lowercase UUIDv4 extracted from
the Warrio QR code. A retry checks the same ID against the server again.

The caller must be signed in, active in `retailers`, the original issuer, and
still assigned via the product's issuance grant. Removing or reassigning that
grant also ends verification access. The transaction checks the role, looks up
the unique warranty, and reads the matching grant and product. No backfill of
previously issued warranties is needed.

The response contains `warrantyId`, `name`, `brand`, `purchaseDate`,
`warrantyMonths`, `expiryDate` and `status` (`ACTIVE` or `EXPIRED`).
Coverage includes the expiry date in Asia/Colombo. Adding calendar months
clamps the day to the last day of a shorter month. A copied QR can identify
a record but does not establish ownership or approve a claim.

Missing authentication, malformed IDs and inactive roles return
`unauthenticated`, `invalid-argument` and `permission-denied` respectively.
Unknown, ambiguous and out-of-scope warranties return the same `not-found`
error. Invalid coverage details return `failed-precondition`.

Before enabling the callable, deploy the `warranties.warrantyId` collection
group index from `firestore.indexes.json` and wait until it is ready.
The local emulator tests do not validate production index readiness.

## Local verification

Use Node.js 24.12 or later in the Node 24 release line and install the function
dependencies with `npm --prefix functions ci`. With the Firebase CLI and JDK 21
installed, run from the repository root:

```sh
firebase emulators:exec --only firestore --project demo-warranty-issuance "npm --prefix functions test"
```

Tests use synthetic accounts and a local Firestore emulator. The handler tests
pass synthetic authenticated requests to the callable handler.

For an Android smoke test, use an emulator-connected build with Auth, Firestore
and Functions pointing to the same local demo project. Prepare a synthetic
customer, retailer, product and grant as described above. Check that the customer
has no retailer entry, the retailer cannot preview an unassigned product and the
assigned product can be reviewed and issued. Repeat the lookup and compare the
warranty ID with **Product details** after signing back in as the customer.
