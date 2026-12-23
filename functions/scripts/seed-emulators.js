const { initializeApp, deleteApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");

const projectId = "demo-warranty-issuance";
const customer = {
  uid: "demo-customer",
  email: "customer@example.test",
  displayName: "Demo Customer",
};
const retailer = {
  uid: "demo-retailer",
  email: "retailer@example.test",
  displayName: "Demo Retailer",
};
const productId = "demo-washer";

async function ensureAccount(auth, account, password) {
  try {
    await auth.createUser({ ...account, password });
  } catch (error) {
    if (error.code !== "auth/uid-already-exists") throw error;
    const existing = await auth.getUser(account.uid);
    if (existing.email !== account.email) throw new Error("Unexpected fixture account");
    await auth.updateUser(account.uid, { password, disabled: false });
  }
}

async function seed() {
  const password = process.env.WARRIO_FIXTURE_PASSWORD;
  if (!password || password.length < 8) {
    console.error("Set WARRIO_FIXTURE_PASSWORD to a test-only password of at least 8 characters.");
    process.exitCode = 1;
    return;
  }

  // Pin both SDKs to the loopback emulators, even if the shell has other Firebase settings.
  process.env.FIREBASE_AUTH_EMULATOR_HOST = "127.0.0.1:9099";
  process.env.FIRESTORE_EMULATOR_HOST = "127.0.0.1:8080";
  const app = initializeApp({ projectId });
  const db = getFirestore(app);
  try {
    const auth = getAuth(app);
    await ensureAccount(auth, customer, password);
    await ensureAccount(auth, retailer, password);

    const owner = db.collection("users").doc(customer.uid);
    const product = owner.collection("products").doc(productId);
    const grant = owner.collection("warrantyIssuanceGrants").doc(productId);
    const role = db.collection("retailers").doc(retailer.uid);

    await db.runTransaction(async (transaction) => {
      if (!(await transaction.get(product)).exists) {
        transaction.create(product, {
          name: "Demo Washing Machine",
          brand: "Example Appliances",
          modelNumber: "DEMO-01",
          serialNumber: "",
          purchaseDate: new Date().toISOString().slice(0, 10),
          warrantyMonths: 24,
        });
      }
    });
    // Read after the product commit so the assignment carries its actual update time.
    await db.runTransaction(async (transaction) => {
      const snapshot = await transaction.get(product);
      if (!snapshot.exists) throw new Error("Fixture product was removed during seeding");
      transaction.set(role, { active: true }, { merge: true });
      transaction.set(grant, { retailerId: retailer.uid, productUpdatedAt: snapshot.updateTime });
    });
    console.log("Local fixtures ready");
    console.log(`Customer sign-in: ${customer.email} (UID ${customer.uid})`);
    console.log(`Retailer sign-in: ${retailer.email}`);
    console.log(`Assigned product ID: ${productId}`);
  } finally {
    await deleteApp(app);
  }
}

seed().catch((error) => {
  const code = error.code;
  const suffix = typeof code === "number" ||
    (typeof code === "string" && /^auth\/[a-z-]+$/.test(code)) ? ` (${code})` : "";
  console.error(`Could not seed local fixtures${suffix}. Check the Auth and Firestore emulators and rerun.`);
  process.exitCode = 1;
});
