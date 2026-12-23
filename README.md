# Warrio Mobile App

Warrio is an Android application for managing products, receipts, warranties,
claims, repairs, and after-sales service records.

## Current foundation

- Kotlin and Jetpack Compose
- Material 3
- Navigation Compose
- Minimum Android version: API 24
- Compile SDK: API 37

The current UI includes login and registration forms, validation, a customer
dashboard, bottom navigation, and a product wallet. Email/password authentication
uses Firebase Authentication. Products and claims are cached on the device per
account and synchronized with that account's Cloud Firestore records.

Manual product registration validates required product and warranty details.
The wallet displays these items as **Customer added**. Product details are stored
locally for offline access and synchronized to the signed-in Firebase account.
On the first Firebase sign-in, products and claims saved by the earlier local
fake sign-in are imported when the email address matches; the old local copy is
kept as a recovery copy.

Wallet product cards open a product-details screen that shows product,
purchase, warranty, and verification information. Optional model and serial
values are handled explicitly when customers do not provide them.

Customers can also start a warranty claim from product details, describe the
problem, and see a stored `SUBMITTED` claim on that product. Claims are saved
locally and synchronized to the signed-in Firebase account; they are not sent to
a retailer or service provider.

## Firebase setup

1. Register Android app ID `com.warrio.app` in the group's Firebase project.
2. Enable **Email/Password** under Firebase Authentication sign-in providers.
3. Create a Cloud Firestore database and apply the versioned [Firestore rules](firestore.rules).
   See [warranty issuance](functions/README.md) for the retailer backend.
4. Download the app's `google-services.json` into `app/google-services.json`.
   This file is ignored by Git and must be shared with each developer through
   the group's approved private channel.
5. Sync Gradle and run the app. Without this file the normal debug and release
   builds leave Firebase sign-in and cloud synchronization unavailable.

The client stores data at `users/{Firebase UID}/products/{productId}` and
`users/{Firebase UID}/claims/{claimId}`. The versioned rules enforce account
separation and protect the product details of issued warranties.

Product Details looks up a retailer-issued digital warranty at
`users/{Firebase UID}/warranties/{productId}`. The record has a
nonblank `warrantyId`, a nonblank `retailerId`, and `verifiedAt` as a Firestore
timestamp. The app shows **Retailer verified** with the corresponding product
details after reading both records from the server. Wallet sync preserves local
products that have yet to upload and uses the server copy for existing products.
Release the updated Android sync, warranty display, issuer, and versioned rules
as one rollout. Update customer clients to the new sync behavior before enabling
issuance, and apply `firestore.rules` before making issued records available to
the app. Older clients can fail to sync when their device copy differs from an
issued product. See [warranty issuance](functions/README.md) for local testing.

## Local Firebase build

For Android Emulator development, select the **emulatorDebug** build variant
in Android Studio. It installs **Warrio (Local)** as `com.warrio.app.emulator`
with separate account data and does not need the team's `google-services.json`.
Use synthetic data only.

Install the [Functions prerequisites](functions/README.md#local-verification).
The local setup was tested with Firebase CLI 15.0.0 and JDK 21.
Start the suite from the repository root:

```sh
firebase emulators:start --only auth,firestore,functions --project demo-warranty-issuance
```

Run the app on an Android Virtual Device, or install it from another terminal
with `./gradlew :app:installEmulatorDebug` (`.\gradlew.bat :app:installEmulatorDebug`
on Windows). The emulator reaches the host at `10.0.2.2` on ports 9099 (Auth),
8080 (Firestore) and 5001 (Functions). Keep these ports in sync with
`firebase.json`. This variant has no cloud fallback. Use the regular **debug**
variant for a physical phone or the team project.

To add a synthetic customer, retailer, product and issuance assignment, run this
in a second PowerShell terminal with the emulators running:

```powershell
$env:WARRIO_FIXTURE_PASSWORD = Read-Host "Choose a test-only password" -MaskInput
npm --prefix functions run seed:emulators
Remove-Item Env:WARRIO_FIXTURE_PASSWORD
```

Sign in as `customer@example.test` to see the demo washer in the wallet. Sign in
as `retailer@example.test` with the same test password and enter customer UID
`demo-customer` and product ID `demo-washer` in the retailer dashboard. Review
and issue the warranty through the app. Rerunning the script updates the fixture
passwords and restores the retailer role and assignment while preserving the
product and any issued warranty.

### Repeatable warranty smoke test

Run this from the repository root with the emulator ports free:

```sh
firebase emulators:exec --only auth,firestore,functions --project demo-warranty-issuance "npm --prefix functions run smoke:emulators"
```

Each run starts a fresh emulator session and generates a temporary sign-in
password. The test checks both accounts, retailer access, review and issuance,
the customer's Firestore warranty read, authorized verification and customer
denial. It exercises the Firebase APIs. To check camera and UI behaviour, use
the local Android build to issue a warranty, open **Show QR code** as the
customer, then scan it from the retailer dashboard and compare the warranty ID.

## Warranty QR codes

In **Product details → Digital warranty**, select **Show QR code** on a
retailer-verified product. The app generates the code locally using the UUID
issued by the warranty function. The payload is `warrio:warranty:v1:<uuid>`.
It contains no customer, retailer or product details. The code identifies the
warranty only. In **Retailer dashboard → Scan warranty QR code**, opening
the scanner and reading a valid code starts an authorized server lookup.
Only a successful response shows active or expired coverage and product details.
**Retry verification** repeats a failed network request without scanning again.
**Scan another code** clears the previous result, even if the new scan is cancelled.
See [verification access and index setup](functions/README.md#verify-a-scanned-warranty).

## Receipt text extraction

Open the wallet, choose **Scan receipt**, select one image, then tap
**Extract text**. The bundled Latin-script ML Kit recognizer displays selectable
editable raw text for review, with processing, success, no-text-found, failure,
and retry states. Customers can correct, replace, or clear the receipt text;
an empty or failed extraction also allows manual text entry. Re-extraction
replaces any edits, as stated next to the editor. **Review product details**
uses the edited text to suggest fields in the existing registration form.
Review or correct the suggestions, fill in missing fields, then tap **Add to
wallet** to save the reviewed product to the customer's wallet.
Changing the image clears the previous result; cancelling the picker preserves
it. Leaving the screen cancels its UI work. Extraction results are temporary
and reset on screen recreation; the selected image URI is restored on rotation.

Image loading and recognition wait off the UI thread. The display preview is
sampled to a longest edge of at most 1600 pixels; OCR uses a separate input capped
at 2400 pixels to retain more text detail. Photo orientation is applied before
recognition. Receipt contents are not logged or sent to a project backend.
Prefill uses clearly labelled values such as `Product:`, `Brand:`,
`Purchase date:` (ISO format), and `Warranty: 12 months`. Ambiguous or
unusable values are left blank. Receipt images and extracted text are not
uploaded; product records sync as text fields to the signed-in Firebase account.

Manual checks on a device:

1. Select a readable Latin-script receipt and extract text; compare it to the photo,
   then correct and clear text in the editor.
2. Select a photo without text and confirm the empty-result message and manual editor.
3. Cancel the picker after editing and confirm the image and corrected text remain.
4. Select another image while processing; confirm no old result appears for it.
5. Try a large or rotated photo and an unreadable image; verify retry/reselection.
6. Return to the wallet, register a product, and tap its card to verify details
   navigation; confirm Scan receipt is still available in the populated wallet.
7. Correct the receipt text, open the review form, and go back to confirm the
   text is still there. Open the form again, finish the required fields, and tap
   **Add to wallet**. Open the new product and verify the reviewed values.

`ReceiptOcrStateTest` uses synthetic recognition responses to cover loading,
success, empty text, editable results, failure/retry, duplicate suppression, and
cancellation. These unit tests do not validate the native model's OCR accuracy;
the device checks above are still required.

## Local setup

For customer-feature ownership, remaining integrations and final device checks,
see the [customer experience handoff](docs/customer-handoff.md).

1. Install Android Studio and Android SDK Platform 37.
2. Open this repository in Android Studio.
3. Allow Gradle sync to complete.
4. Run the `app` configuration on an emulator or Android device.

Command-line verification on Windows:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

Do not commit `local.properties`, `google-services.json`, Firebase credentials,
signing keys, or other machine-specific and sensitive files.

## CI and debug delivery

`.github/workflows/android-ci.yml` runs on pushes to `main`, pull requests, and
manual dispatches. Feature-branch pushes do not trigger a separate run, avoiding
duplicate builds when a pull request is open. It uses Ubuntu 24.04, Temurin
JDK 21, the checked-in Gradle wrapper, Android SDK Platform 37, and Build Tools
36.0.0. It runs, in order:

1. `:app:testDebugUnitTest`
2. `:app:lintDebug`
3. `:app:assembleDebug`

The pipeline caches Gradle dependencies, cancels superseded runs, and uses a
2 GiB daemon heap. The local untracked `gradle/gradle-daemon-jvm.properties`
is not needed by CI; JDK 21 is selected by the workflow. App Java source and
target compatibility remain at 17.

After the workflow is committed and pushed, open **Actions → Android CI → a run**.
Download `warrio-debug-<commit SHA>` under **Artifacts** for the debug APK.
Test and lint reports are retained for seven days, including reports from failed
runs when available. APK delivery happens only after all verification steps pass.
Manual runs require the workflow to exist on the repository's default branch.

This delivers a debug APK for testing. It does not publish to Google Play or
Firebase App Distribution. Production delivery requires a chosen destination,
release signing, and appropriate repository secrets/environment protection.
Debug builds use the runner's temporary debug signing key, so APKs from different
runs may require uninstalling the previous build before installation.

The workflow needs no project secrets and grants only `contents: read`.
Uploads contain only the APK and explicit test/lint reports; build scans, session
traces, source archives, signing keys, and local configuration are not uploaded.
GitHub-hosted runs process the code already pushed to GitHub. Keep credentials
and private receipt fixtures out of the repository and generated reports.

Action pins were verified against their public tags on 2026-11-16:

| Action documentation and version | Pinned commit |
| --- | --- |
| [actions/checkout v4.2.2](https://github.com/actions/checkout/tree/v4.2.2) | `11bd71901bbe5b1630ceea73d27597364c9af683` |
| [actions/setup-java v4.7.1](https://github.com/actions/setup-java/tree/v4.7.1) | `c5195efecf7bdfc987ee8bae7a71cb8b11521c00` |
| [actions/upload-artifact v4.6.2](https://github.com/actions/upload-artifact/tree/v4.6.2) | `ea165f8d65b6e75b540449e92b4886f43607fa02` |
