# Tux vs. The Virus Spec:
This is the Spec for a java 2d platformer game where a character "tux" takes on computer viruses in order to save the computer.
# Parameters for creation:
Screens and flow
Title Screen: Must show name of game: "Tux vs. the Virus", the goal, the controls, and displays "Press Enter to Start"
Game must have a way to win or lose, each one ends the game
After a win or loss, player must be able to start a fresh game without closing the window, resetting everything. 
Status on the screen during play. At least two of these are always visible and up to date: score, lives or health, time, level.
# Art and animation

Every kind of thing has its own picture, and a player must be able to tell what it is without reading the instructions.
The player character and at least one kind of opponent are animated. Animated means that the picture itself changes while the thing moves or acts: a walk cycle of two or more frames, turning to face the direction of travel, spinning. Sliding or bobbing one unchanging picture around the screen, which is all that the starter's PixelSprite does, is movement, not animation.
