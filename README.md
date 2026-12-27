# Football Director

A football management simulator that runs entirely on your Windows PC, with apps for Android and iOS. Real clubs, real squads, and a match engine that plays every pass, so tactics decide matches through what players do on the pitch.

![A live match: players on the pitch, momentum and commentary](docs/screenshots/live-match.png)

## The game

- **Real football world:** 408 real clubs in 24 divisions of 19 countries with more than 11,000 players, domestic cups, the Champions League, Europa League and Conference League, promotion and relegation
- **A match engine that plays every pass:** watch live, see only the key moments, or take an instant result. Change tactics and players during the match, then read why you won or lost
- **Tactics that matter:** 11 formations or your own shape, roles, pressing, tempo, set pieces, and a separate shape for every phase of play
- **Run the club:** transfers and loans with real negotiations, scouting, training, injuries, a youth academy, staff, finances, the dressing room and the press
- **A career with consequences:** the board reviews you every month, warns you, and sacks you if results stay terrible. Rival managers get sacked and hired too
- **Trophy cabinet:** a model of every trophy you win, kept through every change of club
- **Whole seasons at once:** simulate a season and get a review with the final table, trophies, best players and top scorers
- **Play with friends:** two to four managers in one shared world on the same Wi-Fi

| | |
|---|---|
| ![Home screen](docs/screenshots/home.png) Home: next match, table, news | ![Tactics screen](docs/screenshots/tactics.png) Tactics: shape, roles, instructions |
| ![Match report](docs/screenshots/match-report.png) Report: why the match went the way it did | ![Player search](docs/screenshots/transfers.png) Transfers: scouted players show a range, not an exact rating |
| ![League table](docs/screenshots/league-table.png) Competitions: tables, form, European places | ![Season review](docs/screenshots/season-review.png) Season review: final table and trophies |
| ![Trophy cabinet](docs/screenshots/trophy-cabinet.png) Trophy cabinet, filled with an example collection | ![Board reviews](docs/screenshots/board-reviews.png) Career: what the board said at every review |

The screenshots come from a demo career. Player photos, badges and the stadium are from Wikimedia Commons: [picture credits](docs/screenshots/CREDITS.md). This project has no connection to any club, league or player. Ratings, wages and values are the game's own estimates.

## Start

You need Windows 10/11, Docker Desktop, JDK 25 and Node.js 22 or newer.

```powershell
git clone https://github.com/swamil-5504/football-director.git
cd football-director
powershell -ExecutionPolicy Bypass -File .\start.ps1
```

Then open http://localhost:5173. The first start imports the football database. About 2,500 pictures are downloaded in the background, slowly, because Wikimedia limits the speed; you can play meanwhile, and an interrupted download continues at the next start. Close with Ctrl+C. Your careers stay in the database.

**On a phone:** the same game runs as an Android and an iOS app. Start `friends.ps1` instead and follow [Android and iOS](docs/mobile.md).

Starting the parts by hand, each in its own terminal:

```powershell
docker compose up -d --wait
cd backend;  .\gradlew.bat :app:bootRun
cd frontend; npm install; npm run dev
```

## Test

```powershell
cd backend;  .\gradlew.bat check     # engines, competitions, playable loop, a whole season (several minutes)
cd frontend; npm test; npm run lint; npm run build
```

The backend tests use their own databases on the same PostgreSQL server and never touch your careers. Measuring the engine:

```powershell
cd backend
.\gradlew.bat :sim-lab:run -PmainClass=director.lab.Realism --args="400 0"
```

## Where things are

| Folder | Contents |
|---|---|
| `backend/game-domain` | Players, attributes, roles, tactics |
| `backend/tactical-engine` | Turns a tactic into positions, movement and understanding |
| `backend/match-engine` | Plays a match, event by event |
| `backend/analytics-engine` | Statistics, xG, explanations and commentary from events |
| `backend/world-engine` | Competitions, squads, AI managers, training, dressing room |
| `backend/sim-lab` | Repeated simulated matches that check the engine |
| `backend/app` | Spring Boot: database, careers, REST API |
| `frontend` | React interface |
| `data` | Imported football data, corrections and the import tools |
| `docs` | How it works |

Documentation: [architecture](docs/architecture.md), [match engine](docs/match-engine.md), [tactics](docs/tactics.md), [database](docs/database.md), [API](docs/api.md), [Android and iOS](docs/mobile.md), [data and licences](docs/data.md), [progress and known limits](docs/progress.md).
