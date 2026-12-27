# API

Base address `http://localhost:8080/api`. Errors are `{status, title, detail}`, and `detail` is written for the player. The server listens on this PC only and rejects other origins.

| Area | Endpoints |
|---|---|
| Start | `GET /meta`, `/clubs`, `/media`, `/media/credits`; `GET, POST /careers`; `GET, DELETE /careers/{id}`; `POST /careers/{id}/open` |
| Time | `POST /careers/{id}/advance` with `{step: DAY, WEEK, NEXT_MATCH or SEASON_END}` |
| Club | `GET /careers/{id}/portal`, `/squad?club=`, `/players/{playerId}`, `/fixtures?club=`, `/opposition/{fixtureId}` |
| Tactics | `GET, POST /careers/{id}/tactics`; `PUT, DELETE .../{tacticId}`; `POST .../{tacticId}/activate`, `.../preview`, `.../auto-pick`; `GET .../lineup` |
| Live match | `GET /careers/{id}/live`; `POST .../live/start`, `/advance`, `/tactic`, `/substitution`, `/finish`; `POST /careers/{id}/fixtures/{fixtureId}/instant` |
| Report | `GET /matches/{fixtureId}` |
| Training | `GET /careers/{id}/training`; `PUT, DELETE .../days/{date}`; `PUT .../players/{playerId}` |
| Dressing room | `GET /careers/{id}/dressing-room`; `POST .../talks` |
| Scouting | `GET /careers/{id}/scouting/{fixtureId}`; `PUT .../plan`; `GET .../review` after the match |
| Recruitment | `GET /careers/{id}/recruitment`; `PUT .../scouts/{staffId}/search`; `PUT .../scouts/{staffId}/player/{playerId}`; `DELETE .../scouts/{staffId}/assignment`; `DELETE .../reports/{playerId}` |
| Set pieces | `GET, PUT /careers/{id}/set-pieces` |
| Transfers | `GET /careers/{id}/market`, `/market/players?name&position&minAge&maxAge&minAbility&minPotential&maxValue&listed&free`, `/market/players/{playerId}`; `POST .../bids`, `.../deals/{dealId}/terms`, `.../deals/{dealId}/reply`, `.../loans/{playerId}/recall`; `DELETE .../deals/{dealId}`; `PUT .../listings/{playerId}` |
| Contracts and money | `GET, POST /careers/{id}/contracts/{playerId}`; `GET /careers/{id}/finances`; `GET, PUT /careers/{id}/registration` |
| Your job | `GET /careers/{id}/job` with the board's reviews, `/trophies`, `/vacancies`; `POST .../vacancies/{clubId}/application`, `.../acceptance` |
| Managers | `GET /careers/{id}/managers`, `/managers/{managerId}/history`, `/managers/plans/{fixtureId}`, `/clubs/{clubId}/identity`, `/trends` |
| Press and supporters | `GET /careers/{id}/press` (204 when no press conference is due), `/journalists`, `/supporters`; `POST .../press/{pressId}` with the answers; `PUT .../supporters/ticket` |
| Staff | `GET /careers/{id}/staff`; `POST .../staff/{staffId}/offer` with `{wage, years}`, answered by `ACCEPT`, `WANTS_MORE` or `REFUSES`; `DELETE .../staff/{staffId}` ends a contract against a settlement |
| Analytics | `GET /careers/{id}/analytics/team`, `/players`, `/compare`, `/maps` |
| Competitions | `GET /competitions?careerId=`, `/competitions/{id}`, `/competitions/{id}/seasons?careerId=` |
| Seasons | `GET /seasons/{id}/table`, `/table/home`, `/table/away`, `/table/form?last=`, `/fixtures`, `/results`, `/matchdays`, `/top-scorers`, `/top-assists`, `/race`, `/qualification`, `/promotion-relegation`, `/history`, `/teams`, `/players` |
| Clubs | `GET /clubs/{id}/competition-history?careerId=`, `/clubs/{id}/season-statistics?seasonId=` |

Official decisions change records, so each needs the header `X-Official-Decision: confirmed`: `POST /fixtures/{id}/result`, `/postpone`, `/cancel`, `/abandon`; `POST /seasons/{id}/points-adjustments`, `/complete`; `POST /points-adjustments/{id}/status`; `POST /competitions/{id}/generate-fixtures?careerId=`.
