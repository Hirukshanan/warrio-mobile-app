const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { after, before, test } = require("node:test");
const { assertFails, initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const { setLogLevel } = require("firebase/firestore");
const { getFirestore, Timestamp } = require("firebase-admin/firestore");

const projectId = "demo-warranty-issuance";
const emulator = /^127\.0\.0\.1:(\d+)$/.exec(process.env.FIRESTORE_EMULATOR_HOST ?? "");
assert.ok(emulator, "Run tests against a local Firestore emulator on 127.0.0.1.");
process.env.GCLOUD_PROJECT = projectId;
process.env.GOOGLE_CLOUD_PROJECT = projectId;
process.env.FIREBASE_CONFIG = JSON.stringify({ projectId });

const { getRetailerAccess, reviewWarrantyProduct, issueWarranty, verifyWarranty } = require("../index");
const db = getFirestore();
const customerId = "customer-a";
const retailerId = "retailer-a";
const otherRetailerId = "retailer-b";
const customer = db.collection("users").doc(customerId);
const productData = {
  name: "Sample appliance",
  brand: "Sample brand",
  modelNumber: "TEST-1",
  serialNumber: "",
  purchaseDate: "2026-01-01",
  warrantyMonths: 12,
};
let rules;

before(async () => {
  setLogLevel("silent");
  rules = await initializeTestEnvironment({
    projectId,
    firestore: {
      host: "127.0.0.1",
      port: Number(emulator[1]),
      rules: readFileSync(join(__dirname, "../../firestore.rules"), "utf8"),
    },
  });
  await rules.clearFirestore();
  await Promise.all([
    db.collection("retailers").doc(retailerId).set({ active: true }),
    db.collection("retailers").doc(otherRetailerId).set({ active: true }),
    db.collection("retailers").doc("inactive-retailer").set({ active: false }),
  ]);
});

after(async () => {
  await rules?.cleanup();
  await db.terminate();
});

async function reviewProduct(productId, assignedRetailer = retailerId) {
  const product = customer.collection("products").doc(productId);
  await product.set(productData);
  const grant = customer.collection("warrantyIssuanceGrants").doc(productId);
  await grant.set({ retailerId: assignedRetailer, productUpdatedAt: (await product.get()).updateTime });
  return { product, grant };
}

function issueAs(uid, productId, extra = {}) {
  return issueWarranty.run({
    auth: uid ? { uid } : undefined,
    data: { customerId, productId, ...extra },
  });
}

function reviewAs(uid, productId) {
  return reviewWarrantyProduct.run({
    auth: uid ? { uid } : undefined,
    data: { customerId, productId },
  });
}

function verifyAs(uid, warrantyId, extra = {}) {
  return verifyWarranty.run({ auth: uid ? { uid } : undefined, data: { warrantyId, ...extra } });
}

test("verification requires authentication, an active retailer and a canonical scanned ID", async () => {
  const id = "12345678-abcd-4abc-8def-123456789abc";
  await assert.rejects(verifyAs(undefined, id), { code: "unauthenticated" });
  for (const value of [null, undefined, 1, [id], id.toUpperCase(), " " + id, id + "\n",
    id.replace("-4abc", "-1abc"), id.replace("-8def", "-7def"), "warrio:warranty:v1:" + id]) {
    await assert.rejects(verifyAs(retailerId, value), { code: "invalid-argument" });
  }
  for (const uid of [customerId, "inactive-retailer", "ordinary-user"]) {
    await assert.rejects(verifyAs(uid, id, { retailerId }), { code: "permission-denied" });
  }
});

test("the issuer can verify an existing warranty using only the ID and receives limited fields", async () => {
  const { product, grant } = await reviewProduct("verify-issued");
  await product.update({ purchaseDate: "2020-02-29", serialNumber: "private", notes: "private" });
  await grant.update({ productUpdatedAt: (await product.get()).updateTime });
  const { warrantyId } = await issueAs(retailerId, product.id);
  const result = await verifyAs(retailerId, warrantyId, {
    customerId: "different", productId: "different", warrantyMonths: 120, status: "ACTIVE",
  });
  assert.deepEqual(result, {
    warrantyId, name: productData.name, brand: productData.brand, purchaseDate: "2020-02-29",
    warrantyMonths: 12, expiryDate: "2021-02-28", status: "EXPIRED",
  });
  assert.deepEqual(await verifyAs(retailerId, warrantyId), result);
});

test("active coverage is returned only while the issuer remains enabled", async () => {
  const issuer = db.collection("retailers").doc("temporary-issuer");
  await issuer.set({ active: true });
  const { product, grant } = await reviewProduct("verify-active", issuer.id);
  const purchaseDate = new Date().toISOString().slice(0, 10);
  await product.update({ purchaseDate });
  await grant.update({ productUpdatedAt: (await product.get()).updateTime });
  const { warrantyId } = await issueAs(issuer.id, product.id);
  assert.equal((await verifyAs(issuer.id, warrantyId)).status, "ACTIVE");
  await issuer.update({ active: false });
  await assert.rejects(verifyAs(issuer.id, warrantyId), { code: "permission-denied" });
});

test("verification hides unknown, other retailers' and revoked warranties alike", async () => {
  const { product, grant } = await reviewProduct("verify-access");
  const { warrantyId } = await issueAs(retailerId, product.id);
  const hidden = { code: "not-found", message: "Warranty unavailable." };
  await assert.rejects(verifyAs(retailerId, "12345678-abcd-4abc-8def-123456789abc"), hidden);
  await assert.rejects(verifyAs(otherRetailerId, warrantyId, { retailerId }), hidden);
  await grant.update({ retailerId: otherRetailerId });
  await assert.rejects(verifyAs(otherRetailerId, warrantyId), hidden);
  await assert.rejects(verifyAs(retailerId, warrantyId), hidden);
  await grant.delete();
  await assert.rejects(verifyAs(retailerId, warrantyId), hidden);
});

test("ambiguous, malformed and orphaned warranty records cannot verify", async () => {
  const { product } = await reviewProduct("verify-records");
  const { warrantyId } = await issueAs(retailerId, product.id);
  const record = customer.collection("warranties").doc(product.id);
  const duplicate = customer.collection("warranties").doc("duplicate");
  await duplicate.set((await record.get()).data());
  await assert.rejects(verifyAs(retailerId, warrantyId), { code: "not-found" });
  await duplicate.delete();
  await product.update({ purchaseDate: "2025-02-29" });
  await assert.rejects(verifyAs(retailerId, warrantyId), { code: "failed-precondition" });
  await product.delete();
  await assert.rejects(verifyAs(retailerId, warrantyId), { code: "not-found" });
  await product.set(productData);
  await record.update({ verifiedAt: "not a timestamp" });
  await assert.rejects(verifyAs(retailerId, warrantyId), { code: "not-found" });
});

test("dashboard access reports only the caller's active role", async () => {
  await assert.rejects(getRetailerAccess.run({}), { code: "unauthenticated" });
  for (const uid of [retailerId, "inactive-retailer", customerId]) {
    const role = await getRetailerAccess.run({ auth: { uid }, data: { retailerId } });
    assert.deepEqual(role, { active: uid === retailerId });
  }
});

test("only the assigned active retailer can preview the reviewed product", async () => {
  const { product, grant } = await reviewProduct("restricted-preview");
  await assert.rejects(reviewAs(undefined, product.id), { code: "unauthenticated" });
  for (const uid of [otherRetailerId, customerId, "ordinary-user"]) {
    await assert.rejects(reviewAs(uid, product.id), { code: "permission-denied" });
  }
  await grant.update({ retailerId: "inactive-retailer" });
  await assert.rejects(reviewAs("inactive-retailer", product.id), { code: "permission-denied" });
  await assertFails(rules.authenticatedContext(retailerId).firestore()
    .doc(product.path).get({ source: "server" }));
});

test("preview returns only warranty fields and issuance checks the displayed version", async () => {
  const { product, grant } = await reviewProduct("versioned-preview");
  await product.update({ unrelated: "private" });
  await grant.update({ productUpdatedAt: (await product.get()).updateTime });
  const { version, ...preview } = await reviewAs(retailerId, product.id);
  assert.deepEqual(preview, productData);
  assert.ok(version);
  assert.equal((await customer.collection("warranties").doc(product.id).get()).exists, false);

  await product.update({ warrantyMonths: 24 });
  await assert.rejects(reviewAs(retailerId, product.id), { code: "failed-precondition" });
  await grant.update({ productUpdatedAt: (await product.get()).updateTime });
  await assert.rejects(issueAs(retailerId, product.id, { version }), { code: "failed-precondition" });
  const updated = await reviewAs(retailerId, product.id);
  assert.equal(updated.warrantyMonths, 24);
  const issued = await issueAs(retailerId, product.id, { version: updated.version });
  assert.deepEqual(await reviewAs(retailerId, product.id), issued);
  await grant.delete();
  await assert.rejects(reviewAs(retailerId, product.id), { code: "permission-denied" });
  await assert.rejects(issueAs(retailerId, product.id, { version: updated.version }),
    { code: "permission-denied" });
});

test("issuance requires a valid authenticated request", async () => {
  await assert.rejects(issueAs(undefined, "product-a"), { code: "unauthenticated" });
  await assert.rejects(issueAs(retailerId, "nested/product"), { code: "invalid-argument" });
  await assert.rejects(issueAs(customerId, "product-a"), { code: "permission-denied" });
});

test("only an active retailer assigned to the exact customer and product can issue", async () => {
  await reviewProduct("assigned-product");
  await reviewProduct("inactive-product", "inactive-retailer");
  await assert.rejects(issueAs("ordinary-user", "assigned-product"), { code: "permission-denied" });
  await assert.rejects(issueAs(otherRetailerId, "assigned-product"), { code: "permission-denied" });
  await assert.rejects(issueAs(retailerId, "unassigned-product"), { code: "permission-denied" });
  await assert.rejects(issueAs("inactive-retailer", "inactive-product"), { code: "permission-denied" });
  await assert.rejects(issueAs(retailerId, "assigned-product", { customerId: "customer-b" }),
    { code: "permission-denied" });
});

test("a changed or deleted product requires another review", async () => {
  const { product: changed } = await reviewProduct("changed-product");
  const { product: deleted } = await reviewProduct("deleted-product");
  await changed.update({ warrantyMonths: 24 });
  await deleted.delete();
  await assert.rejects(issueAs(retailerId, changed.id), { code: "failed-precondition" });
  await assert.rejects(issueAs(retailerId, deleted.id), { code: "failed-precondition" });
});

test("concurrent requests issue one warranty with a server timestamp", { timeout: 60000 }, async () => {
  const productId = "concurrent-product";
  await reviewProduct(productId);
  const [first, second] = await Promise.all([
    issueAs(retailerId, productId, { retailerId: otherRetailerId, verifiedAt: "client value" }),
    issueAs(retailerId, productId),
  ]);
  assert.deepEqual(first, second);
  const record = await customer.collection("warranties").doc(productId).get();
  assert.match(first.warrantyId, /^[a-f0-9-]{36}$/);
  assert.equal(record.get("warrantyId"), first.warrantyId);
  assert.equal(record.get("retailerId"), retailerId);
  assert.ok(record.get("verifiedAt") instanceof Timestamp);
});

test("a new grant cannot overwrite an issued warranty", async () => {
  const productId = "issued-product";
  const { grant } = await reviewProduct(productId);
  const first = await issueAs(retailerId, productId);
  await grant.update({ retailerId: otherRetailerId });
  await assert.rejects(issueAs(otherRetailerId, productId), { code: "already-exists" });
  const stored = await customer.collection("warranties").doc(productId).get();
  assert.equal(stored.get("warrantyId"), first.warrantyId);
});

test("client rules protect warranties, grants, and retailer roles", async () => {
  const productId = "protected-product";
  await reviewProduct(productId);
  const result = await issueAs(retailerId, productId);
  const owner = rules.authenticatedContext(customerId).firestore();
  const retailer = rules.authenticatedContext(retailerId).firestore();
  const signedOut = rules.unauthenticatedContext().firestore();
  const warrantyPath = "users/" + customerId + "/warranties/" + productId;
  const record = await owner.doc(warrantyPath).get({ source: "server" });
  assert.equal(record.get("warrantyId"), result.warrantyId);
  await assertFails(retailer.doc(warrantyPath).get({ source: "server" }));
  await assertFails(signedOut.doc(warrantyPath).get({ source: "server" }));
  await assertFails(owner.doc("users/" + customerId + "/warranties/another-product")
    .set({ warrantyId: "fake-warranty" }));
  await assertFails(owner.doc(warrantyPath).update({ warrantyId: "changed" }));
  await assertFails(retailer.doc(warrantyPath).delete());
  await assertFails(owner.doc("retailers/" + customerId).set({ active: true }));
  await assertFails(owner.doc("users/" + customerId + "/warrantyIssuanceGrants/" + productId)
    .update({ retailerId: customerId }));
});

test("issued products can sync identical data while other customer operations still work", async () => {
  const productId = "sync-product";
  await reviewProduct(productId);
  await issueAs(retailerId, productId);
  const owner = rules.authenticatedContext(customerId).firestore();
  const other = rules.authenticatedContext("customer-b").firestore();
  const issued = owner.doc("users/" + customerId + "/products/" + productId);
  await issued.set(productData);
  await assertFails(issued.update({ warrantyMonths: 24 }));
  await assertFails(issued.delete());

  const unissued = owner.doc("users/" + customerId + "/products/unissued-product");
  await unissued.set(productData);
  await unissued.update({ warrantyMonths: 24 });
  await assertFails(other.doc(unissued.path).get({ source: "server" }));
  await unissued.delete();

  const claim = owner.doc("users/" + customerId + "/claims/synthetic-claim");
  await claim.set({ status: "SUBMITTED" });
  assert.equal((await claim.get({ source: "server" })).get("status"), "SUBMITTED");
  await assertFails(other.doc(claim.path).get({ source: "server" }));
});

test("an issued product keeps its reviewed details when a customer has a stale device copy", async () => {
  const productId = "stale-device-product";
  await reviewProduct(productId);
  const { warrantyId } = await issueAs(retailerId, productId);
  const owner = rules.authenticatedContext(customerId).firestore();
  const customerPath = "users/" + customerId;
  const issued = owner.doc(customerPath + "/products/" + productId);
  const staleProduct = { ...productData, serialNumber: "OLD-SERIAL", warrantyMonths: 24 };
  await assertFails(issued.set(staleProduct));

  const claim = owner.doc(customerPath + "/claims/stale-device-claim");
  const newProduct = owner.doc(customerPath + "/products/new-device-product");
  await claim.set({ productId, status: "SUBMITTED" });
  await newProduct.set(productData);

  const [products, claims, warranty] = await Promise.all([
    owner.collection(customerPath + "/products").get({ source: "server" }),
    owner.collection(customerPath + "/claims").get({ source: "server" }),
    owner.doc(customerPath + "/warranties/" + productId).get({ source: "server" }),
  ]);
  assert.deepEqual(products.docs.find(doc => doc.id === productId).data(), productData);
  assert.ok(products.docs.some(doc => doc.id === newProduct.id));
  assert.equal(claims.docs.find(doc => doc.id === claim.id).get("productId"), productId);
  assert.equal(warranty.get("warrantyId"), warrantyId);
});
