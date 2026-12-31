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
// «Zuffa Boxing 1 Walsh vs Ocampo», «Prime Video Boxing 17 Nasukawa vs Vargas» → el nombre de la función y los dos peleadores
export function nombresBox(s: string): { serie: string; a: string; b: string } | null {
  const m = /^(.*?)\s+vs\.?\s+(.*?)(?:\s+(?:I{1,3}|IV|V))?$/i.exec((s ?? "").trim()); if (!m) return null;
  const p = /^(.*\b(?:Boxing|Fight Night|Night)\s*\d*)\s+(\S.*)$/i.exec(m[1]); return { serie: p ? p[1].trim() : "", a: (p ? p[2] : m[1]).trim(), b: m[2].trim() };
}
// Ficha de un boxeador, de la caja de datos de su artículo en Wikipedia. Solo se acepta si de verdad es él y es boxeador; si no, null y no se enseña récord.
export function boxeador(w: J, nombre: string): J | null {
  const p = w?.query?.pages?.[0], t: string = p?.revisions?.[0]?.slots?.main?.content ?? "", ll = (s: string) => s.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().replace(/[^a-z ]/g, " ").replace(/\s+/g, " ").trim();
  const partes = ll(nombre).split(" ").filter((x) => x.length > 1), tit = ll(String(p?.title ?? "").replace(/\(.*?\)/g, "")); if (partes.length < 2 || !partes.every((x) => tit.split(" ").includes(x))) return null;
  const c = t.search(/\{\{\s*Infobox[ _]*(boxer|martial artist)/i); if (c < 0) return null; const z = t.slice(c, c + 6000);
  const campo = (k: string) => { const m = new RegExp(`\\|\\s*${k}\\s*=([^\\n]*)`, "i").exec(z); return m ? m[1].replace(/<ref[\s\S]*?(<\/ref>|\/>)/g, "").replace(/\{\{[^}]*\}\}/g, "").replace(/\[\[(?:[^\]|]*\|)?([^\]]*)\]\]/g, "$1").trim() : ""; };
  const num = (k: string) => { const m = /^\d+/.exec(campo(k)); return m ? +m[0] : null; }, g = num("wins"), total = num("total"); if (g == null || !total) return null;
  const pe = num("losses") ?? 0, em = num("draws") ?? 0, nc = num("no[ _]contests?") ?? num("nc") ?? 0; if (g + pe + em + nc !== total) return null; // si las cuentas no cuadran, mejor nada
  const zurdo = campo("stance"), lugar = campo("birth_place").split(",").pop()?.replace(/[.\]]/g, "").trim() ?? "", pp: Record<string, string> = { ...pais, England: "Inglaterra", UK: "Reino Unido", US: "Estados Unidos", "U S": "Estados Unidos", Denmark: "Dinamarca", Kazakhstan: "Kazajistán", Ukraine: "Ucrania", Philippines: "Filipinas", Cuba: "Cuba", "Puerto Rico": "Puerto Rico" };
  // Si peleó en varias divisiones, la última de la lista es la actual
  const pl = [...((/\|\s*weight\s*=([\s\S]{0,900}?)\n\s*\|\s*(?:height|reach|birth|nationality|stance|realname|nickname|total)\w*\s*=/i.exec(z)?.[1]) ?? campo("weight")).matchAll(/([a-z ]*weight)\b/gi)].map((m) => m[1].trim()).filter((x) => pesoBox(x)).pop() ?? "";
  return { name: String(p.title).replace(/\s*\(.*?\)/, ""), rec: `${g}-${pe}` + (em ? `-${em}` : ""), ko: num("KO") ?? 0, stance: /southpaw/i.test(zurdo) ? "Zurdo" : /orthodox/i.test(zurdo) ? "Diestro" : "", weight: pesoBox(pl), country: pp[lugar.replace(/\s+/g, " ")] ?? (campo("birth_place").match(/U\.S\.|USA/) ? "Estados Unidos" : lugar), photo: p?.thumbnail?.source ?? "", src: "Wikipedia" };
}
const PB: Record<string, string> = { minimumweight: "Peso paja", "light flyweight": "Peso minimosca", flyweight: "Peso mosca", "super flyweight": "Peso supermosca", bantamweight: "Peso gallo", "super bantamweight": "Peso supergallo", featherweight: "Peso pluma", "super featherweight": "Peso superpluma", lightweight: "Peso ligero", "light welterweight": "Peso superligero", "super lightweight": "Peso superligero", welterweight: "Peso wélter", "light middleweight": "Peso superwélter", "super welterweight": "Peso superwélter", middleweight: "Peso mediano", "super middleweight": "Peso supermediano", "light heavyweight": "Peso semicompleto", cruiserweight: "Peso crucero", bridgerweight: "Peso bridger", heavyweight: "Peso completo" };
export const pesoBox = (s: string) => PB[(s ?? "").toLowerCase().trim()] ?? "";
export function box(e: J, fichas: Record<string, J> = {}): J {
  const hora = !!e?.strTime && e.strTime !== "00:00:00", t = (hora && e?.strTimestamp ? e.strTimestamp : `${e?.dateEvent}T${hora ? e.strTime : "00:00:00"}`).replace(/Z?$/, "Z"), n = nombresBox(e?.strEvent);
  const f = (x: string) => { const w = fichas[x]; return { id: "", name: w?.name ?? x, short: x, rec: w?.rec ?? "", ko: w?.ko ?? null, stance: w?.stance ?? "", country: w?.country ?? "", flag: "", photo: w?.photo ?? "", win: false }; };
  const st = /finish|FT|after/i.test(e?.strStatus ?? "") ? "post" : "pre", wa = n && fichas[n.a]?.weight, wb = n && fichas[n.b]?.weight;
  // timed=false: la fuente no trae la hora; se enseña solo el día («hora por confirmar»)
  return { id: "b" + e.idEvent, org: "BOX", name: n ? `${n.a} vs. ${n.b}` : e.strEvent ?? "", short: n ? `${n.a} vs. ${n.b}` : e.strEvent ?? "", series: n?.serie ?? "", date: t, first: t, timed: hora, st, venue: e.strVenue ?? "", city: [e.strCity, pais[e.strCountry] ?? ({ "United Kingdom": "Reino Unido", "United States": "Estados Unidos", Denmark: "Dinamarca" } as Record<string, string>)[e.strCountry] ?? e.strCountry].filter(Boolean).join(", "), tv: [], poster: e.strPoster || e.strThumb || "", bouts: n ? 1 : 0, main: n ? { id: "", date: t, weight: wa && wa === wb ? wa : "", rounds: 0, st, a: f(n.a), b: f(n.b), live: null, result: null } : null, sections: [] };
}
// Tablero: en vivo primero, luego lo próximo por fecha, luego resultados de los últimos 30 días.
export function tablero(ev: J[], ahora = Date.now()): J {
  const ligero = (e: J) => { const { sections: _s, ...r } = e; return r; }, t = (e: J) => Date.parse(e.date);
  const viva = ev.filter((e) => e.st === "in"), prox = ev.filter((e) => e.st === "pre" && t(e) > ahora - 8 * 3600e3).sort((a, b) => t(a) - t(b)), pas = ev.filter((e) => e.st === "post" && t(e) > ahora - 30 * 86400e3).sort((a, b) => t(b) - t(a));
  return { at: new Date(ahora).toISOString(), live: viva.length > 0, now: viva.map(ligero), next: prox.slice(0, 24).map(ligero), past: pas.slice(0, 12).map(ligero) };
}
