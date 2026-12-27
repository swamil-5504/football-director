// Current squads from English Wikipedia (CC BY-SA 4.0), joined to Wikidata facts (CC0). Run after fetch.mjs:
//   node data/tools/squads.mjs
// Writes players.csv and media.csv (which picture belongs to whom, with author and licence). media.mjs downloads the files.
import { createHash } from 'node:crypto'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const OUT = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'imports')
const sleep = ms => new Promise(r => setTimeout(r, ms))
// Answers are cached for a day in data/.cache, so an interrupted run continues where it stopped.
const CACHE = path.join(OUT, '..', '.cache')
fs.mkdirSync(CACHE, { recursive: true })
let asked = 0
async function get(url, opts = {}, tries = 12) {
  const file = path.join(CACHE, createHash('sha1').update(url + (opts.body ?? '')).digest('hex') + '.json')
  if (fs.existsSync(file) && Date.now() - fs.statSync(file).mtimeMs < 864e5) return JSON.parse(fs.readFileSync(file, 'utf8'))
  for (let i = 1; ; i++) {
    let wait = 3000 * i
    try {
      const r = await fetch(url, { ...opts, signal: AbortSignal.timeout(58000), headers: { 'User-Agent': 'football-data-import/0.2', ...(opts.headers ?? {}) } })
      if (r.ok) { const j = await r.json(); fs.writeFileSync(file, JSON.stringify(j)); if (++asked % 10 === 0) console.log(asked, 'answers'); return j }
      if (r.status === 429) wait = 1000 * (+(r.headers.get('retry-after') ?? 0) + 2 || 60)
      throw new Error(`${r.status} for ${url.slice(0, 120)}`)
    } catch (e) { if (i >= tries) throw e; await sleep(wait) }
  }
}
// One request at a time, well apart: these are shared, donated servers with a low limit for anonymous tools.
let queue = Promise.resolve()
const inTurn = f => { const r = queue.then(async () => { const n = asked, v = await f(); if (asked > n) await sleep(1500); return v }); queue = r.catch(() => {}); return r }
const api = (host, p) => inTurn(() => get(`https://${host}/w/api.php?` + new URLSearchParams({ format: 'json', formatversion: '2', ...p })))
const sparql = async q => (await get('https://query.wikidata.org/sparql', { method: 'POST', headers: { Accept: 'application/sparql-results+json', 'Content-Type': 'application/x-www-form-urlencoded' }, body: 'query=' + encodeURIComponent(q) }))
  .results.bindings.map(b => Object.fromEntries(Object.entries(b).map(([k, v]) => [k, v.value.replace('http://www.wikidata.org/entity/', '')])))
async function pool(items, n, f) { let i = 0; await Promise.all(Array.from({ length: n }, async () => { while (i < items.length) await f(items[i++]) })) }
const chunk = (a, n) => Array.from({ length: Math.ceil(a.length / n) }, (_, i) => a.slice(i * n, i * n + n))
const csv = (file, cols, rows) => fs.writeFileSync(path.join(OUT, file), [cols.join(','), ...rows.map(r => cols.map(c => { const v = String(r[c] ?? '').replace(/\s+/g, ' '); return /[",]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v }).join(','))].join('\n') + '\n')
const readCsv = f => { const [h, ...l] = fs.readFileSync(path.join(OUT, f), 'utf8').trim().split('\n').map(x => [...x.matchAll(/("(?:[^"]|"")*"|[^,]*)(,|$)/g)].slice(0, -1).map(m => m[1].replace(/^"|"$/g, '').replace(/""/g, '"'))); return l.map(r => Object.fromEntries(h.map((k, i) => [k, r[i] ?? '']))) }

const clubs = readCsv('clubs.csv')
console.log(clubs.length, 'clubs')

// 1. Club articles, stadium pictures and logos
const ent = new Map()
const entities = async (ids, props = 'claims|labels|sitelinks') => pool(chunk([...new Set(ids)].filter(i => !ent.has(i)), 50), 3, async c => {
  const r = await api('www.wikidata.org', { action: 'wbgetentities', ids: c.join('|'), props, languages: 'en|mul|de' })
  for (const [k, v] of Object.entries(r.entities ?? {})) ent.set(k, v)
})
const val = (e, p) => (e?.claims?.[p] ?? []).filter(s => s.rank !== 'deprecated').sort((a, b) => (b.rank === 'preferred') - (a.rank === 'preferred')).map(s => s.mainsnak.datavalue?.value).filter(v => v !== undefined)
await entities(clubs.map(c => c.id))
const venueOf = Object.fromEntries((await sparql(`SELECT ?c ?v ?l WHERE { VALUES ?c { ${clubs.map(c => 'wd:' + c.id).join(' ')} } ?c wdt:P115 ?v. ?v rdfs:label ?l. FILTER(LANG(?l)='en') }`)).filter(r => clubs.find(c => c.id === r.c).stadium === r.l).map(r => [r.c, r.v]))
await entities(Object.values(venueOf))

// 2. Squad lists
const strip = s => s.replace(/<ref[^>]*\/>/g, '').replace(/<ref[\s\S]*?<\/ref>/g, '').replace(/<!--[\s\S]*?-->/g, '')
const squads = []
const text = new Map()
await pool(chunk(clubs, 8), 3, async cs => {
  const byTitle = new Map(cs.map(c => [ent.get(c.id).sitelinks.enwiki.title, c]))
  const r = await api('en.wikipedia.org', { action: 'query', prop: 'revisions', rvprop: 'content', rvslots: 'main', redirects: '1', titles: [...byTitle.keys()].join('|') })
  const back = Object.fromEntries((r.query.redirects ?? []).map(x => [x.to, x.from]))
  for (const p of r.query.pages) { const c = byTitle.get(p.title) ?? byTitle.get(back[p.title]); if (c && p.revisions) text.set(c.id, p.revisions[0].slots.main.content) }
})
for (const c of clubs) {
  const t = strip(text.get(c.id) ?? '')
  // Walk the article; every player belongs to the heading above.
  let head = '', skip = false
  const seen = new Set()
  for (const m of t.matchAll(/^(=+)\s*(.*?)\s*=+\s*$|\{\{\s*(?:fs player|football squad player|fs2 player)\s*\|((?:[^{}]|\{\{(?:[^{}]|\{\{[^{}]*\}\})*\}\})*)\}\}/gim)) {
    if (m[1]) { head = m[2]; skip = /loan|under[- ]?\d|u-?\d\d|academy|reserve|youth|women|ladies|former|retired|notable|development|amateur|junior|\bII\b|hall of fame|other players|team of/i.test(head); continue }
    if (skip) continue
    const body = m[3]
    const field = k => { const x = body.match(new RegExp(`(?:^|\\|)\\s*${k}\\s*=\\s*((?:\\[\\[[^\\]]*\\]\\]|\\{\\{(?:[^{}]|\\{\\{[^{}]*\\}\\})*\\}\\}|[^|\\[{])*)`, 'i')); return x ? x[1].trim() : '' }
    const nm = field('name'), l = nm.match(/\[\[([^\]|]+)(?:\|([^\]]+))?\]\]/)
    const name = (l ? l[2] ?? l[1].replace(/\s*\(.*\)$/, '') : nm.replace(/\{\{[^}]*\}\}|\[\[|\]\]|'''?/g, '')).replace(/\{\{[^}]*\}\}/g, '').trim()
    if (!name || seen.has(name)) continue
    if (/loan (to|at)/i.test(field('other'))) continue
    seen.add(name)
    squads.push({ club: c.id, league: c.league, title: l?.[1]?.split('#')[0], name, number: field('no').replace(/\D/g, ''), pos: field('pos').toUpperCase().slice(0, 2), nat: field('nat') })
  }
}
const short = clubs.filter(c => squads.filter(s => s.club === c.id).length < 18).map(c => c.name + ':' + squads.filter(s => s.club === c.id).length)
console.log(squads.length, 'squad places; clubs with fewer than 18:', short.join(', ') || 'none')

// 3. Articles to Wikidata items
const item = new Map()
await pool(chunk([...new Set(squads.map(s => s.title).filter(Boolean))], 50), 3, async ts => {
  const r = await api('en.wikipedia.org', { action: 'query', prop: 'pageprops', ppprop: 'wikibase_item', redirects: '1', titles: ts.join('|') })
  const next = Object.fromEntries([...(r.query.normalized ?? []), ...(r.query.redirects ?? [])].map(x => [x.from, x.to]))
  const id = Object.fromEntries(r.query.pages.filter(p => p.pageprops).map(p => [p.title, p.pageprops.wikibase_item]))
  for (const t of ts) { let x = t; for (let i = 0; i < 4 && next[x]; i++) x = next[x]; if (id[x]) item.set(t, id[x]) }
})
for (const s of squads) s.id = item.get(s.title)
await entities(squads.map(s => s.id).filter(Boolean))
console.log(item.size, 'players matched to Wikidata')

const POS = [['goalkeeper', 'GK'], ['centre-back', 'CB'], ['center-back', 'CB'], ['sweeper', 'CB'], ['left-back', 'LB'], ['left back', 'LB'], ['right-back', 'RB'], ['right back', 'RB'], ['wing-back', 'WB'], ['full-back', 'FB'], ['fullback', 'FB'], ['defensive midfielder', 'DM'], ['attacking midfielder', 'AM'],
  ['central midfielder', 'CM'], ['left winger', 'LW'], ['right winger', 'RW'], ['winger', 'W'], ['striker', 'ST'], ['centre-forward', 'ST'], ['center forward', 'ST'], ['centre forward', 'ST'], ['forward', 'F'], ['defender', 'D'], ['midfielder', 'M']]
const labelIds = [...new Set(squads.filter(s => s.id).flatMap(s => { const e = ent.get(s.id); return [...val(e, 'P413'), ...val(e, 'P741'), ...val(e, 'P27'), ...val(e, 'P1532')].map(v => v.id) }))]
const label = new Map()
await pool(chunk(labelIds, 50), 3, async c => { const r = await api('www.wikidata.org', { action: 'wbgetentities', ids: c.join('|'), props: 'labels', languages: 'en' }); for (const [k, v] of Object.entries(r.entities)) label.set(k, v.labels?.en?.value ?? '') })
// Checked by eye: Wikidata's "logo" is a wordmark (Liverpool, Roma), a photo (Middlesbrough, Strasbourg), a flag (Braunschweig, Sampdoria), unreadable on dark (Metz), another club's (Lazio) or an old one (Brest).
const NOT_A_BADGE = new Set(['Q1130849', 'Q18661', 'Q154053', 'Q2739', 'Q2609', 'Q126334', 'Q218372', 'Q1457', 'Q221525'])

// Country codes used in the squad lists, including a few common variants.
const fifa = Object.fromEntries(`AFG Afghanistan;ALB Albania;ALG Algeria;ANG Angola;ARG Argentina;ARM Armenia;ATG Antigua and Barbuda;AUS Australia;AUT Austria;AZE Azerbaijan;BAN Bangladesh;BDI Burundi;BEL Belgium;BEN Benin;BER Bermuda;BFA Burkina Faso;BIH Bosnia and Herzegovina;BLR Belarus;BOL Bolivia;BRA Brazil;BRB Barbados;BUL Bulgaria;CAN Canada;CGO Congo;CHI Chile;CHN China;CIV Ivory Coast;CMR Cameroon;COD DR Congo;COL Colombia;COM Comoros;CPV Cape Verde;CRC Costa Rica;CRO Croatia;CTA Central African Republic;CUB Cuba;CUW Curaçao;CYP Cyprus;CZE Czech Republic;DEN Denmark;DNK Denmark;DEU Germany;DOM Dominican Republic;ECU Ecuador;EGY Egypt;ENG England;EQG Equatorial Guinea;ERI Eritrea;ESP Spain;EST Estonia;ETH Ethiopia;FIJ Fiji;FIN Finland;FRA France;FRO Faroe Islands;GAB Gabon;GAM Gambia;GEO Georgia;GER Germany;GHA Ghana;GLP Guadeloupe;GNB Guinea-Bissau;GRE Greece;GRN Grenada;GUI Guinea;GUY Guyana;HAI Haiti;HON Honduras;HUN Hungary;IDN Indonesia;IND India;IRE Ireland;IRL Ireland;IRN Iran;IRQ Iraq;ISL Iceland;ISR Israel;ITA Italy;JAM Jamaica;JAP Japan;JPN Japan;JOR Jordan;KAZ Kazakhstan;KEN Kenya;KOR South Korea;KOS Kosovo;KVX Kosovo;LBN Lebanon;LBR Liberia;LBY Libya;LCA Saint Lucia;LIT Lithuania;LTU Lithuania;LUX Luxembourg;LVA Latvia;MAD Madagascar;MAR Morocco;MAS Malaysia;MDA Moldova;MEX Mexico;MKD North Macedonia;MLI Mali;MLT Malta;MNE Montenegro;MOZ Mozambique;MSR Montserrat;MTN Mauritania;MTQ Martinique;MWI Malawi;NAM Namibia;NED Netherlands;NGA Nigeria;NGR Nigeria;NIG Niger;NIR Northern Ireland;NOR Norway;NZL New Zealand;PAN Panama;PAR Paraguay;PER Peru;PHI Philippines;PLE Palestine;POL Poland;POR Portugal;QAT Qatar;ROU Romania;RSA South Africa;RUS Russia;RWA Rwanda;SCO Scotland;SEN Senegal;SER Serbia;SRB Serbia;SGP Singapore;SKN Saint Kitts and Nevis;SLE Sierra Leone;SLV El Salvador;SUD Sudan;SUI Switzerland;SUR Suriname;SVK Slovakia;SVN Slovenia;SWE Sweden;SYR Syria;TAN Tanzania;THA Thailand;TOG Togo;TGO Togo;TRI Trinidad and Tobago;TUN Tunisia;TUR Turkey;UGA Uganda;UKR Ukraine;URU Uruguay;USA United States;UZB Uzbekistan;VEN Venezuela;WAL Wales;ZAM Zambia;ZIM Zimbabwe`.split(';').map(x => [x.slice(0, 3), x.slice(4)]))
const tidy = n => (n ?? '').replace('Kingdom of the Netherlands', 'Netherlands').replace('Kingdom of Denmark', 'Denmark').replace('Republic of Ireland', 'Ireland').replace('The Gambia', 'Gambia').replace('Czechia', 'Czech Republic').replace('Türkiye', 'Turkey').replace("People's Republic of China", 'China')
const caps = new Map()
await pool(chunk([...new Set(squads.map(s => s.id).filter(Boolean))], 300), 3, async c => {
  for (const r of await sparql(`SELECT ?p (MAX(?n) AS ?caps) WHERE { VALUES ?p { ${c.map(i => 'wd:' + i).join(' ')} } ?p p:P54 ?s. ?s ps:P54 ?t; pq:P1350 ?n. ?t wdt:P31/wdt:P279* wd:Q6979593 } GROUP BY ?p`)) caps.set(r.p, +r.caps)
})

const players = [], media = [], used = new Set()
let undated = 0
for (const s of squads) {
  const e = s.id && !used.has(s.id) ? ent.get(s.id) : null
  if (s.id && used.has(s.id)) continue // listed by two clubs: the first (usually the borrowing club) keeps him
  if (s.id) used.add(s.id)
  const dob = val(e, 'P569').find(v => v.precision >= 9)
  const named = val(e, 'P413').map(v => (label.get(v.id) ?? '').toLowerCase()).flatMap(l => { const h = POS.find(([k]) => l.includes(k)); return h ? [h[1]] : [] })
  const broad = { GK: 'GK', DF: 'D', MF: 'M', FW: 'F' }[s.pos]
  const fits = { GK: ['GK'], DF: ['CB', 'LB', 'RB', 'WB', 'FB', 'DM', 'D'], MF: ['DM', 'CM', 'AM', 'LW', 'RW', 'W', 'M', 'LB', 'RB'], FW: ['AM', 'LW', 'RW', 'W', 'ST', 'F'] }[s.pos] ?? []
  // The squad list says what he plays now; Wikidata adds detail where it agrees.
  let codes = [...new Set(named)].filter(c => fits.includes(c) && c.length > 1)
  if (!codes.length) codes = broad ? [broad] : [...new Set(named)]
  if (!codes.length) continue
  const joined = (e?.claims?.P54 ?? []).filter(x => x.mainsnak.datavalue?.value.id === s.club && !x.qualifiers?.P582).map(x => x.qualifiers?.P580?.[0]?.datavalue?.value.time?.slice(1, 11).replace(/-00/g, '-01')).filter(Boolean).sort().at(-1) ?? ''
  let h = +(val(e, 'P2048')[0]?.amount ?? 0); if (h && h < 3) h *= 100
  const w = +(val(e, 'P2067')[0]?.amount ?? 0)
  const foot = label.get(val(e, 'P741')[0]?.id) ?? ''
  const nat = tidy(fifa[s.nat.toUpperCase()] ?? (s.nat.length > 3 ? s.nat : '')) || tidy(label.get([...val(e, 'P1532'), ...val(e, 'P27')][0]?.id))
  const second = [...val(e, 'P27'), ...val(e, 'P1532')].map(v => tidy(label.get(v.id))).find(n => n && n !== nat && !(n === 'United Kingdom'))
  if (!dob) undated++
  const id = s.id ?? 'wp-' + s.club + '-' + s.name.normalize('NFD').replace(/[^A-Za-z]+/g, '-').toLowerCase()
  players.push({ id, name: s.name, dob: dob ? dob.time.slice(1, 11).replace(/-00/g, '-01') : '', club: s.club, joined, positions: codes.join('|'), nationality: nat, nationality2: second, height: h > 150 && h < 215 ? Math.round(h) : '', weight: w > 50 && w < 115 ? Math.round(w) : '',
    foot: /left/i.test(foot) ? 'LEFT' : /right/i.test(foot) ? 'RIGHT' : foot ? 'BOTH' : '', number: s.number, links: Object.keys(e?.sitelinks ?? {}).filter(k => k.endsWith('wiki')).length, caps: caps.get(s.id) ?? 0, article: s.title ?? '' })
  const pic = val(e, 'P18')[0]
  if (pic) media.push({ kind: 'PLAYER', owner: id, file: pic })
}
for (const c of clubs) {
  const logo = val(ent.get(c.id), 'P154').at(-1), ground = val(ent.get(venueOf[c.id]), 'P18')[0]
  if (logo && !NOT_A_BADGE.has(c.id)) media.push({ kind: 'BADGE', owner: c.id, file: logo })
  if (ground) media.push({ kind: 'STADIUM', owner: c.id, file: ground })
}

// 4. Licence and author of every picture, straight from Wikimedia Commons
const plain = s => (s ?? '').replace(/<[^>]+>/g, '').replace(/&amp;/g, '&').replace(/&#0?39;|&quot;/g, "'").replace(/\s+/g, ' ').trim()
await pool([330, 1280].flatMap(w => chunk(media.filter(m => (m.kind === 'STADIUM') === (w === 1280)), 50).map(c => [w, c])), 3, async ([w, c]) => {
  const r = await api('commons.wikimedia.org', { action: 'query', prop: 'imageinfo', iiprop: 'url|extmetadata', iiurlwidth: String(w), iiextmetadatafilter: 'Artist|LicenseShortName|LicenseUrl|NonFree', titles: c.map(m => 'File:' + m.file).join('|') })
  const norm = Object.fromEntries((r.query.normalized ?? []).map(x => [x.from, x.to])), pages = Object.fromEntries(r.query.pages.map(p => [p.title, p]))
  for (const m of c) {
    const i = pages[norm['File:' + m.file] ?? 'File:' + m.file]?.imageinfo?.[0], x = i?.extmetadata
    if (!i || !x?.LicenseShortName) continue
    Object.assign(m, { url: i.thumburl ?? i.url, page: i.descriptionurl, author: plain(x.Artist?.value).slice(0, 160) || 'Unknown', licence: plain(x.LicenseShortName.value), licence_url: x.LicenseUrl?.value ?? '', nonfree: x.NonFree?.value })
  }
})
const free = media.filter(m => m.url && !m.nonfree && /^(cc|public domain|pd|no restrictions|ogl|fal|gfdl|attribution|copyrighted free use)/i.test(m.licence))
// Youngsters without an article of their own are only listed where the first team is small.
const known = Object.groupBy(players.filter(p => p.article), p => p.club)
for (let i = players.length - 1; i >= 0; i--) if (!players[i].article && known[players[i].club]?.length >= 24) players.splice(i, 1)
players.sort((a, b) => a.club.localeCompare(b.club) || b.links - a.links)
// Some articles also list a reserve team. Keep the 34 best known, among them three goalkeepers.
const LARGEST = 34
for (const c of clubs) {
  const all = players.filter(p => p.club === c.id)
  if (all.length <= LARGEST) continue
  const keepers = all.filter(p => p.positions.includes('GK')).slice(0, 3), rest = all.filter(p => !keepers.includes(p)).slice(0, LARGEST - keepers.length)
  for (const p of all) if (!keepers.includes(p) && !rest.includes(p)) { players.splice(players.indexOf(p), 1); const i = free.findIndex(m => m.kind === 'PLAYER' && m.owner === p.id); if (i >= 0) free.splice(i, 1) }
}
csv('players.csv', ['id', 'name', 'dob', 'club', 'joined', 'positions', 'nationality', 'nationality2', 'height', 'weight', 'foot', 'number', 'links', 'caps', 'article'], players)
csv('media.csv', ['kind', 'owner', 'url', 'page', 'author', 'licence', 'licence_url'], free)
const src = JSON.parse(fs.readFileSync(path.join(OUT, 'SOURCE.json'), 'utf8'))
src.fetched = new Date().toISOString().slice(0, 10)
src.sources = [{ name: 'Wikidata', url: 'https://www.wikidata.org', licence: 'CC0-1.0', files: ['clubs.csv', 'players.csv'] }, { name: 'English Wikipedia (squad lists)', url: 'https://en.wikipedia.org', licence: 'CC BY-SA 4.0', files: ['players.csv'] },
  { name: 'Wikimedia Commons (pictures)', url: 'https://commons.wikimedia.org', licence: 'Per file, see the credits', files: ['media.csv'] }, src.sources.find(s => s.name === 'openfootball')]
fs.writeFileSync(path.join(OUT, 'SOURCE.json'), JSON.stringify(src, null, 2) + '\n')
const per = k => { const n = clubs.filter(c => c.league === k).map(c => players.filter(p => p.club === c.id).length); return `${k} ${Math.min(...n)}-${Math.max(...n)}` }
console.log(players.length, 'players,', undated, 'without a date of birth;', [...new Set(clubs.map(c => c.league))].map(per).join(', '))
console.log('pictures:', ['PLAYER', 'BADGE', 'STADIUM'].map(k => `${k} ${free.filter(m => m.kind === k).length}`).join(', '), '| not free:', media.length - free.length)
console.log('licences', Object.entries(Object.groupBy(free, m => m.licence)).map(([k, v]) => k + ':' + v.length).sort().join(', '))
