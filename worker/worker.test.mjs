// node --test worker/worker.test.mjs   Runs the parts of the Worker that are in this repository against a real SQLite database.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { createVerify, generateKeyPairSync } from "node:crypto";

const file = name => readFileSync(new URL(name, import.meta.url), "utf8");
const { publicKey, privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
const user = { uid: "abc123" };

/** What D1 offers, on node's own SQLite. */
function database() {
  const db = new DatabaseSync(":memory:");
  db.exec(file("schema-ratelimit.sql") + file("schema-entitlements.sql"));
  const prepare = (sql, values = []) => ({
    bind: (...bound) => prepare(sql, bound),
    first: async () => db.prepare(sql).get(...values) ?? null,
    run: async () => db.prepare(sql).run(...values),
  });
  return { prepare: sql => prepare(sql) };
}

function worker(handleRedeem) {
  const json = (body, status = 200) => new Response(JSON.stringify(body), { status });
  const names = "limitedRedeem, signedRedeem, restoreEntitlement, forgetAccount";
  return new Function("json", "handleRedeem", `${file("ratelimit.js")}\n${file("entitlement.js")}\nreturn { ${names} };`)(json, handleRedeem);
}

const environment = () => ({ DB: database(), ENTITLEMENT_KEY: privateKey.export({ type: "pkcs8", format: "der" }).toString("base64") });
const later = Math.floor(Date.now() / 1000) + 86400;
const answer = (body, status) => async () => new Response(JSON.stringify(body), { status });

function read(token) {
  const [payload, signature] = token.split(".").map(part => Buffer.from(part, "base64url"));
  assert.ok(createVerify("SHA256").update(payload).verify(publicKey, signature), "signature");
  return payload.toString().split(":");
}

test("a code gives signed time that comes back on another phone", async () => {
  const env = environment();
  const api = worker(answer({ premiumUntil: later }, 200));
  const redeemed = await (await api.signedRedeem({}, env, user)).json();
  assert.equal(redeemed.premiumUntil, later);
  assert.deepEqual(read(redeemed.entitlement).slice(0, 3), ["sv1", "abc123", String(later)]);

  const restored = await (await api.restoreEntitlement(env, user)).json();
  assert.deepEqual(read(restored.entitlement).slice(0, 3), ["sv1", "abc123", String(later)]);
  assert.equal((await api.restoreEntitlement(env, { uid: "someone-else" })).status, 404);
});

test("an earlier code does not shorten a later one, and time that is over is not restored", async () => {
  const env = environment();
  await worker(answer({ premiumUntil: later }, 200)).signedRedeem({}, env, user);
  const api = worker(answer({ premiumUntil: 1000 }, 200));
  await api.signedRedeem({}, env, user);
  assert.equal((await (await api.restoreEntitlement(env, user)).json()).premiumUntil, later);
  await api.signedRedeem({}, env, { uid: "old" });
  assert.equal((await api.restoreEntitlement(env, { uid: "old" })).status, 404);
});

test("a wrong code is not signed, and the third one locks", async () => {
  const env = environment();
  const api = worker(answer({ error: "Invalid" }, 400));
  assert.equal((await api.signedRedeem({}, env, user)).status, 400);
  assert.equal((await api.signedRedeem({}, env, user)).status, 400);
  assert.equal((await api.signedRedeem({}, env, user)).status, 400);
  const locked = await api.signedRedeem({}, env, user);
  assert.equal(locked.status, 429);
  assert.ok((await locked.json()).retryAfter <= 60);
  assert.equal((await api.restoreEntitlement(env, user)).status, 404);
});

test("a fault of the server does not count as a wrong code", async () => {
  const env = environment();
  const api = worker(answer({ error: "Down" }, 500));
  for (let i = 0; i < 6; i++) assert.equal((await api.signedRedeem({}, env, user)).status, 500);
});

test("deleting the account leaves nothing behind", async () => {
  const env = environment();
  await worker(answer({ error: "Invalid" }, 400)).signedRedeem({}, env, user);
  const api = worker(answer({ premiumUntil: later }, 200));
  await api.signedRedeem({}, env, user);
  assert.equal((await api.forgetAccount(env, user)).status, 200);
  for (const table of ["premium_entitlements", "premium_rate_limits"]) {
    assert.equal((await env.DB.prepare(`SELECT COUNT(*) AS n FROM ${table}`).first()).n, 0);
  }
});
