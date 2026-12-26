# Architecture

A modular monolith: one Java process, one PostgreSQL database, one browser app.

```
browser (5173) --REST--> app (8080, Spring) --> world-engine --> analytics-engine
                          |                      match-engine --> tactical-engine --> game-domain
                          +--> PostgreSQL (127.0.0.1:5433, Docker)
```

- The engines are plain Java. The Gradle task `checkEnginePurity` fails the build if one depends on Spring or the database.
- **tactical-engine** answers "where should each player want to be, and how should they behave, in this phase?" It knows nothing about the ball or the score.
- **match-engine** moves 22 players and the ball in small time steps, asks the tactical engine for targets, and resolves passes, duels and shots. It returns events, never table points.
- **world-engine** decides who plays, keeps competitions, ranks tables, and trains players.
- **app** loads state, calls engines, and stores results in transactions. It is the only authority on game state; the browser calculates nothing about football.

## A result becomes official

1. The match engine returns a finished match with its events.
2. `MatchdayService` stores statistics and events.
3. `ResultService` checks the fixture, season and clubs, then stores one result row per fixture (the fixture id is the primary key, so a second result cannot exist).
4. The table is recalculated from all results. Points are never added to a running total, so repeats and corrections cannot count twice.
5. All of this is one transaction with a lock on the season.

## Live matches

A live match is stored as its inputs, your decisions and the number of steps played. The engine is deterministic for a seed, so after a restart the same match is rebuilt and continues.
