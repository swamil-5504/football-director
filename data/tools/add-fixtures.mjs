// Adds the published fixture lists of leagues whose clubs came from add-clubs.mjs.
//   node data/tools/add-fixtures.mjs [write]
// Source: openfootball (CC0).
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const OUT = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'imports'), read = f => fs.readFileSync(path.join(OUT, f), 'utf8').trim().split('\n').slice(1).map(l => l.split(','))
const plain = s => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/-/g, ' ').replace(/[^a-z ]/g, '').replace(/\b(sport lisboa e|clube de portugal|sporting clube de(?= braga)|af|rotterdam|tilburg|leeuwarden|tilburg|de guimaraes|guimaraes|fc|cf|cs|cd|sc|sbv|afc|gd|ac)\b/g, ' ').replace(/\s+/g, ' ').trim()
const clubs = read('clubs.csv'), done = new Set(read('fixtures.csv').map(l => l[0])), rows = [], problems = []
for (const [league, file] of [['NED1', 'nl.1'], ['POR1', 'pt.1']]) if (!done.has(league)) {
  const { matches } = await (await fetch(`https://raw.githubusercontent.com/openfootball/football.json/master/2026-27/${file}.json`, { headers: { 'User-Agent': 'football-data-import/0.2' } })).json()
  const mine = clubs.filter(c => c[1] === league), id = {}
  for (const n of new Set(matches.map(m => m.team1))) {
    const hit = mine.filter(c => plain(c[3]) === plain(n) || plain(n) !== '' && plain(c[3]).split(' ').some(w => w.length > 3 && plain(n).split(' ').includes(w)) || plain(n) === plain(c[3]).replace(/ cp$/, ''))
    const exact = hit.filter(c => plain(c[3]) === plain(n)), one = exact.length === 1 ? exact : hit
    if (one.length !== 1) problems.push(`${n}: ${one.map(c => c[3]).join(' or ') || 'nobody'}`); else id[n] = one[0][0]
    console.log(league, n, '=', one.map(c => c[3]).join('|'))
  }
  if (new Set(Object.values(id)).size !== mine.length) problems.push(league + ' does not cover every club once')
  for (const m of matches) rows.push([league, String(m.round).replace(/\D/g, ''), m.date, m.time ?? '20:00', id[m.team1], id[m.team2]])
}
console.log(problems.length ? 'PROBLEMS\n' + problems.join('\n') : 'no problems', rows.length)
if (process.argv[2] === 'write' && !problems.length && rows.length) fs.appendFileSync(path.join(OUT, 'fixtures.csv'), rows.map(r => r.join(',') + '\n').join(''))
