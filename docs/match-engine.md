# Match engine

`MatchSimulation` advances in fixed steps. Each step moves every player towards a tactical target, then the player on the ball decides.

- **Decisions.** Each option (every reachable pass, a carry, a dribble, a cross, a shot, a clearance) gets a value from expected threat gained, chance of success and the cost of losing the ball there. Better decision-making means picking closer to the best option.
- **Passes** depend on passing, vision, technique, pressure, distance, angle, fatigue and defenders near the lane. Through balls also need the right weight.
- **Shots** get a contextual xG from distance, angle, header or foot, pressure, blockers, goalkeeper position and how the chance arose. Finishing and goalkeeping then move the outcome around that xG.
- **Defending** is positional: a block with a line, an engagement height and compactness. Pressing players leave their zone, which is what opens space behind them.
- **Fatigue** grows steeply with running effort, and slows and dulls players.
- **Set pieces, officials, weather, tactical understanding** are separate models that feed the same rules.

No rule says "tactic A beats tactic B". `TacticsMatterTest` checks that, for example, high pressing wins the ball higher, costs energy and allows more balls in behind.

## Calibration

`Realism` in `sim-lab` prints averages per team beside typical top-division values. Run it after every engine change. Lab squads are not enough: real squads, weather and referees add about 10% to shots, so measure careers too:

```powershell
$env:GOALS_PROBE = 1; .\gradlew.bat :app:test --tests "*CareerGoalsProbe" -i; Remove-Item Env:GOALS_PROBE
```

It replays the same career matches with one ingredient removed at a time. Known differences: more dribbles and sprints than in reality, and fewer crosses and clearances.

## Calibration

Home sides play slightly above their level, more so in a loud ground; over 1,500 even matches this gives about 43% home wins. Running at the opponent right after winning the ball depends on the space ahead: a deep side gains most, a side that presses high gains little, because it wins the ball where no space is left.

`WorldGap` in sim-lab shows what tired players, uneven squads or an unlearned plan do to the number of goals. `WhichInstruction` removes one team instruction at a time.
