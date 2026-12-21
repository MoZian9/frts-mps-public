// One notice to one device, through Firebase. Called by the database when a
// message is written, so a client learns about a decision with the app closed.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const admin = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
);

const b64url = (bytes: Uint8Array) =>
  btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

const enc = (obj: unknown) => b64url(new TextEncoder().encode(JSON.stringify(obj)));

function pemToDer(pem: string): Uint8Array {
  const body = pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const raw = atob(body);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}

async function googleAccessToken(sa: Record<string, string>): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = enc({ alg: "RS256", typ: "JWT" });
  const claims = enc({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  });
  const unsigned = `${header}.${claims}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToDer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned));
  const jwt = `${unsigned}.${b64url(new Uint8Array(sig))}`;
  const res = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });
  const json = await res.json();
  if (!json.access_token) throw new Error("no_access_token");
  return json.access_token as string;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return new Response("method", { status: 405 });

  const { data: secretRow } = await admin
    .from("frts_settings").select("value").eq("key", "push_secret").maybeSingle();
  const secret = (secretRow?.value as string | undefined) ?? "";
  if (!secret || req.headers.get("x-frts-push") !== secret) {
    return new Response(JSON.stringify({ error: "not_allowed" }), { status: 403 });
  }

  const saRaw = Deno.env.get("FCM_SERVICE_ACCOUNT") ?? "";
  if (!saRaw) return new Response(JSON.stringify({ error: "no_service_account" }), { status: 200 });
  const sa = JSON.parse(saRaw);

  const body = await req.json();
  const deviceId = body.device_id as string;
  const { data: dev } = await admin
    .from("frts_devices").select("push_token").eq("id", deviceId).maybeSingle();
  const token = dev?.push_token as string | undefined;
  if (!token) return new Response(JSON.stringify({ sent: 0 }), { status: 200 });

  try {
    const access = await googleAccessToken(sa);
    const res = await fetch(
      `https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${access}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          message: {
            token,
            data: { title: body.title ?? "", body: body.body ?? "" },
            android: { priority: "high" },
          },
        }),
      },
    );
    const json = await res.json();
    return new Response(JSON.stringify({ sent: res.ok ? 1 : 0, fcm: json }), { status: 200 });
  } catch (e) {
    return new Response(JSON.stringify({ error: String(e) }), { status: 200 });
  }
});
