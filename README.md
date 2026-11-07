<p align="center">
  <img src="app/src/main/res/drawable-nodpi/badyetlens_wordmark.png" alt="badyetlens" width="320">
</p>

# badyetlens

badyetlens is an Android app for tracking everyday spending and budgeting grocery trips. See how much you have across cash, bank, and savings, then see what each purchase leaves you to spend.

Developed by **Craig Eminem Lamsen**. The app is currently in testing.

## What you can do

| Screen | Features |
| --- | --- |
| **Dashboard** | See your combined balance. Add, edit, or remove money sources. |
| **Single item** | Record a purchase against one money source and preview its balance after the purchase. |
| **Grocery trip** | Set a trip budget, capture items as you shop, and track the remaining budget. Review split payments when an additional source is needed. |
| **Plan Grocery** | Build a shopping list with optional quantities, weights, and estimates. Start shopping and tap a planned item to buy it. |
| **History** | Browse purchases by date, expand grocery trips, and open an item for its payment and balance details. |
| **Profile drawer** | Edit your profile, choose a theme or currency display, and reopen the in-app guide. |

## How to use it

1. On **Dashboard**, tap **Add** to create a money source.
2. On **Spend**, choose **Single item**, **Grocery trip**, or **Plan Grocery**.
3. Tap **Capture tag or item** or enter the item details manually. A readable price tag can suggest the printed name and price. A product photo can be attached to the purchase.
4. Check the total and choose a payment source. Quantity and optional weight or volume adjust the total, including measurements entered as fractions.
5. Tap **Purchase** to record the item. During a grocery trip, tap **Add item** to repeat the process and **Finish Shopping** when you’re done.

The active cart lets you review and remove purchases while a grocery trip is in progress. Confirmed purchases appear in History.

## Build and run

The project uses Kotlin, Jetpack Compose, CameraX, and bundled Google ML Kit text recognition.

- Use Android Studio with **JDK 21** and the **Android SDK 36.1** platform.
- The app supports **Android 6.0 (API 23)** and newer.
- Open the project in Android Studio, let Gradle sync, then run the `app` configuration on an emulator or Android phone. Use a phone to try the camera with real price tags.

From the project directory on Windows:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
```

On macOS or Linux:

```sh
./gradlew assembleDebug testDebugUnitTest
```

## Data and privacy

The app saves balances, plans, purchases, and optional photos in app storage. Price-tag recognition runs on the device. Android backup is enabled, so backup and transfer behavior depends on device settings.

The in-app **Clear storage** action resets spending records and settings while keeping the profile name and picture. The profile drawer also contains the testing drafts of the Privacy Policy and Terms of Use.
