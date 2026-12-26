// Adds the second divisions of Spain, Italy and France to clubs.csv. No free fixture list exists for them, so the game draws up the calendar.
//   node data/tools/add-second-divisions.mjs [write]     then run squads.mjs and media.mjs
// Sources: English Wikipedia season articles (which clubs, grounds, capacities; CC BY-SA 4.0) and Wikidata (founding year; CC0).
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const FILE = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'imports', 'clubs.csv')
const LEAGUES = [['ESP2', 'Spain', '2026–27 Segunda División', 22], ['ITA2', 'Italy', '2026–27 Serie B', 20], ['FRA2', 'France', '2026–27 Ligue 2', 18]]
const get = async url => { for (let t = 1; ; t++) { const r = await fetch(url, { headers: { 'User-Agent': 'football-data-import/0.2' } }); if (r.ok) return r.json(); if (t > 4) throw new Error(r.status + ' ' + url.slice(0, 90)); await new Promise(z => setTimeout(z, 5000 * t)) } }
const wiki = q => get('https://en.wikipedia.org/w/api.php?format=json&redirects=1&' + q)
const link = s => { const m = /\[\[([^\]|]+)(?:\|([^\]]+))?\]\]/.exec(s); return m && { page: m[1].trim(), name: (m[2] ?? m[1]).trim() } }
const cell = v => { const s = String(v ?? ''); return /[",]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s }
const have = new Set(fs.readFileSync(FILE, 'utf8').trim().split('\n').slice(1).map(l => l.split(',')[0]))
const clubs = [], problems = []

for (const [league, country, title, size] of LEAGUES) {
  const text = (await wiki('action=parse&prop=wikitext&page=' + encodeURIComponent(title))).parse.wikitext['*'].replace(/<ref[^>]*\/>|<ref.*?<\/ref>/gs, '').replace(/<!--.*?-->/gs, '')
  // The table of grounds is the one with a capacity column and one row per club.
  const tables = [...text.matchAll(/\{\|[\s\S]*?\n\|\}/g)].map(m => m[0]).filter(t => /capacity/i.test(t))
  const read = t => t.split(/\n\|-[^\n]*/).slice(1).map(r => r.replace(/\|\|/g, '\n|').split(/\n[|!]/).slice(1)).map(r => ({ team: link(r[0] ?? ''), ground: link(r[2] ?? '')?.name, capacity: +(r.slice(3).map(x => x.replace(/\{\{[^|}]*\|/g, '').replace(/style="[^"]*"|align="[^"]*"/g, '').match(/\b\d{1,2},?\d{3}\b/)).find(Boolean)?.[0].replace(',', '') ?? 0) })).filter(r => r.team && r.capacity)
  const rows = tables.map(read).sort((a, b) => Math.abs(a.length - size) - Math.abs(b.length - size))[0] ?? []
  if (rows.length !== size) problems.push(`${league} has ${rows.length} clubs, expected ${size}`)
  const ids = {}
  const r = (await wiki('action=query&prop=pageprops&ppprop=wikibase_item&titles=' + encodeURIComponent(rows.map(x => x.team.page).join('|')))).query
  for (const p of Object.values(r.pages)) ids[p.title] = p.pageprops?.wikibase_item
  const to = Object.fromEntries([...(r.normalized ?? []), ...(r.redirects ?? [])].map(x => [x.from, x.to])), real = t => { while (to[t]) t = to[t]; return t }
  for (const x of rows) clubs.push({ league, country, id: ids[real(x.team.page)], page: real(x.team.page), name: x.team.name, stadium: x.ground, capacity: x.capacity })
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
