# Database

PostgreSQL 18 with Flyway migrations in `backend/app/src/main/resources/db/migration`. Never edit a migration that has been released; add the next number.

| Group | Tables |
|---|---|
| Reference, shared by all careers | `club`, `player`, `competition`, `initial_entry`, `initial_fixture`, `data_source`, `media`, `competition_officiating`, `reference_edition` |
| Career state | `career`, `career_player`, `user_tactic`, `live_match`, `news`, `training_choice`, `training_log`, `tactic_understanding`, `bond`, `dressing_event`, `match_plan`, `set_piece_plan`, `club_state` |
| Managers, media and staff | `manager`, `manager_history`, `board_review`, `vacancy`, `tactical_trend`, `journalist`, `press_conference`, `staff` |
| Market and money | `deal`, `loan`, `rumour`, `agent`, `agent_club`, `club_finance`, `ledger`, `payment_due`, `competition_registration_rules` |
| Competitions | `competition_season`, `competition_registration`, `fixture`, `match_result`, `result_correction`, `league_standing`, `points_adjustment` |
| Match record | `match_detail`, `match_event`, `player_match` |
| Archive | `season_history`, `season_award` |

- Every career table hangs on `career` and is deleted with it.
- `season_history` has a trigger that refuses updates.
- `competition.type` is `LEAGUE`, `CUP` or `EUROPE`. A European season keeps its league phase in `league_standing` like a league, and its ties in `fixture` with stage `KNOCKOUT`. Round 1 of `KNOCKOUT` is the play-off round when the rules give 24 places.
- `player_knowledge` holds what a club has learned about a player by watching (0 to 1); the estimate itself is calculated from it and never stored. `scout_assignment` is one job per scout, `scout_report` the players they brought back.
- `career_player` leaves free space in its pages, because condition and form change every day.
- `reference_edition` says which edition of the football data is loaded. Newer data replaces it at the next start only if no career exists.
- Every action is saved at once. There is no separate save step.
- Events are stored for your own matches only; other matches keep statistics and player lines.
