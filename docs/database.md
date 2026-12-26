# Database

PostgreSQL 18 with Flyway migrations in `backend/app/src/main/resources/db/migration`. Never edit a migration that has been released; add the next number.

| Group | Tables |
|---|---|
| Reference, shared by all careers | `club`, `player`, `competition`, `initial_entry`, `initial_fixture`, `data_source`, `media`, `competition_officiating` |
| Career state | `career`, `career_player`, `user_tactic`, `live_match`, `news`, `training_choice`, `training_log`, `tactic_understanding`, `bond`, `dressing_event`, `match_plan`, `set_piece_plan`, `club_state` |
| Market and money | `deal`, `loan`, `rumour`, `agent`, `agent_club`, `club_finance`, `ledger`, `payment_due`, `competition_registration_rules` |
| Competitions | `competition_season`, `competition_registration`, `fixture`, `match_result`, `result_correction`, `league_standing`, `points_adjustment` |
| Match record | `match_detail`, `match_event`, `player_match` |
| Archive | `season_history`, `season_award` |

- Every career table hangs on `career` and is deleted with it.
- `season_history` has a trigger that refuses updates.
- Every action is saved at once. There is no separate save step.
- Events are stored for your own matches only; other matches keep statistics and player lines.
