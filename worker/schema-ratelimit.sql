CREATE TABLE IF NOT EXISTS premium_rate_limits (
  firebase_uid TEXT PRIMARY KEY,
  failures INTEGER NOT NULL,
  locked_until INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
