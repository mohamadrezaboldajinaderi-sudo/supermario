# Super Mario Coin Rush

A colorful 2D Android coin-catching game built with Kotlin and a custom Canvas renderer.

## Gameplay
- Hold the left or right side of the screen to move the hero.
- Catch falling coins to earn one point per coin.
- Every 10 coins advances the level and increases coin speed.
- Track your score and best score.
- Start, restart, and exit controls are included.

## Build
Requires JDK 17, Android SDK 35, and Gradle 8.9.

```bash
gradle assembleDebug assembleRelease
```

The GitHub Actions workflow builds both APK variants, stores them as a workflow artifact for 7 days, and publishes the versioned release APK.
