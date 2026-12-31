// Peleas de CineCasa: UFC y PFL (ESPN) y box (TheSportsDB, llave pública gratis). Función nueva y aparte: «deportes» no cambia.
//   ?q=board              en vivo, próximas y resultados de 30 días
//   ?q=card&id=600062421  cartelera completa con récords, peso, método, asalto y tiempo
// El box gratis solo trae nombre, fecha, lugar e imagen: ahí no hay récords y la app lo dice.
import { box, evento, tablero } from "./transforma.ts";
// deno-lint-ignore no-explicit-any
type J = any;
const CORS = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "apikey, content-type, authorization" };
const mem = new Map<string, { at: number; v: J }>();
const reply = (v: J, s = 200, ttl = 60) => new Response(JSON.stringify(v), { status: s, headers: { ...CORS, "Content-Type": "application/json; charset=utf-8", "Cache-Control": s === 200 ? `public, max-age=${ttl}` : "no-store" } });
async function json(url: string): Promise<J> {
  const c = new AbortController(), t = setTimeout(() => c.abort(), 9000);
  try { const r = await fetch(url, { signal: c.signal, headers: { "User-Agent": "CineCasa/2" } }); if (!r.ok) throw new Error(String(r.status)); return await r.json(); } finally { clearTimeout(t); }
}
const ymd = (t: number) => new Date(t).toISOString().slice(0, 10).replace(/-/g, "");
let enCurso: Promise<J[]> | null = null;
async function eventos(): Promise<J[]> {
  const g = mem.get("ev"), viva = g?.v?.some((e: J) => e.st === "in"); if (g && Date.now() - g.at < (viva ? 25_000 : 5 * 60_000)) return g.v;
  if (enCurso) return enCurso;
  enCurso = (async () => {
    const n = Date.now(), rango = `${ymd(n - 30 * 86400e3)}-${ymd(n + 90 * 86400e3)}`, E = "https://site.api.espn.com/apis/site/v2/sports/mma", B = "https://www.thesportsdb.com/api/v1/json/123";
    const r = await Promise.allSettled([json(`${E}/ufc/scoreboard?limit=100&dates=${rango}`), json(`${E}/pfl/scoreboard?limit=100&dates=${rango}`), json(`${B}/eventsnextleague.php?id=4445`), json(`${B}/eventspastleague.php?id=4445`)]);
    const v = r.map((x) => (x.status === "fulfilled" ? x.value : null)); if (!v[0] && !v[1] && !v[2]) { if (g) return g.v; throw new Error("sin datos"); }
    const out: J[] = []; for (const [k, o] of [[0, "UFC"], [1, "PFL"]] as const) for (const e of v[k]?.events ?? []) try { out.push(evento(e, o)); } catch { /* un evento raro no tumba a los demás */ }
    const ids = new Set<string>(); for (const e of [...(v[2]?.events ?? []), ...(v[3]?.events ?? [])]) if (e?.strLeague === "Boxing" && !ids.has(e.idEvent)) { ids.add(e.idEvent); const b = box(e); if (Date.parse(b.date) < n - 6 * 3600e3) b.st = "post"; out.push(b); }
    mem.set("ev", { at: Date.now(), v: out }); return out;
  })().finally(() => { enCurso = null; });
  return enCurso;
}
Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: CORS });
  const u = new URL(req.url), q = u.searchParams.get("q") ?? "board", id = u.searchParams.get("id") ?? "";
  try {
    if (q === "board") { const b = tablero(await eventos()); return reply(b, 200, b.live ? 20 : 120); }
    if (q === "card") { if (!/^b?\d{1,15}$/.test(id)) return reply({ error: "datos" }, 400); const e = (await eventos()).find((x) => x.id === id); return e ? reply(e, 200, e.st === "in" ? 15 : 120) : reply({ error: "no-hay" }, 404); }
    return reply({ error: "q" }, 400);
  } catch (_e) { return reply({ error: "sin-datos" }, 502); }
});
