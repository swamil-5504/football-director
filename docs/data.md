# Data and licences

| Source | Used for | Licence |
|---|---|---|
| Wikidata | Clubs, dates of birth, height, foot, positions, caps | CC0 |
| English Wikipedia | Current squads, shirt numbers, nationality | CC BY-SA 4.0 |
| Wikimedia Commons | Player photos, stadiums, badges | Per file, shown under "Data and credits" |
| openfootball | 2026/27 fixtures | CC0 |

Pictures are used only when Commons lists a free licence, and the author, licence and original page are stored and shown. Most club badges are not freely licensed, so those clubs get a drawn shield in their colours. A badge may still be a trademark: do not use these files to suggest an official connection.

Attributes, ability, potential, wages, contracts and values are **estimates** made by the game. The interface labels them. A player listed without a date of birth gets an estimated age.

## Refresh

```powershell
node data\tools\fetch.mjs      # clubs and fixtures
node data\tools\add-leagues.mjs write   # clubs and fixtures of Spain, Italy and France; shows matches to check without "write"
node data\tools\add-clubs.mjs write     # clubs of the other leagues, from their season articles
node data\tools\add-fixtures.mjs write  # published fixtures of the Netherlands and Portugal
node data\tools\squads.mjs     # squads and picture licences
node data\tools\media.mjs      # downloads the pictures
```

The tools ask slowly and cache answers for a day, because Wikimedia limits anonymous tools. Corrections by hand belong in `data/corrections`. `data/corrections/europe-2026.csv` lists the clubs in the first European season. The real entrants of the five countries are marked, and so are the four clubs that fill places of other countries.

After adding leagues or clubs, raise `EDITION` in `ReferenceImport`. New data reaches a database only while it holds no career: existing careers keep the world they started with.
