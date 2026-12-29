// Paste above "export default" in the Worker, and in the /redeem route call
// limitedRedeem(request, env, user) instead of handleRedeem(request, env, user).
async function limitedRedeem(request, env, user) {
  const now = Math.floor(Date.now() / 1000);
  // The attempt is counted before it is checked, so parallel requests cannot slip past.
  // 3rd failure: 1 min, 5th: 15 min, 10th and later: 24 h. Forgotten after a quiet day.
  const next = "(CASE WHEN updated_at < ?2 - 86400 THEN 1 ELSE failures + 1 END)";
  const row = await env.DB.prepare(`
    INSERT INTO premium_rate_limits (firebase_uid, failures, locked_until, updated_at)
    VALUES (?1, 1, 0, ?2)
    ON CONFLICT(firebase_uid) DO UPDATE SET
      failures = ${next},
      locked_until = CASE
        WHEN ${next} >= 10 THEN ?2 + 86400
        WHEN ${next} = 5 THEN ?2 + 900
        WHEN ${next} = 3 THEN ?2 + 60
        ELSE 0 END,
      updated_at = ?2
    WHERE locked_until <= ?2
    RETURNING failures
  `).bind(user.uid, now).first();

  if (!row) {
    const lock = await env.DB.prepare(
      "SELECT locked_until FROM premium_rate_limits WHERE firebase_uid = ?"
    ).bind(user.uid).first();
    return json({ error: "Too many attempts", retryAfter: Math.max(1, lock.locked_until - now) }, 429);
  }

  const response = await handleRedeem(request, env, user);
  if (response.ok) {
    await env.DB.prepare("DELETE FROM premium_rate_limits WHERE firebase_uid = ?").bind(user.uid).run();
  } else if (response.status >= 500) {
    // A fault of the server says nothing about the code, so the attempt is given back.
    await env.DB.prepare(
      "UPDATE premium_rate_limits SET failures = MAX(failures - 1, 0), locked_until = 0 WHERE firebase_uid = ?"
    ).bind(user.uid).run();
  }
  return response;
}
