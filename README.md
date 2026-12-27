# Football Director

A football management simulator that runs entirely on your Windows PC, with apps for Android and iOS. Real clubs, real squads, and a match engine that plays every pass, so tactics decide matches through what players do on the pitch.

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
