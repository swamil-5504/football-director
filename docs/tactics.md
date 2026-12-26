# Tactics

A tactic is eleven places on the pitch (position, role, duty, personal instructions) plus team instructions. `TeamPlan` turns it into targets for five phases: build-up, attack, counter, defend and high press. The tactics screen draws exactly these targets, and the label (such as 3-2-5) is read from the positions, not typed in.

- **Role** sets movement, width, depth, runs, risk, dribbling, shooting and pressing tendencies.
- **Duty** shifts a player between staying and joining the attack.
- **Team instructions** change block height, line, compactness, pressing, passing length, tempo, width, transitions and goalkeeper distribution.
- **Understanding** is learned per player and per area of the tactic through training and matches. Weak understanding means slower reactions and lapses.

AI managers have a philosophy and adapt it to the opponent and to the state of the match.

## Deep defending and counterattacks

A low block leaves the first build-up alone and challenges from 62 m in front of its own goal, against 68 m for a mid block and 84 m for a high one. "Counter" after winning the ball makes a team want forward passes and carries three times as much while the break lasts, and forwards start their runs earlier. `BreakTrace` and `CounterProbe` in `sim-lab` measure both.
