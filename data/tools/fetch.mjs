// Fetches openly licensed (CC0) reference data into data/imports as CSV.
//   node data/tools/fetch.mjs
// Sources: openfootball (fixtures, club lists) and Wikidata (clubs, stadiums, players).
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const OUT = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'imports')
const SEASON = '2026-27'
const LEAGUES = [
  { code: 'ENG1', country: 'England', url: `https://raw.githubusercontent.com/openfootball/football.json/master/${SEASON}/en.1.json` },
  { code: 'ENG2', country: 'England', url: `https://raw.githubusercontent.com/openfootball/football.json/master/${SEASON}/en.2.json` },
  { code: 'GER1', country: 'Germany', url: `https://raw.githubusercontent.com/openfootball/football.json/master/${SEASON}/de.1.json` },
]
const sleep = ms => new Promise(r => setTimeout(r, ms))

async function get(url, opts = {}, tries = 3) {
  for (let i = 1; ; i++) {
    try {
      const r = await fetch(url, { ...opts, signal: AbortSignal.timeout(58000), headers: { 'User-Agent': 'football-data-import/0.1', ...(opts.headers ?? {}) } })
      if (r.ok) return await r.text()
      throw new Error(`${r.status} for ${url.slice(0, 90)}`)
    } catch (e) { if (i >= tries) throw e; await sleep(2500 * i) }
  }
}
async function sparql(query) {
  const t = await get('https://query.wikidata.org/sparql', { method: 'POST', headers: { Accept: 'application/sparql-results+json', 'Content-Type': 'application/x-www-form-urlencoded' }, body: 'query=' + encodeURIComponent(query) })
  return JSON.parse(t).results.bindings.map(b => Object.fromEntries(Object.entries(b).map(([k, v]) => [k, v.value.replace('http://www.wikidata.org/entity/', '')])))
}
const norm = s => s.replace(/\.(?=[A-Za-z])|(?<=[A-Za-z])\./g, '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/&/g, 'and').replace(/ß/g, 'ss')
  .replace(/\b(fc|afc|a\.f\.c\.|f\.c\.|sv|sc|vfl|vfb|tsg|fsv|spvgg|1\.|ev|e\.v\.|0?\d{2}|18\d\d|19\d\d|football club|association)\b/g, ' ').replace(/[^a-z]+/g, ' ').trim()
  .replace('munchen', 'munich').replace('nurnberg', 'nuremberg').replace(/^koln$/, 'cologne')
const csv = (file, cols, rows) => fs.writeFileSync(path.join(OUT, file), [cols.join(','), ...rows.map(r => cols.map(c => { const v = r[c] ?? ''; return /[",\n]/.test(v) ? `"${String(v).replace(/"/g, '""')}"` : v }).join(','))].join('\n') + '\n')

fs.mkdirSync(OUT, { recursive: true })
const fixtures = [], clubNames = []
await Promise.all(LEAGUES.map(async l => {
  const t = await get(l.url)
  const ms = JSON.parse(t).matches.map(m => ({ round: +String(m.round).replace(/\D/g, ''), date: m.date, time: m.time ?? '15:00', team1: m.team1, team2: m.team2 }))
  ms.forEach(m => fixtures.push({ league: l.code, ...m }))
  for (const n of new Set(ms.map(m => m.team1))) clubNames.push({ league: l.code, country: l.country, source_name: n })
  console.log(l.code, ms.length, 'fixtures', new Set(ms.map(m => m.team1)).size, 'clubs')
}))

// openfootball has no 2026/27 file for the 2. Bundesliga yet. Its clubs are last season's, less those now in the
// Bundesliga, plus those who dropped out of it. Movement to and from the 3. Liga is therefore not reflected.
{
  const teams = async f => new Set(JSON.parse(await get(`https://raw.githubusercontent.com/openfootball/football.json/master/2025-26/${f}.json`)).matches.map(m => m.team1))
  const [one, two] = await Promise.all([teams('de.1'), teams('de.2')])
  const now = new Set(clubNames.filter(c => c.league === 'GER1').map(c => norm(c.source_name)))
  const list = [...[...two].filter(t => !now.has(norm(t))), ...[...one].filter(t => !now.has(norm(t)))]
  for (const n of list) clubNames.push({ league: 'GER2', country: 'Germany', source_name: n })
  console.log('GER2 derived', list.length, 'clubs')
}

const candidates = (await Promise.all([['Q145', 'England'], ['Q183', 'Germany']].map(async ([q, country]) => (await sparql(`
  SELECT ?club ?label ?links ?short ?inception (SAMPLE(?v) AS ?venue) (SAMPLE(?vl) AS ?venueLabel) (MAX(?c) AS ?cap) WHERE {
    ?club wdt:P31 wd:Q476028; wdt:P17 wd:${q}; wikibase:sitelinks ?links; rdfs:label ?label. FILTER(LANG(?label)='en') FILTER(?links > 14)
    OPTIONAL { ?club wdt:P1813 ?short } OPTIONAL { ?club wdt:P571 ?inception }
    OPTIONAL { ?club wdt:P115 ?v. ?v rdfs:label ?vl. FILTER(LANG(?vl)='en') OPTIONAL { ?v wdt:P1083 ?c } }
  } GROUP BY ?club ?label ?links ?short ?inception`)).map(c => ({ ...c, country }))))).flat()
candidates.push({ club: 'Q9616', label: 'Chelsea F.C.', links: '200', venueLabel: 'Stamford Bridge', cap: '40173', inception: '1905', country: 'England' }) // typed differently on Wikidata
for (const c of clubNames) {
  const key = norm(c.source_name)
  const words = new Set(key.split(' '))
  const scored = candidates.filter(x => x.country === c.country).map(x => {
    const k = norm(x.label), w = new Set(k.split(' '))
    const common = [...words].filter(z => w.has(z)).length
    return { x, s: k === key ? 10 : common / Math.max(words.size, w.size) }
  }).filter(z => z.s >= .5).sort((a, b) => b.s - a.s || +b.x.links - +a.x.links)
  const hit = scored[0]?.x
  if (!hit) { console.log('NO CLUB MATCH', c.source_name, '(' + key + ')'); continue }
  Object.assign(c, { id: hit.club, name: hit.label.replace(/\b(A\.?F\.?C\.?|F\.?C\.?)$/, '').replace(/^(AFC|FC) (?=Bournemouth)/, '').trim(), stadium: hit.venueLabel, capacity: Math.round(+hit.cap || 0) || '', founded: hit.inception?.slice(0, 4), links: hit.links })
}
const clubs = clubNames.filter(c => c.id)

const raw = new Map()
const chunks = []
for (let i = 0; i < clubs.length; i += 6) chunks.push(clubs.slice(i, i + 6))
let next = 0
await Promise.all([0, 1, 2, 3].map(async () => {
  while (next < chunks.length) {
    const ch = chunks[next++]
    const rows = await sparql(`SELECT ?p ?name ?dob ?club ?start ?num ?pos ?h ?w ?foot ?nat ?cit ?links WHERE {
      VALUES ?club { ${ch.map(c => 'wd:' + c.id).join(' ')} }
      ?p p:P54 ?s. ?s ps:P54 ?club. FILTER NOT EXISTS { ?s pq:P582 ?e }
      ?p wdt:P21 wd:Q6581097; wdt:P569 ?dob; wikibase:sitelinks ?links; rdfs:label ?name. FILTER(LANG(?name)='en')
      FILTER(?dob > '1985-06-01T00:00:00Z'^^xsd:dateTime && ?dob < '2011-01-01T00:00:00Z'^^xsd:dateTime)
      OPTIONAL { ?s pq:P580 ?start } OPTIONAL { ?s pq:P1618 ?num }
      OPTIONAL { ?p wdt:P413 ?po. ?po rdfs:label ?pos. FILTER(LANG(?pos)='en') } OPTIONAL { ?p wdt:P2048 ?h } OPTIONAL { ?p wdt:P2067 ?w }
      OPTIONAL { ?p wdt:P741 ?fo. ?fo rdfs:label ?foot. FILTER(LANG(?foot)='en') }
      OPTIONAL { ?p wdt:P1532 ?na. ?na rdfs:label ?nat. FILTER(LANG(?nat)='en') } OPTIONAL { ?p wdt:P27 ?ci. ?ci rdfs:label ?cit. FILTER(LANG(?cit)='en') } }`)
    for (const r of rows) {
      const k = r.p + '|' + r.club
      const o = raw.get(k) ?? raw.set(k, { id: r.p, club: r.club, name: r.name, dob: r.dob.slice(0, 10), start: '', links: +r.links, pos: new Set(), nat: new Set(), cit: new Set() }).get(k)
      if (r.start && r.start.slice(0, 10) > o.start) o.start = r.start.slice(0, 10)
      if (r.num) o.num = r.num
      if (r.pos) o.pos.add(r.pos)
      if (r.nat) o.nat.add(r.nat)
      if (r.cit) o.cit.add(r.cit)
      if (r.h) { let h = +r.h; if (h < 3) h *= 100; if (h > 150 && h < 215) o.height = Math.round(h) }
      if (r.w && +r.w > 50 && +r.w < 115) o.weight = Math.round(+r.w)
      if (r.foot) o.foot = r.foot
    }
  }
}))

// A player belongs to the club of the most recent club spell, so check every candidate's other spells.
const ids = [...new Set([...raw.values()].map(r => r.id))]
const spells = new Map()
const idChunks = []
for (let i = 0; i < ids.length; i += 250) idChunks.push(ids.slice(i, i + 250))
next = 0
await Promise.all([0, 1, 2, 3].map(async () => {
  while (next < idChunks.length) {
    const ch = idChunks[next++]
    const rows = await sparql(`SELECT ?p ?c ?start ?end ?nt ?caps WHERE { VALUES ?p { ${ch.map(i => 'wd:' + i).join(' ')} } ?p p:P54 ?s. ?s ps:P54 ?c.
      OPTIONAL { ?s pq:P580 ?start } OPTIONAL { ?s pq:P582 ?end } OPTIONAL { ?s pq:P1350 ?caps }
      BIND(EXISTS { ?c wdt:P31/wdt:P279* wd:Q6979593 } AS ?nt) }`)
    for (const r of rows) (spells.get(r.p) ?? spells.set(r.p, []).get(r.p)).push(r)
  }
}))

const POS = [['goalkeeper', 'GK'], ['centre-back', 'CB'], ['sweeper', 'CB'], ['left-back', 'LB'], ['left back', 'LB'], ['right-back', 'RB'], ['right back', 'RB'], ['wing-back', 'WB'], ['full-back', 'FB'], ['fullback', 'FB'],
  ['defensive midfielder', 'DM'], ['attacking midfielder', 'AM'], ['central midfielder', 'CM'], ['left winger', 'LW'], ['right winger', 'RW'], ['winger', 'W'], ['wing half', 'CM'], ['striker', 'ST'], ['centre-forward', 'ST'], ['center forward', 'ST'], ['forward', 'F'], ['defender', 'D'], ['midfielder', 'M']]
const players = [], dropped = { later: 0, stale: 0, noPosition: 0 }
const best = new Map()
for (const r of raw.values()) { const b = best.get(r.id); if (!b || r.start > b.start) best.set(r.id, r) }
for (const r of best.values()) {
  const all = spells.get(r.id) ?? []
  // An open later spell means they have moved on; a finished one is usually a loan they came back from.
  const after = all.filter(s => s.nt !== 'true' && s.c !== r.club && s.start && s.start.slice(0, 10) > (r.start || '0'))
  const age = 2026 - +r.dob.slice(0, 4), joinedAge = +(r.start || '0').slice(0, 4) - +r.dob.slice(0, 4)
  const later = after.some(s => !s.end) || (after.length > 0 && r.links < 22 && age > 23 && r.start < '2022-07-01')
  if (later) { dropped.later++; continue }
  // Old academy spells are often never closed on Wikidata.
  if (!r.start || r.start < '2015-01-01' && r.links < 40 || r.start < '2021-07-01' && joinedAge < 21 && r.links < 24) { dropped.stale++; continue }
  const labels = [...r.pos].map(p => p.toLowerCase())
  const codes = [...new Set(labels.flatMap(l => { const h = POS.find(([k]) => l.includes(k)); return h ? [h[1]] : [] }))]
  if (!codes.length) { dropped.noPosition++; continue }
  const caps = Math.max(0, ...all.filter(s => s.nt === 'true').map(s => +(s.caps ?? 0)))
  const national = all.filter(s => s.nt === 'true').length
  const nats = [...r.nat, ...r.cit].map(n => n.replace('United Kingdom', 'England').replace('Kingdom of the Netherlands', 'Netherlands'))
  players.push({ id: r.id, name: r.name, dob: r.dob, club: r.club, joined: r.start, positions: codes.join('|'), nationality: nats[0] ?? '', nationality2: [...new Set(nats)][1] ?? '', height: r.height, weight: r.weight, foot: r.foot ? (/left/i.test(r.foot) ? 'LEFT' : /right/i.test(r.foot) ? 'RIGHT' : 'BOTH') : '', number: r.num, links: r.links, national_teams: national, caps })
}
players.sort((a, b) => a.club.localeCompare(b.club) || b.links - a.links)
csv('clubs.csv', ['id', 'league', 'country', 'name', 'source_name', 'stadium', 'capacity', 'founded', 'links'], clubs.sort((a, b) => a.league.localeCompare(b.league) || a.name.localeCompare(b.name)))
csv('players.csv', ['id', 'name', 'dob', 'club', 'joined', 'positions', 'nationality', 'nationality2', 'height', 'weight', 'foot', 'number', 'links', 'national_teams', 'caps'], players)
csv('fixtures.csv', ['league', 'round', 'date', 'time', 'home', 'away'], fixtures.map(f => ({ ...f, home: clubs.find(c => c.league === f.league && c.source_name === f.team1)?.id, away: clubs.find(c => c.league === f.league && c.source_name === f.team2)?.id })).sort((a, b) => a.league.localeCompare(b.league) || a.date.localeCompare(b.date)))
fs.writeFileSync(path.join(OUT, 'SOURCE.json'), JSON.stringify({ fetched: new Date().toISOString().slice(0, 10), season: SEASON, sources: [{ name: 'Wikidata', url: 'https://www.wikidata.org', licence: 'CC0-1.0', files: ['clubs.csv', 'players.csv'] }, { name: 'openfootball', url: 'https://github.com/openfootball', licence: 'CC0-1.0', files: ['fixtures.csv'] }] }, null, 2) + '\n')
console.log('dropped', dropped)
for (const c of clubs) { const s = players.filter(p => p.club === c.id); console.log(c.league, c.id, c.name, '| squad', s.length, 'gk', s.filter(p => p.positions.includes('GK')).length, '|', c.stadium, c.capacity) }
