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
node data\tools\squads.mjs     # squads and picture licences
node data\tools\media.mjs      # downloads the pictures
```

The tools ask slowly and cache answers for a day, because Wikimedia limits anonymous tools. Corrections by hand belong in `data/corrections`. New data reaches new databases only: existing careers keep the world they started with.
