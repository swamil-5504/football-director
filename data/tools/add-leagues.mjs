// Adds top divisions to clubs.csv and fixtures.csv. Leagues that are already there stay as they are.
//   node data/tools/add-leagues.mjs     then run squads.mjs and media.mjs
// Sources: openfootball (fixtures, CC0) and Wikidata (clubs and grounds, CC0).
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const OUT = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'imports')
const LEAGUES = [['ESP1', 'Spain', 'Q29', 'es.1'], ['ITA1', 'Italy', 'Q38', 'it.1'], ['FRA1', 'France', 'Q142', 'fr.1'], ['FRA1', 'France', 'Q235', null]]
// The names readers know, by openfootball's official name.
const NAME = Object.fromEntries(`Deportivo Alavés=Alavés;Sevilla FC=Sevilla;Real Racing Club de Santander=Racing Santander;RCD Espanyol de Barcelona=Espanyol;RC Deportivo La Coruña=Deportivo La Coruña;Club Atlético de Madrid=Atlético Madrid;Rayo Vallecano de Madrid=Rayo Vallecano;Real Betis Balompié=Real Betis;Athletic Club=Athletic Bilbao;Valencia CF=Valencia;Getafe CF=Getafe;Elche CF=Elche;CA Osasuna=Osasuna;Málaga CF=Málaga;Real Madrid CF=Real Madrid;RC Celta de Vigo=Celta Vigo;FC Barcelona=Barcelona;Levante UD=Levante;Real Sociedad de Fútbol=Real Sociedad;Villarreal CF=Villarreal;Udinese Calcio=Udinese;FC Internazionale Milano=Inter Milan;Genoa CFC=Genoa;Parma Calcio 1913=Parma;Frosinone Calcio=Frosinone;Venezia FC=Venezia;Atalanta BC=Atalanta;Torino FC=Torino;Bologna FC 1909=Bologna;AS Roma=Roma;AC Milan=AC Milan;US Sassuolo Calcio=Sassuolo;AC Monza=Monza;ACF Fiorentina=Fiorentina;Juventus FC=Juventus;SSC Napoli=Napoli;SS Lazio=Lazio;Cagliari Calcio=Cagliari;US Lecce=Lecce;Como 1907=Como;Olympique de Marseille=Marseille;Racing Club de Lens=Lens;Le Mans FC=Le Mans;ES Troyes AC=Troyes;OGC Nice=Nice;Toulouse FC=Toulouse;Angers SCO=Angers;Le Havre AC=Le Havre;Stade Rennais FC 1901=Rennes;Lille OSC=Lille;RC Strasbourg Alsace=Strasbourg;FC Lorient=Lorient;Olympique Lyonnais=Lyon;AJ Auxerre=Auxerre;Stade Brestois 29=Brest;Paris FC=Paris FC;AS Monaco FC=Monaco;Paris Saint-Germain FC=Paris Saint-Germain`.split(';').map(x => x.split('=')))
const get = async (url, o = {}) => { for (let i = 1; ; i++) try { const r = await fetch(url, { ...o, signal: AbortSignal.timeout(58000), headers: { 'User-Agent': 'football-data-import/0.2', ...(o.headers ?? {}) } }); if (!r.ok) throw new Error(r.status + ' ' + url.slice(0, 90)); return await r.text() } catch (e) { if (i >= 4) throw e; await new Promise(z => setTimeout(z, 5000 * i)) } }
const sparql = async q => JSON.parse(await get('https://query.wikidata.org/sparql', { method: 'POST', headers: { Accept: 'application/sparql-results+json', 'Content-Type': 'application/x-www-form-urlencoded' }, body: 'query=' + encodeURIComponent(q) })).results.bindings.map(b => Object.fromEntries(Object.entries(b).map(([k, v]) => [k, v.value.replace('http://www.wikidata.org/entity/', '')])))
const norm = s => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/\./g, '').replace(/atletic\b(?= *$)/, 'reserves').replace(/internazionale/, 'inter').replace(/\bmilano\b/, 'milan')
  .replace(/\b(fc|cf|ac|as|ss|ssc|us|rc|rcd|ud|cd|ca|sco|ogc|aj|es|acf|cfc|bc|osc|club|calcio|de|la|balompie|futbol|stade|real|racing|olympique|deportivo|1\d{3}|\d{2})\b/g, ' ').replace(/[^a-z]+/g, ' ').trim()
const lines = f => fs.readFileSync(path.join(OUT, f), 'utf8').trimEnd().split('\n')
const cell = v => { const s = String(v ?? ''); return /[",]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s }

const have = new Set(lines('clubs.csv').slice(1).map(l => l.split(',')[1])), clubs = [], fixtures = []
const pool = {}
for (const [league, country, q, file] of LEAGUES) if (!have.has(league)) {
  (pool[league] ??= []).push(...await sparql(`SELECT ?club ?label ?links (MIN(YEAR(?i)) AS ?founded) (GROUP_CONCAT(DISTINCT CONCAT(?vl, "~", STR(COALESCE(?cap, 0)), "~", IF(?rank = wikibase:PreferredRank, "1", "0")); separator="|") AS ?venues) WHERE {
    { ?club wdt:P31 wd:Q476028 } UNION { VALUES ?club { wd:Q7156 } } # Barcelona is typed as a sports club
    ?club wdt:P17 wd:${q}; wikibase:sitelinks ?links; rdfs:label ?label. FILTER(LANG(?label) = 'en') FILTER(?links > 20)
    OPTIONAL { ?club wdt:P571 ?i } OPTIONAL { ?club p:P115 ?s. ?s ps:P115 ?v; wikibase:rank ?rank. FILTER NOT EXISTS { ?s pq:P582 ?e } ?v rdfs:label ?vl. FILTER(LANG(?vl) = 'en') OPTIONAL { ?v wdt:P1083 ?cap } }
  } GROUP BY ?club ?label ?links`))
  if (!file) continue
  const ms = JSON.parse(await get(`https://raw.githubusercontent.com/openfootball/football.json/master/2026-27/${file}.json`)).matches
  for (const m of ms) fixtures.push({ league, round: +String(m.round).replace(/\D/g, ''), date: m.date, time: m.time ?? '20:00', home: m.team1, away: m.team2 })
  for (const n of new Set(ms.map(m => m.team1))) clubs.push({ league, country, source: n })
}
const problems = []
for (const c of clubs) {
  const words = new Set(norm(c.source).split(' '))
  const best = pool[c.league].map(x => { const w = new Set(norm(x.label).split(' ')), both = [...words].filter(z => w.has(z)).length; return { x, s: both / Math.max(words.size, w.size, 1) } }).sort((a, b) => b.s - a.s || b.x.links - a.x.links)
  if (!best[0] || best[0].s < .5) { problems.push('no club for ' + c.source); continue }
  if (best[1]?.s === best[0].s) problems.push(`check ${c.source}: ${best[0].x.label} (${best[0].x.links}) or ${best[1].x.label} (${best[1].x.links})`)
  const x = best[0].x, venues = (x.venues ?? '').split('|').filter(Boolean).map(v => v.split('~')).sort((a, b) => b[2] - a[2] || b[1] - a[1])
  Object.assign(c, { id: x.club, label: x.label, name: NAME[c.source] ?? x.label, founded: x.founded, links: x.links, stadium: venues[0]?.[0] ?? '', capacity: Math.round(+(venues[0]?.[1] ?? 0)) || '' })
}
const id = new Map(clubs.map(c => [c.league + c.source, c.id]))
for (const f of fixtures) { f.home = id.get(f.league + f.home); f.away = id.get(f.league + f.away) }
for (const c of clubs) { const h = fixtures.filter(f => f.league === c.league && f.home === c.id).length, n = clubs.filter(x => x.league === c.league).length; if (h !== n - 1) problems.push(`${c.source} has ${h} home matches`); console.log(c.league, c.id, c.source, '->', c.name, '|', c.stadium, c.capacity, c.founded) }
if (new Set(clubs.map(c => c.id)).size !== clubs.length) problems.push('two names share one club')
console.log(problems.length ? 'PROBLEMS\n' + problems.join('\n') : 'no problems')
if (process.argv[2] === 'write' && !problems.some(p => !p.startsWith('check'))) {
  fs.appendFileSync(path.join(OUT, 'clubs.csv'), clubs.map(c => [c.id, c.league, c.country, c.name, c.source, c.stadium, c.capacity, c.founded, c.links].map(cell).join(',') + '\n').join(''))
  fs.appendFileSync(path.join(OUT, 'fixtures.csv'), fixtures.map(f => [f.league, f.round, f.date, f.time, f.home, f.away].map(cell).join(',') + '\n').join(''))
  console.log('written')
}
