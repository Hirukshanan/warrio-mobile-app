const { randomUUID } = require("node:crypto");
const { initializeApp } = require("firebase-admin/app");
const { FieldValue, getFirestore, Timestamp } = require("firebase-admin/firestore");
const { HttpsError, onCall } = require("firebase-functions/v2/https");
const { verifyWarranty } = require("./verify-warranty");

initializeApp();

function authenticatedUid(request) {
  const retailerId = request.auth?.uid;
  if (!retailerId) {
    throw new HttpsError("unauthenticated", "Sign in to manage warranties.");
  }
  return retailerId;
}

exports.getRetailerAccess = onCall(async (request) => {
  const role = await getFirestore().collection("retailers").doc(authenticatedUid(request)).get();
  return { active: role.get("active") === true };
});

exports.reviewWarrantyProduct = onCall((request) => warrantyTransaction(request, "review"));
exports.issueWarranty = onCall((request) => warrantyTransaction(request, "issue"));
exports.verifyWarranty = onCall((request) =>
  verifyWarranty(getFirestore(), authenticatedUid(request), request.data?.warrantyId));

async function warrantyTransaction(request, action) {
  const retailerId = authenticatedUid(request);
  const { customerId, productId } = request.data ?? {};
  if (!isDocumentId(customerId) || !isDocumentId(productId)) {
    throw new HttpsError("invalid-argument", "A customer ID and product ID are required.");
  }
  if (retailerId === customerId) {
    throw new HttpsError("permission-denied", "Retailers cannot issue warranties to themselves.");
  }

  const db = getFirestore();
  const retailer = db.collection("retailers").doc(retailerId);
  const customer = db.collection("users").doc(customerId);
  const grant = customer.collection("warrantyIssuanceGrants").doc(productId);
  const product = customer.collection("products").doc(productId);
  const warranty = customer.collection("warranties").doc(productId);

  return db.runTransaction(async (transaction) => {
    const [retailerRecord, grantRecord] = await transaction.getAll(retailer, grant);
    if (retailerRecord.get("active") !== true || grantRecord.get("retailerId") !== retailerId) {
      throw new HttpsError("permission-denied", "You are not authorized to issue this warranty.");
    }

    const existing = await transaction.get(warranty);
    if (existing.exists) {
      const existingId = existing.get("warrantyId");
      if (existing.get("retailerId") === retailerId && typeof existingId === "string" && existingId.trim()) {
        return { warrantyId: existingId };
      }
      throw new HttpsError("already-exists", "This product already has a warranty.");
    }

    const productRecord = await transaction.get(product);
    const reviewedVersion = grantRecord.get("productUpdatedAt");
    if (!productRecord.exists || !(reviewedVersion instanceof Timestamp) ||
        !reviewedVersion.isEqual(productRecord.updateTime)) {
      throw new HttpsError("failed-precondition", "The product needs to be reviewed again before issuing a warranty.");
    }

    // Bind the app's confirmation to the displayed version, even after a new grant.
    const version = `${reviewedVersion.seconds}:${reviewedVersion.nanoseconds}`;
    if (action === "review") {
      const { name, brand, modelNumber, serialNumber, purchaseDate, warrantyMonths } = productRecord.data();
      if (![name, brand, purchaseDate].every(field => typeof field === "string" && field.trim()) ||
          !Number.isInteger(warrantyMonths) || warrantyMonths < 1 || warrantyMonths > 120) {
        throw new HttpsError("failed-precondition", "Incomplete product details.");
      }
      return {
        version, name, brand, purchaseDate, warrantyMonths,
        modelNumber: typeof modelNumber === "string" ? modelNumber : "",
        serialNumber: typeof serialNumber === "string" ? serialNumber : "",
      };
    }
    if (request.data.version !== undefined && request.data.version !== version) {
      throw new HttpsError("failed-precondition", "Review the changed product before issuing.");
    }
    const warrantyId = randomUUID();
    transaction.create(warranty, { warrantyId, retailerId, verifiedAt: FieldValue.serverTimestamp() });
    return { warrantyId };
  });
}

function isDocumentId(value) {
  return typeof value === "string" && value === value.trim() && value.length > 0 &&
    Buffer.byteLength(value, "utf8") <= 1500 && !value.includes("/") &&
    value !== "." && value !== ".." && !/^__.*__$/.test(value);
}
