// Signed premium time, restoring it on a new phone, and deleting what is stored about an account.
//
// 1. Keys (once, on your computer):
//      openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -outform DER -out entitlement.der
//      openssl base64 -A -in entitlement.der                      -> Worker secret ENTITLEMENT_KEY
//      openssl pkey -inform DER -in entitlement.der -pubout -outform DER | openssl base64 -A
//                                                                 -> premiumPublicKey in gradle.properties
//    Keep entitlement.der out of the repository. Whoever has it can give away premium.
// 2. Run schema-entitlements.sql on the database.
// 3. Paste this above "export default" in the Worker, below ratelimit.js, and route, all with the same signed-in user:
//      POST   /redeem      -> signedRedeem(request, env, user)     instead of limitedRedeem
//      GET    /entitlement -> restoreEntitlement(env, user)
//      DELETE /account     -> forgetAccount(env, user)
//
// Deploy the Worker first and only then a build of the app with premiumPublicKey: from then on the app takes no
// premium time that is not signed.

async function signedRedeem(request, env, user) {
  const response = await limitedRedeem(request, env, user);
  if (!response.ok) return response;
  const body = await response.json();
  await env.DB.prepare(`
    INSERT INTO premium_entitlements (firebase_uid, premium_until) VALUES (?1, ?2)
    ON CONFLICT(firebase_uid) DO UPDATE SET premium_until = MAX(premium_until, ?2)
  `).bind(user.uid, body.premiumUntil).run();
  return json({ ...body, entitlement: await signEntitlement(env, user.uid, body.premiumUntil) }, 200);
}

async function restoreEntitlement(env, user) {
  const row = await env.DB.prepare("SELECT premium_until FROM premium_entitlements WHERE firebase_uid = ?").bind(user.uid).first();
  if (!row || row.premium_until <= Math.floor(Date.now() / 1000)) return json({ error: "Nothing to restore" }, 404);
  return json({ premiumUntil: row.premium_until, entitlement: await signEntitlement(env, user.uid, row.premium_until) }, 200);
}

async function forgetAccount(env, user) {
  // If your own code tables hold firebase_uid too, clear it there as well. Leave the code itself marked as used.
  await env.DB.prepare("DELETE FROM premium_entitlements WHERE firebase_uid = ?").bind(user.uid).run();
  await env.DB.prepare("DELETE FROM premium_rate_limits WHERE firebase_uid = ?").bind(user.uid).run();
  return json({ deleted: true }, 200);
}

async function signEntitlement(env, uid, until) {
  const payload = new TextEncoder().encode(`sv1:${uid}:${until}:${Math.floor(Date.now() / 1000)}`);
  const secret = Uint8Array.from(atob(env.ENTITLEMENT_KEY.trim()), c => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", secret, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, payload));
  const base64url = bytes => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  return `${base64url(payload)}.${base64url(signature)}`;
}
