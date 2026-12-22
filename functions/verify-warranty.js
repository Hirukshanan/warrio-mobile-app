const { Timestamp } = require("firebase-admin/firestore");
const { HttpsError } = require("firebase-functions/v2/https");

const issuedId = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const businessDate = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" });

function coverage(purchaseDate, warrantyMonths, now) {
  if (typeof purchaseDate !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(purchaseDate) ||
      !Number.isInteger(warrantyMonths) || warrantyMonths < 1 || warrantyMonths > 120) {
    return null;
  }
  const purchase = new Date(purchaseDate);
  const today = businessDate.format(now);
  if (Number.isNaN(purchase.getTime()) || purchase.toISOString().slice(0, 10) !== purchaseDate ||
      purchaseDate > today) return null;

  // Match the wallet's calendar-month addition and inclusive expiry day.
  const expiry = new Date(purchase);
  expiry.setUTCMonth(purchase.getUTCMonth() + warrantyMonths + 1, 0);
  expiry.setUTCDate(Math.min(purchase.getUTCDate(), expiry.getUTCDate()));
  const expiryDate = expiry.toISOString().slice(0, 10);
  return { expiryDate, status: today > expiryDate ? "EXPIRED" : "ACTIVE" };
}

function unavailable() {
  // Unknown IDs and records outside the caller's assignment look identical.
  return new HttpsError("not-found", "Warranty unavailable.");
}

async function verifyWarranty(db, retailerId, warrantyId) {
  if (typeof warrantyId !== "string" || !issuedId.test(warrantyId)) {
    throw new HttpsError("invalid-argument", "A valid warranty ID is required.");
  }
  return db.runTransaction(async (transaction) => {
    const role = await transaction.get(db.collection("retailers").doc(retailerId));
    if (role.get("active") !== true) {
      throw new HttpsError("permission-denied", "Active retailer access is required.");
    }

    const matches = await transaction.get(
      db.collectionGroup("warranties").where("warrantyId", "==", warrantyId).limit(2),
    );
    if (matches.size !== 1) throw unavailable();
    const [warranty] = matches.docs;
    const customer = warranty.ref.parent.parent;
    const issuedAt = warranty.get("verifiedAt");
    if (!customer || customer.parent.path !== "users" || customer.id === retailerId ||
        warranty.get("retailerId") !== retailerId || !(issuedAt instanceof Timestamp) ||
        issuedAt.toMillis() <= 0 || issuedAt.toMillis() > warranty.readTime.toMillis()) throw unavailable();

    const [grant, product] = await transaction.getAll(
      customer.collection("warrantyIssuanceGrants").doc(warranty.id),
      customer.collection("products").doc(warranty.id),
    );
    if (grant.get("retailerId") !== retailerId || !product.exists) throw unavailable();
    const { name, brand, purchaseDate, warrantyMonths } = product.data();
    const period = coverage(purchaseDate, warrantyMonths, warranty.readTime.toDate());
    if (!period || ![name, brand].every(value => typeof value === "string" && value.trim())) {
      throw new HttpsError("failed-precondition", "Warranty details need review.");
    }
    return { warrantyId, name, brand, purchaseDate, warrantyMonths, ...period };
  });
}

module.exports = { verifyWarranty, coverage };
