// Signed links for files that must never be public, and signed upload slots so
// the app never needs a service key and never depends on a bucket's row policy.
// Plain fetch only: nothing to import, nothing to break at boot.

const URL_ = Deno.env.get("SUPABASE_URL")!;
const SR = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function out(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json" },
  });
}

async function rest(path: string): Promise<Record<string, unknown>[]> {
  const r = await fetch(`${URL_}/rest/v1/${path}`, {
    headers: { apikey: SR, Authorization: `Bearer ${SR}`, Accept: "application/json" },
  });
  if (!r.ok) return [];
  const j = await r.json();
  return Array.isArray(j) ? j : [];
}

const seg = (object: string) => object.split("/").map(encodeURIComponent).join("/");

type Device = { id?: string; device_key?: string; account_id?: string | null };

/* Every device that belongs to the same person: the row itself and any device
   linked into the same account. */
async function accountDeviceIds(device: Device): Promise<string[]> {
  const acc = device.account_id || device.id;
  const rows = await rest(
    `frts_devices?select=id&or=(id.eq.${encodeURIComponent(String(acc))},account_id.eq.${encodeURIComponent(String(acc))})`,
  );
  const ids = rows.map((r) => String((r as { id: string }).id));
  return ids.length ? ids : [String(device.id)];
}

const idList = (ids: string[]) => "(" + ids.map((i) => encodeURIComponent(i)).join(",") + ")";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return out({ error: "method" }, 405);

  let body: Record<string, string>;
  try {
    body = await req.json();
  } catch {
    return out({ error: "bad_body" }, 400);
  }

  const path = (body.path ?? "").replace(/^\/+/, "");
  if (!path.includes("/")) return out({ error: "bad_path" }, 400);
  const bucket = path.slice(0, path.indexOf("/"));
  const object = path.slice(path.indexOf("/") + 1);
  const allowed = ["frts-audio", "frts-covers", "frts-shots", "frts-beats", "frts-chat"];
  if (!allowed.includes(bucket)) return out({ error: "bad_bucket" }, 400);

  const ttl = Number(body.ttl ?? 300);
  const action = body.action ?? "read";

  // An admin session may read, write or delete anything.
  if (body.token) {
    const rows = await rest(
      `frts_admin_sessions?select=admin_id&token=eq.${encodeURIComponent(body.token)}&limit=1`,
    );
    if (!rows.length) return out({ error: "not_authenticated" }, 401);
    return await grant(action, bucket, object, ttl);
  }

  if (!body.key) return out({ error: "not_authenticated" }, 401);
  const devices = await rest(
    `frts_devices?select=id,device_key,account_id&device_key=eq.${encodeURIComponent(body.key)}&limit=1`,
  );
  const device = devices[0] as Device | undefined;
  if (!device?.id) return out({ error: "unknown_device" }, 401);

  const segments = object.split("/");
  const own = segments.includes(device.device_key ?? "\u0000") || segments.includes(device.id);

  if (action === "upload") {
    if (!own) return out({ error: "not_allowed" }, 403);
    return await grant(action, bucket, object, ttl);
  }

  const full = bucket + "/" + object;
  const enc = encodeURIComponent(full);
  let ok = own;

  if (!ok) {
    const rows = await rest(
      `frts_messages?select=id&device_id=eq.${device.id}` +
        `&attachment_path=eq.${enc}&limit=1`,
    );
    ok = rows.length > 0;
  }

  if (!ok && bucket === "frts-beats") {
    const name = object.slice(object.indexOf("/") + 1).toLowerCase();
    if (name.startsWith("sample") || name.startsWith("mixes-")) {
      // The sample, and anything under the public mixes, are the listening copy.
      ok = true;
    } else {
      // Anything that belongs to a beat: its audio and its stems. The row that
      // owns the object decides: public and live is playable, and a private one
      // only for the person who bought it.
      const byBeat = await rest(
        `frts_beats?select=id,active,is_public` +
          `&or=(wav_path.eq.${enc},sample_path.eq.${enc},stems_path.eq.${enc})&limit=1`,
      );
      const b = byBeat[0] as { id?: string; active?: boolean; is_public?: boolean } | undefined;
      if (b?.id) {
        if (b.active && b.is_public) ok = true;
        else {
          const ids = await accountDeviceIds(device);
          const bought = await rest(
            `frts_purchases?select=id&device_id=in.${idList(ids)}` +
              `&beat_id=eq.${encodeURIComponent(String(b.id))}&limit=1`,
          );
          ok = bought.length > 0;
        }
      }
    }
  }

  // What the studio delivered to this person: the track file and the poster,
  // whoever sent it and from whichever device it was sent.
  if (!ok) {
    const ids = await accountDeviceIds(device);
    const rows = await rest(
      `frts_purchases?select=id&device_id=in.${idList(ids)}` +
        `&or=(file_path.eq.${enc},cover_path.eq.${enc})&limit=1`,
    );
    ok = rows.length > 0;
  }

  // His own order's files: the audio and artwork he uploaded, the transfer
  // screenshot he sent, and the album cover.
  if (!ok) {
    const ids = await accountDeviceIds(device);
    const orders = await rest(`frts_orders?select=id&device_id=in.${idList(ids)}`);
    const orderIds = orders.map((o) => String((o as { id: string }).id));
    if (orderIds.length) {
      const items = await rest(
        `frts_track_items?select=id&order_id=in.${idList(orderIds)}` +
          `&or=(audio_path.eq.${enc},cover_path.eq.${enc})&limit=1`,
      );
      ok = items.length > 0;
      if (!ok) {
        const rows = await rest(
          `frts_orders?select=id&device_id=in.${idList(ids)}` +
            `&or=(album_cover_path.eq.${enc},transfer_path.eq.${enc})&limit=1`,
        );
        ok = rows.length > 0;
      }
    }
  }

  if (!ok) return out({ error: "not_allowed" }, 403);
  return await grant(action, bucket, object, ttl);
});

async function grant(action: string, bucket: string, object: string, ttl: number) {
  if (action === "delete") {
    const r = await fetch(`${URL_}/storage/v1/object/${bucket}/${seg(object)}`, {
      method: "DELETE",
      headers: { apikey: SR, Authorization: `Bearer ${SR}` },
    });
    return out({ deleted: r.ok || r.status === 404 });
  }
  if (action === "upload") {
    // Replace whatever was there, so a retry of the same name always lands.
    await fetch(`${URL_}/storage/v1/object/${bucket}/${seg(object)}`, {
      method: "DELETE",
      headers: { apikey: SR, Authorization: `Bearer ${SR}` },
    }).catch(() => undefined);
    const r = await fetch(`${URL_}/storage/v1/object/upload/sign/${bucket}/${seg(object)}`, {
      method: "POST",
      headers: { apikey: SR, Authorization: `Bearer ${SR}`, "Content-Type": "application/json" },
      body: JSON.stringify({ upsert: true }),
    });
    const j = await r.json().catch(() => ({}));
    if (!r.ok || !j.url) return out({ error: j.message ?? "sign_failed" }, 400);
    return out({ url: `${URL_}/storage/v1${j.url}` });
  }

  const r = await fetch(`${URL_}/storage/v1/object/sign/${bucket}/${seg(object)}`, {
    method: "POST",
    headers: { apikey: SR, Authorization: `Bearer ${SR}`, "Content-Type": "application/json" },
    body: JSON.stringify({ expiresIn: ttl }),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok || !j.signedURL) return out({ error: j.message ?? "sign_failed" }, 400);
  return out({ url: `${URL_}/storage/v1${j.signedURL}` });
}
