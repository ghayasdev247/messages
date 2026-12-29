// Optional Vercel Serverless Function: serves live Metered.ca TURN credentials
// from Vercel Environment Variables (METERED_TURN_USERNAME & METERED_TURN_PASSWORD)
// or METERED_DOMAIN + METERED_API_KEY, keeping credentials out of Git.
export default async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");
  res.setHeader("Cache-Control", "no-store");

  const baseStun = [
    { urls: "stun:stun.l.google.com:19302" },
    { urls: "stun:stun1.l.google.com:19302" },
    { urls: "stun:stun2.l.google.com:19302" },
    { urls: "stun:stun.cloudflare.com:3478" }
  ];

  const user = (process.env.METERED_TURN_USERNAME || "").trim();
  const pass = (process.env.METERED_TURN_PASSWORD || "").trim();
  if (user && pass) {
    return res.status(200).json([
      ...baseStun,
      { urls: "stun:stun.relay.metered.ca:80" },
      { urls: "turn:global.relay.metered.ca:80", username: user, credential: pass },
      { urls: "turn:global.relay.metered.ca:80?transport=tcp", username: user, credential: pass },
      { urls: "turn:global.relay.metered.ca:443", username: user, credential: pass },
      { urls: "turns:global.relay.metered.ca:443?transport=tcp", username: user, credential: pass }
    ]);
  }

  const domain = (process.env.METERED_DOMAIN || "").trim().replace(/^https?:\/\//, "").replace(/\/+$/, "");
  const apiKey = (process.env.METERED_API_KEY || "").trim();
  if (domain && apiKey) {
    try {
      const r = await fetch(`https://${domain}/api/v1/turn/credentials?apiKey=${encodeURIComponent(apiKey)}`);
      if (r.ok) {
        const list = await r.json();
        if (Array.isArray(list)) return res.status(200).json([...baseStun, ...list]);
      }
    } catch (_) {}
  }

  return res.status(200).json(baseStun);
}
