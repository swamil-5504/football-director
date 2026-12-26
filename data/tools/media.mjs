// Downloads the freely licensed pictures listed in media.csv into data/media. Existing files are kept, so it can be rerun.
//   node data/tools/media.mjs
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
const root = path.join(path.dirname(fileURLToPath(import.meta.url)), '..'), dir = path.join(root, 'media')
const rows = fs.readFileSync(path.join(root, 'imports/media.csv'), 'utf8').trim().split('\n').slice(1).map(l => l.split(',').slice(0, 3))
for (const k of ['player', 'badge', 'stadium']) fs.mkdirSync(path.join(dir, k), { recursive: true })
let i = 0, got = 0, kept = 0, failed = []
await Promise.all([0, 1].map(async () => {
  while (i < rows.length) {
    const [kind, owner, raw] = rows[i++], url = raw.replace(/^"|"$/g, '')
    const ext = /\.png($|\?)|\.svg/i.test(url) ? 'png' : 'jpg', to = path.join(dir, kind.toLowerCase(), owner + '.' + ext)
    if (fs.existsSync(to)) { kept++; continue }
    for (let t = 1; ; t++) {
      try {
        const r = await fetch(url, { headers: { 'User-Agent': 'football-data-import/0.2' }, signal: AbortSignal.timeout(30000) })
        if (r.status === 429) { await new Promise(z => setTimeout(z, 8000 * t)); throw new Error('429') }
        if (!r.ok || !/^image\//.test(r.headers.get('content-type') ?? '')) throw new Error(String(r.status))
        fs.writeFileSync(to, Buffer.from(await r.arrayBuffer())); got++; break
      } catch (e) { if (t >= 4) { failed.push(owner + ' ' + e.message); break } await new Promise(z => setTimeout(z, 1000 * t)) }
    }
  }
}))
console.log('downloaded', got, 'kept', kept, 'failed', failed.length, failed.slice(0, 8).join('; '))
