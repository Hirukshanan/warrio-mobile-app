const assert = require("node:assert/strict");
const { randomBytes } = require("node:crypto");
const { spawnSync } = require("node:child_process");
const path = require("node:path");

const projectId = "demo-warranty-issuance";
const target = { customerId: "demo-customer", productId: "demo-washer" };

async function request(url, { token, body, expectedStatus = 200 } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body) headers["Content-Type"] = "application/json";
  const response = await fetch(url, {
    method: body ? "POST" : "GET",
    headers,
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(45_000),
  });
  assert.equal(response.status, expectedStatus, new URL(url).pathname);
  return response.json();
}

async function signIn(email, password) {
  const url = "http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=demo-only";
  const result = await request(url, { body: { email, password, returnSecureToken: true } });
  assert.ok(typeof result.idToken === "string" && result.idToken.length > 0, "Missing emulator ID token");
  return result.idToken;
}

async function call(name, token, data = {}, expectedStatus = 200) {
  const url = `http://127.0.0.1:5001/${projectId}/us-central1/${name}`;
  return request(url, { token, body: { data }, expectedStatus });
}

async function smoke() {
  // emulators:exec supplies these values after it starts the local suite.
  assert.equal(process.env.FIREBASE_AUTH_EMULATOR_HOST, "127.0.0.1:9099",
    "Start the smoke test with firebase emulators:exec and the repository config.");
  assert.equal(process.env.FIRESTORE_EMULATOR_HOST, "127.0.0.1:8080",
    "Start the smoke test with firebase emulators:exec and the repository config.");
  const password = randomBytes(18).toString("hex");
  const seed = spawnSync(process.execPath, [path.join(__dirname, "seed-emulators.js")], {
    env: { ...process.env, WARRIO_FIXTURE_PASSWORD: password },
    stdio: "ignore",
    timeout: 45_000,
  });
  if (seed.status !== 0) throw new Error("Fixture seeding failed. Check the emulator logs and ports.");

  const customer = await signIn("customer@example.test", password);
  const retailer = await signIn("retailer@example.test", password);
  assert.deepEqual((await call("getRetailerAccess", customer)).result, { active: false });
  assert.deepEqual((await call("getRetailerAccess", retailer)).result, { active: true });

  const { result: review } = await call("reviewWarrantyProduct", retailer, target);
  assert.equal(review.name, "Demo Washing Machine");
  assert.ok(review.version, "Expected an unissued product in a fresh emulator session");
  const { result: issued } = await call("issueWarranty", retailer, { ...target, version: review.version });
  assert.match(issued.warrantyId, /^[0-9a-f-]{36}$/);

  const warranty = await request(
    `http://127.0.0.1:8080/v1/projects/${projectId}/databases/(default)/documents/users/${target.customerId}/warranties/${target.productId}`,
    { token: customer },
  );
  assert.equal(warranty.fields.warrantyId.stringValue, issued.warrantyId);
  const lookup = { warrantyId: issued.warrantyId };
  const { result: verified } = await call("verifyWarranty", retailer, lookup);
  assert.equal(verified.warrantyId, issued.warrantyId);
  assert.equal(verified.status, "ACTIVE");
  assert.equal((await call("verifyWarranty", customer, lookup, 403)).error.status, "PERMISSION_DENIED");

  console.log("Warranty smoke test passed: sign-in, retailer access, review, issuance, customer read and verification.");
}

smoke().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
