// node --experimental-strip-types prueba.mjs <carpeta con ufc.json, pfl.json y box.json>
import fs from "node:fs"; import { box, evento, peso, tablero } from "./transforma.ts";
const d = process.argv[2], L = (f) => JSON.parse(fs.readFileSync(`${d}/${f}.json`, "utf8")); let mal = 0; const ok = (c, m, x) => { if (!c) { mal++; console.log("MAL  ", m, JSON.stringify(x)); } };
const ev = L("ufc").map((e) => evento(e, "UFC")), u = ev[1], es = u.sections[0];
ok(u.sections.map((s) => s.bouts.length).join() === "5,4,4" && es.name === "Cartelera estelar", "bloques", u.sections.map((s) => [s.name, s.bouts.length]));
ok(es.bouts[0].a.name === "Charles Oliveira" || es.bouts[0].b.name === "Charles Oliveira", "la estelar va primero", es.bouts[0]);
const g = es.bouts[0].a.win ? es.bouts[0].a : es.bouts[0].b; ok(g.name === "Diego Lopes" && es.bouts[0].result.method === "KO/TKO" && es.bouts[0].result.round === 1 && es.bouts[0].result.time === "0:58", "resultado", es.bouts[0]);
ok(es.bouts[0].weight === "Peso ligero" && u.city === "Las Vegas, NV" && u.tv[0] === "Paramount+", "peso, ciudad y canal", [es.bouts[0].weight, u.city, u.tv]);
ok(ev[2].st === "pre" && ev[2].sections.length === 2 && ev[2].sections[0].bouts.every((b) => !b.result && !b.live && b.a.rec), "próxima con récords", ev[2].sections[0].bouts[0]);
ok(ev.every((e) => e.sections.flatMap((s) => s.bouts).every((b) => b.st !== "post" || b.result.method || b.a.win || b.b.win)) && ev.flatMap((e) => e.sections.flatMap((s) => s.bouts)).filter((b) => b.result && !b.result.method).length <= 1, "todo resultado dice método o al menos quién ganó");
ok(peso("Women's Strawweight") === "Peso paja femenino" && peso("W Flyweight") === "Peso mosca femenino" && peso("Rara") === "Rara" && peso("") === "", "pesos");
const b = L("box").events.map(box); ok(b[0].org === "BOX" && b[0].main === null && Date.parse(b[0].date) > 0 && b[0].poster, "box sin peleadores", b[0]); const b2 = box({ idEvent: "9", strEvent: "Canelo vs. Crawford", strTimestamp: "2027-01-02T03:00:00" }); ok(b2.main.a.name === "Canelo" && b2.main.b.name === "Crawford" && b2.main.a.rec === "", "box con peleadores", b2);
const t = tablero([...ev, evento(L("pfl"), "PFL"), ...b], Date.parse("2026-12-27T07:00:00Z")); ok(t.next[0].org === "BOX" && t.next[1].id === "600062421" && t.past.map((x) => x.short).includes("UFC 335") && t.next[1].short === "Rodriguez vs. Garcia" && !t.next[1].sections && !t.live, "tablero", [t.next.map((x) => x.short), t.past.map((x) => x.short)]);
ok(evento({ id: 1, competitions: [] }, "UFC").sections.length === 0, "evento vacío"); if (process.argv[3]) { fs.writeFileSync(`${process.argv[3]}/peleas-board.json`, JSON.stringify(t, null, 1)); fs.writeFileSync(`${process.argv[3]}/peleas-card.json`, JSON.stringify(ev[2], null, 1)); fs.writeFileSync(`${process.argv[3]}/peleas-card-final.json`, JSON.stringify(u, null, 1)); }
console.log(mal ? `FALLARON ${mal}` : "TODO BIEN"); process.exit(mal ? 1 : 0);
