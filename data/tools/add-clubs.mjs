// Adds leagues to clubs.csv from their season articles; leagues that are already there are left alone.
//   node data/tools/add-clubs.mjs [write]     then run squads.mjs and media.mjs
// Sources: English Wikipedia season articles (which clubs, grounds, capacities; CC BY-SA 4.0) and Wikidata (founding year; CC0).
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const FILE = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'imports', 'clubs.csv')
const LEAGUES = [['ESP2', 'Spain', '2026–27 Segunda División', 22], ['ITA2', 'Italy', '2026–27 Serie B', 20], ['FRA2', 'France', '2026–27 Ligue 2', 18],
  ['NED1', 'Netherlands', '2026–27 Eredivisie', 18], ['POR1', 'Portugal', '2026–27 Primeira Liga', 18], ['BEL1', 'Belgium', '2026–27 Belgian Pro League', 18], ['TUR1', 'Turkey', '2026–27 Süper Lig', 18],
  ['SCO1', 'Scotland', '2026–27 Scottish Premiership', 12], ['AUT1', 'Austria', '2026–27 Austrian Football Bundesliga', 12], ['SUI1', 'Switzerland', '2026–27 Swiss Super League', 12], ['GRE1', 'Greece', '2026–27 Super League Greece', 14],
  ['DEN1', 'Denmark', '2026–27 Danish Superliga', 12], ['NOR1', 'Norway', '2026 Eliteserien', 16], ['SWE1', 'Sweden', '2026 Allsvenskan', 16], ['POL1', 'Poland', '2026–27 Ekstraklasa', 18], ['CZE1', 'Czech Republic', '2026–27 Czech First League', 16], ['CRO1', 'Croatia', '2026–27 Croatian Football League', 10]]
const get = async url => { for (let t = 1; ; t++) { const r = await fetch(url, { headers: { 'User-Agent': 'football-data-import/0.2' } }); if (r.ok) return r.json(); if (t > 4) throw new Error(r.status + ' ' + url.slice(0, 90)); await new Promise(z => setTimeout(z, 5000 * t)) } }
const wiki = q => get('https://en.wikipedia.org/w/api.php?format=json&redirects=1&' + q)
const FILE_LINK = /\[\[(?:File|Image):/i
const link = s => { if (FILE_LINK.test(s)) return null; const m = /\[\[([^\]|]+)(?:\|([^\]]+))?\]\]/.exec(s); return m && { page: m[1].trim(), name: (m[2] ?? m[1]).trim() } }
const cell = v => { const s = String(v ?? ''); return /[",]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s }
const old = fs.readFileSync(FILE, 'utf8').trim().split('\n').slice(1).map(l => l.split(',')), have = new Set(old.map(l => l[0])), done = new Set(old.map(l => l[1]))
const clubs = [], problems = []

/** Rows of a wiki table with merged cells repeated. */
function grid(table) {
  const rows = [], held = []
  for (const part of table.replace(/^\{\|.*$/m, '').replace(/\n\|\}$/, '').replace(/^\|\+.*$/m, '').split(/\n\|-.*/)) {
    const cells = part.split('\n').flatMap(l => /^\s*!/.test(l) ? l.replace(/^\s*!/, '').split('!!') : /^\s*\|/.test(l) ? l.replace(/^\s*\|/, '').split('||') : [])
    if (!cells.length) continue
    const row = []
    const fill = () => { while (held[row.length]?.left > 0) { held[row.length].left--; row.push(held[row.length].text) } }
    for (const c of cells) {
      fill()
      const m = /^((?:\s*[\w-]+\s*=\s*(?:"[^"]*"|[^\s|"]+))+)\s*\|(.*)$/s.exec(c), span = k => +(new RegExp(k + '\\s*=\\s*"?(\\d+)').exec(m?.[1] ?? '')?.[1] ?? 1), text = (m ? m[2] : c).trim()
      for (let i = 0, n = span('colspan'); i < n; i++) { held[row.length] = { left: span('rowspan') - 1, text }; row.push(text) }
    }
    fill()
    rows.push(row)
  }
  return rows
}
const number = s => +(/\b\d{1,3}(?:,\d{3})+\b|\b\d{4,5}\b/.exec(s ?? '')?.[0].replace(/,/g, '') ?? 0)
const place = s => link(s ?? '')?.name ?? (s ?? '').replace(/\{\{[^}]*\}\}/g, '').trim()

const todo = LEAGUES.filter(l => !done.has(l[0])), pages = {}
if (todo.length) for (const p of (await wiki('action=query&formatversion=2&prop=revisions&rvprop=content&rvslots=main&titles=' + encodeURIComponent(todo.map(l => l[2]).join('|')))).query.pages) pages[p.title] = p.revisions?.[0].slots.main.content ?? ''
for (const [league, country, title, size] of todo) {
  const text = (pages[title] ?? '').replace(/<ref[^>]*\/>|<ref.*?<\/ref>/gs, '').replace(/<!--.*?-->/gs, '')
  // Location maps are drawn with table-like lines of their own.
  const plain = text.replace(/(\|[^|\n]*\|)\{\{Location map\+[\s\S]*?\n\}\}/g, '$1')
  const tables = [...plain.matchAll(/\{\|[\s\S]*?\n\|\}/g)].map(m => m[0]).filter(x => /capacity/i.test(x)).map(grid)
  let rows = []
  for (const g of tables) {
    const col = re => g[0].findIndex(h => re.test(h)), at = [col(/^(team|club)/i), col(/^(stadium|venue|arena|ground)$/i), col(/capacity/i)]
    if (at.every(i => i >= 0)) rows.push(...g.slice(1).map(r => ({ team: link(r[at[0]] ?? ''), ground: place(r[at[1]]), capacity: number(r[at[2]]) })))
    // Sideways: a row of clubs, then their grounds, then the capacities.
    else for (let i = 0; i < g.length; i++) { const cap = g.slice(i + 1, i + 5).find(r => r.every(x => number(x) || !x) && r.some(number)); if (cap && g[i].some(link) && g[i].every(x => link(x) || !x)) { const next = g[i + 1]; g[i].forEach((x, k) => rows.push({ team: link(x), ground: place(next[k]), capacity: number(cap[k]) })); i = g.indexOf(cap) } }
  }
  const seen = new Set()
  rows = rows.filter(r => r.team && r.capacity && !seen.has(r.team.page) && seen.add(r.team.page))
  if (rows.length !== size) problems.push(`${league} has ${rows.length} clubs, expected ${size}`)
  for (const x of rows) clubs.push({ league, country, page: x.team.page, name: x.team.name, stadium: x.ground, capacity: x.capacity })
}
for (let i = 0; i < clubs.length; i += 50) {
  const part = clubs.slice(i, i + 50), r = (await wiki('action=query&prop=pageprops&ppprop=wikibase_item&titles=' + encodeURIComponent(part.map(x => x.page).join('|')))).query
  const ids = Object.fromEntries(Object.values(r.pages).map(p => [p.title, p.pageprops?.wikibase_item])), to = Object.fromEntries([...(r.normalized ?? []), ...(r.redirects ?? [])].map(x => [x.from, x.to]))
  for (const x of part) { while (to[x.page]) x.page = to[x.page]; x.id = ids[x.page] }
}
for (let i = 0; i < clubs.length; i += 50) {
  const e = (await get('https://www.wikidata.org/w/api.php?action=wbgetentities&props=claims|sitelinks&format=json&ids=' + clubs.slice(i, i + 50).map(c => c.id).filter(Boolean).join('|'))).entities
  for (const c of clubs.slice(i, i + 50)) if (e[c.id]) { c.founded = e[c.id].claims.P571?.[0].mainsnak.datavalue?.value.time.slice(1, 5) ?? ''; c.links = Object.keys(e[c.id].sitelinks).length }
}
for (const c of clubs) {
  if (!c.id || !c.stadium) problems.push(`incomplete: ${c.name}`)
  if (have.has(c.id)) problems.push(`${c.name} is already in another league`)
  console.log([c.league, c.id, c.name, c.page, c.stadium, c.capacity, c.founded, c.links].join(' | '))
}
if (new Set(clubs.map(c => c.id)).size !== clubs.length) problems.push('two names share one club')
console.log(problems.length ? 'PROBLEMS\n' + problems.join('\n') : 'no problems')
if (process.argv[2] === 'write' && !problems.length) {
  fs.appendFileSync(FILE, clubs.map(c => [c.id, c.league, c.country, c.name, c.page, c.stadium, c.capacity, c.founded, c.links].map(cell).join(',') + '\n').join(''))
  console.log('written')
}
