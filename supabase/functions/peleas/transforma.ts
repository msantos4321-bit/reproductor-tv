// Convierte lo que da ESPN (UFC, PFL) y TheSportsDB (box) a lo que pintan la tele, el celular y la Roku.
// Sin red ni secretos: se prueba solo con ejemplos guardados (prueba.mjs).
// deno-lint-ignore no-explicit-any
type J = any;
export type Org = "UFC" | "PFL" | "BOX";

const PESO: Record<string, string> = {
  Strawweight: "Peso paja", Flyweight: "Peso mosca", Bantamweight: "Peso gallo", Featherweight: "Peso pluma", Lightweight: "Peso ligero",
  Welterweight: "Peso wélter", Middleweight: "Peso mediano", "Light Heavyweight": "Peso semicompleto", Heavyweight: "Peso completo", Catchweight: "Peso pactado", Openweight: "Peso libre",
};
export function peso(t: string): string {
  if (!t) return "";
  const m = /^(women'?s|w)\s+(.+)$/i.exec(t.trim()), b = m ? m[2] : t.trim(), k = Object.keys(PESO).find((x) => x.toLowerCase() === b.toLowerCase());
  return k ? PESO[k] + (m ? " femenino" : "") : t.trim();
}
const METODO: [RegExp, string][] = [[/kotko|ko\/tko|knockout/i, "KO/TKO"], [/submission/i, "Sumisión"], [/decision/i, "Decisión"], [/disqual/i, "Descalificación"], [/no contest/i, "Sin resultado"], [/draw/i, "Empate"]];
const rec = (r: string) => (r ?? "").replace(/^(\d+)-(\d+)-0$/, "$1-$2"); // 24-7-0 → 24-7; con empates se queda completo
const pais: Record<string, string> = { USA: "Estados Unidos", Brazil: "Brasil", Mexico: "México", Russia: "Rusia", England: "Inglaterra", Ireland: "Irlanda", "New Zealand": "Nueva Zelanda", Spain: "España", France: "Francia", Germany: "Alemania", Canada: "Canadá", Poland: "Polonia", Japan: "Japón", "South Korea": "Corea del Sur", Netherlands: "Países Bajos", Italy: "Italia", Sweden: "Suecia", Peru: "Perú", Kazakhstan: "Kazajistán", Kyrgyzstan: "Kirguistán", Uzbekistan: "Uzbekistán", "Saudi Arabia": "Arabia Saudita", "Czech Republic": "República Checa", Scotland: "Escocia", Wales: "Gales", "South Africa": "Sudáfrica", Morocco: "Marruecos", "Dominican Republic": "República Dominicana" };

function peleador(c: J): J {
  const a = c?.athlete ?? {}, id = String(c?.id ?? a.id ?? "");
  return { id, name: a.displayName ?? "Por anunciar", short: a.shortName ?? a.displayName ?? "Por anunciar", rec: rec(c?.records?.[0]?.summary ?? ""), country: pais[a.flag?.alt] ?? a.flag?.alt ?? "", flag: a.flag?.href ?? "", photo: /^\d+$/.test(id) ? `https://a.espncdn.com/i/headshots/mma/players/full/${id}.png` : "", win: c?.winner === true };
}
export function pelea(c: J): J {
  const st = c?.status?.type?.state ?? "pre", cs = [...(c?.competitors ?? [])].sort((x: J, y: J) => (x.order ?? 0) - (y.order ?? 0)), a = peleador(cs[0]), b = peleador(cs[1]);
  const d = (c?.details ?? []).map((x: J) => x?.type?.text ?? "").find((t: string) => /winner|draw|no contest|disqual/i.test(t)) ?? "", met = METODO.find(([r]) => r.test(d))?.[1] ?? "", hay = a.win || b.win;
  return {
    id: String(c?.id ?? ""), date: c?.date ?? "", weight: peso(c?.type?.abbreviation ?? c?.type?.text ?? ""), rounds: c?.format?.regulation?.periods ?? 3, st,
    a, b,
    live: st === "in" ? { round: c?.status?.period ?? 0, clock: c?.status?.displayClock ?? "" } : null,
    result: st === "post" ? { method: met || (hay ? "" : "Sin ganador"), round: c?.status?.period ?? 0, time: c?.status?.displayClock ?? "" } : null,
  };
}
// ESPN no dice «estelar» o «preliminar»: se sabe por la hora de inicio de cada bloque. El último bloque es la cartelera estelar.
export function bloques(comps: J[]): J[] {
  const h = [...new Set(comps.map((c) => c.date))].sort().reverse();
  const n = ["Cartelera estelar", "Preliminares", "Primeras peleas"];
  return h.map((t, i) => ({ name: n[Math.min(i, 2)], date: t, bouts: comps.filter((c) => c.date === t).map(pelea).reverse() }));
}
const lugar = (v: J) => [v?.address?.city, v?.address?.state && v?.address?.country === "USA" ? v.address.state : (pais[v?.address?.country] ?? v?.address?.country)].filter(Boolean).join(", ");
export function evento(e: J, org: Org): J {
  const cs: J[] = e?.competitions ?? [], m = cs[cs.length - 1] ?? {}, p = pelea(m), tv = [...new Set(cs.flatMap((c) => (c.broadcasts ?? []).flatMap((b: J) => b.names ?? [])))].slice(0, 4);
  return { id: String(e.id), org, name: e.name ?? "", short: /\d/.test(e.shortName ?? "") ? e.shortName : (e.name ?? "").replace(/^UFC Fight Night:\s*/i, "") || e.shortName || "", date: m.date ?? e.date ?? "", first: e.date ?? "", st: e?.status?.type?.state ?? "pre", venue: m?.venue?.fullName ?? "", city: lugar(m?.venue), tv, poster: "", bouts: cs.length, main: p, sections: cs.length > 1 || p.a.id ? bloques(cs) : [] };
}
export function box(e: J): J {
  const t = e?.strTimestamp ? e.strTimestamp + "Z" : `${e?.dateEvent}T${e?.strTime || "00:00:00"}Z`, m = /^(.*?)\s+vs\.?\s+(.*)$/i.exec(e?.strEvent ?? ""), f = (n: string) => ({ id: "", name: n, short: n, rec: "", country: "", flag: "", photo: "", win: false });
  const st = /finish|FT|after/i.test(e?.strStatus ?? "") ? "post" : "pre";
  return { id: "b" + e.idEvent, org: "BOX", name: e.strEvent ?? "", short: e.strEvent ?? "", date: t.replace(/ZZ$/, "Z"), first: t, st, venue: e.strVenue ?? "", city: [e.strCity, pais[e.strCountry] ?? e.strCountry].filter(Boolean).join(", "), tv: [], poster: e.strPoster || e.strThumb || "", bouts: m ? 1 : 0, main: m ? { id: "", date: t, weight: "", rounds: 0, st, a: f(m[1]), b: f(m[2]), live: null, result: null } : null, sections: [] };
}
// Tablero: en vivo primero, luego lo próximo por fecha, luego resultados de los últimos 30 días.
export function tablero(ev: J[], ahora = Date.now()): J {
  const ligero = (e: J) => { const { sections: _s, ...r } = e; return r; }, t = (e: J) => Date.parse(e.date);
  const viva = ev.filter((e) => e.st === "in"), prox = ev.filter((e) => e.st === "pre" && t(e) > ahora - 8 * 3600e3).sort((a, b) => t(a) - t(b)), pas = ev.filter((e) => e.st === "post" && t(e) > ahora - 30 * 86400e3).sort((a, b) => t(b) - t(a));
  return { at: new Date(ahora).toISOString(), live: viva.length > 0, now: viva.map(ligero), next: prox.slice(0, 24).map(ligero), past: pas.slice(0, 12).map(ligero) };
}
