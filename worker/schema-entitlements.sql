CREATE TABLE IF NOT EXISTS premium_entitlements (
  firebase_uid TEXT PRIMARY KEY,
  premium_until INTEGER NOT NULL
);
