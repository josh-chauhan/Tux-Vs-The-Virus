# Joshua Chauhan, Decisions:

## Twist:

3rd Level has a malware boss that breaks platforms.
Tests written are to ensure that 1. The boss spawn shakes the game window for dramatic effect 2. platforms truly dissapear 3. and are not usuable in game.
It changes how the game is played by having the user need to dodge attacks without help of a platform.

## Decomposition Table:

| # | Step | Oracle |
| --- | --- | --- |
| 1 | Game loop (timer), window, tile grid renders from a String[] | Eyes |
| 2 | Tux moves left/right, with the focus trap handled | Eyes |
| 3 | Gravity, jump, solid platform collision | Test |
| 4 | Worm patrols; touching it from the side costs health | Test + Eyes |
| 5 | Antivirus 'fireball' kills viruses, plus score and packets | Test |
| 6 | Lose (health = 0) and win (Defeat boss), end screens, restart resets everything | Run + Test |
| 7 | Title screen (name, goal, controls, start) and HUD (health, score, wave) | Eyes |
| 8 | Wave 2 layout: Trojan chases Tux + N skip key| Test + Eyes |
| 9 | Wave 1 and 3 layouts and difficulty ramp (speed, enemy counts) | Run |
| 10 | Animation: Tux sprite cycle, Enemy movement | Eyes |
| 11 | Twist 1: Boss class that breaks platforms | Test + Eyes |
| 12 | Polishes: hit flash, pickup effect, consistent palette, readable fonts | Eyes |



