# Customer experience handoff

Owner: Ilmam. Scope: authentication UI, customer navigation, dashboard, product
wallet, manual registration, product details, document selection, and shared UI
integration. This checklist distinguishes implemented features from device and
cloud verification; it is not a claim that every scenario below has passed.

## Implemented customer flows

| Area | Current behavior | Automated coverage |
| --- | --- | --- |
| Authentication | Email/password login and registration, validation, hidden passwords, sign-out | AuthValidatorTest, FakeAuthRepositoryTest; real Firebase needs device testing |
| Navigation | Home/Wallet navigation, registration, receipt review, product details, claims, documents | WarrioDestinationTest |
| Wallet | Unique product IDs, manual validation, per-account local records and cloud sync | ManualProductValidatorTest, AccountStorageScopeTest, AccountSyncResultTest |
| Account switching | Late sync results rejected after sign-out; server product copy wins | AccountSyncResultTest, AccountRestoreGateTest |
| Product details | Optional-field fallbacks, claims/documents scoped to product, server-issued warranty display and QR entry | ProductDetailsTest, ProductDocumentOwnershipTest, DigitalWarrantyTest, WarrantyQrTest |
| Expiry UI | Wallet, details and dashboard refresh on date changes and app resume | CurrentDayTest, DashboardReminderTest, WarrantyReminderDateTest |
| Documents | PDF/image picker, 10 MB limit, unknown size rejected, background metadata reads, scrollable screen | DocumentAttachmentUiModelTest, ProductDocumentOwnershipTest; picker/layout need device testing |
| Shared flows | Receipt correction before registration and claim submission from details | ReceiptProductDraftTest, WarrantyClaimUiModelTest |

Tests of validators and state do not replace navigation, accessibility, picker,
Firebase or camera checks on a device.

Product selection and attached-document metadata are held by an activity-scoped
`CustomerSessionViewModel`. They survive configuration changes such as rotation
and clear on sign-out or account activation. They are not written to disk and
do not survive process death. A file selected in the picker but not yet attached
may still need to be selected again after rotation.

## Final device acceptance checklist

Record commit, device/API, test date and pass/fail evidence. Use synthetic products
and dedicated test accounts. Do not put passwords or private Firebase config in
the evidence. Keep pending items unchecked until they are actually exercised.

- [ ] Empty login and malformed email show errors; passwords start hidden.
      Invalid Firebase credentials stay on sign-in. Valid credentials open Home;
      Back does not return to authentication.
- [ ] Registration rejects missing name, passwords shorter than eight characters
      and mismatches; valid registration opens Home.
- [ ] Home/Wallet navigation works with empty and populated wallets. Repeated
      navigation and Back do not accumulate duplicate destinations.
- [ ] Manual registration rejects missing fields, invalid dates and warranty
      durations outside 1–120 months. Valid registration adds one Customer added
      product with matching details; optional values show Not provided.
- [ ] Receipt selection and correction open the review form; corrected fields
      are used when saving, and the customer cannot self-verify a warranty.
- [ ] Add two products with identical fields. Attach a small PDF/image to only
      one and confirm the other has no attachment. Cancel the picker and try an
      oversized file; neither adds a document. Where available, use a provider
      with unknown size or a read failure and confirm a clear error.
- [ ] On a small display, landscape orientation and large font size, scroll the
      document screen to reach Attach to product and its session-only notice.
- [ ] Open product details and rotate portrait → landscape → portrait: the same
      product remains available. Attach a document and repeat; it remains on
      that product only. Repeat rotation on Add document before choosing a file
      and confirm the target product is retained.
- [ ] Submit a claim and verify it appears only on that product. Exactly 1,000
      description characters are accepted; 1,000 followed by a space and more
      text shows a length error without silently truncating the input.
- [ ] With a test product expiring today, keep Home open across local midnight:
      its reminder disappears and the 30-day count refreshes. Repeat in Wallet
      and Product Details: expires today becomes expired. Repeat after
      backgrounding the app across the date boundary and resuming. Use an
      isolated emulator if changing device time; restore automatic time afterward.
- [ ] Restart while signed in: products and claims remain. Sign out during sync:
      old-account records do not reappear. Sign in as another account and confirm
      separation. Verify cloud records against the matching Firebase UID.
- [ ] Open an authorized retailer-issued product: server details and Retailer
      verified appear, QR is available. Without connectivity, show unavailable
      status rather than inventing verification. Coordinate this fixture with
      Hirukshanan.

Earlier user screenshots demonstrated wallet/detail navigation and the expired
and expires-today labels. They do not prove the midnight transition, current
dashboard behavior or the full checklist on this branch.
Later screenshots confirmed landscape document scrolling, selection of a 98 KB
PNG and its display after attachment. They also exposed product-selection loss
on rotation, addressed by the retained session state above. Cross-product
separation was subsequently confirmed by user screenshots: Charger retained
`details-login-current.png` (102.5 KB) across landscape/portrait rotation while
Earbuds had no attachments in either orientation. Charger details also remained
available throughout the rotation sequence after the emulator cold boot.

## Remaining shared dependencies

- **Thilini — cloud documents:** attachments currently last only for the current
  app session. No upload, durable download or cross-device document access is
  implemented. The picker explicitly states this. Integrate the storage
  repository and its failure/progress states when the contract is available.
- **Thilini — claims/service history:** current claims are locally stored and
  synchronized as SUBMITTED. They are not sent to a retailer or service provider;
  status processing and service history remain outside this customer UI handoff.
- **Hirukshanan — warranty backend:** live retailer issuance/verification requires
  deployed functions, rules, indexes and authorized test fixtures. Local code
  tests alone do not prove the live deployment.
- **Team — release:** complete the device checklist, verify cloud persistence,
  choose demo data and package the reviewed build. A debug APK is not a signed
  production release.

Ilmam's implemented UI can be handed over for review, but full project completion
depends on these integration and acceptance items.

## Reproduce automated checks

Validation for `feature/ilmam-customer-handoff`, based on main `982205d`:
109 unit tests passed with no failures or skips; lint completed with 0 errors
and 21 warnings in unchanged files; the debug APK built successfully. The updated
APK was installed on the Pixel 10 Pro XL API 37 emulator. After recovery from an
Android System UI hang, the user confirmed product-details and attached-document
retention through portrait/landscape rotation and cross-product separation.
The dashboard resume check also passed: with the emulator date set to December
21, 2026, Charger's December 21, 2025 purchase plus 12 months contributed one
upcoming expiry. Restoring automatic time to December 23 and resuming Home
changed that count to zero. Automatic time was restored and verified enabled.
A live midnight transition was not exercised; the regression tests cover date
advancement and observable state invalidation. Other unchecked acceptance items
remain pending and are not implied by these results.
Tests cover reminder boundaries/date refresh and retained customer-session state,
including account-change and sign-out cleanup.

From the repository root on Windows:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Reports: `app/build/reports/tests/testDebugUnitTest/index.html` and
`app/build/reports/lint-results-debug.html`. Debug APK:
`app/build/outputs/apk/debug/app-debug.apk`.
