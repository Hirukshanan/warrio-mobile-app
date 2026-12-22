const assert = require("node:assert/strict");
const { test } = require("node:test");
const { coverage } = require("../verify-warranty");

test("coverage includes the entire expiry date in Sri Lanka and clamps short months", () => {
  assert.deepEqual(coverage("2024-01-31", 1, new Date("2024-02-29T18:29:59Z")),
    { expiryDate: "2024-02-29", status: "ACTIVE" });
  assert.deepEqual(coverage("2024-01-31", 1, new Date("2024-02-29T18:30:00Z")),
    { expiryDate: "2024-02-29", status: "EXPIRED" });
  assert.deepEqual(coverage("2025-12-31", 120, new Date("2026-01-01T00:00:00Z")),
    { expiryDate: "2035-12-31", status: "ACTIVE" });
});

test("coverage rejects impossible, future or malformed purchase dates and invalid terms", () => {
  const now = new Date("2026-04-01T00:00:00Z");
  for (const date of ["2025-02-29", "2026-04-02", "2026-13-01", "2026-1-1", null]) {
    assert.equal(coverage(date, 12, now), null);
  }
  for (const months of [0, -1, 121, 1.5, "12", null]) {
    assert.equal(coverage("2026-01-01", months, now), null);
  }
});
