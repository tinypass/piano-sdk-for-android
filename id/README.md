# Piano ID Android SDK
![Maven Central](https://img.shields.io/maven-central/v/io.piano.android/id)

## Getting started

### Dependencies

The Piano ID Android SDK is available as an AAR via Maven Central. To add dependencies, open your project’s build.gradle/build.gradle.kts and update the dependencies block as follows:

Kotlin DSL
```kotlin
dependencies {
    implementation("io.piano.android:id:$VERSION")
}
```

### Endpoints
```
PianoId.ENDPOINT_PRODUCTION - Production endpoint
PianoId.ENDPOINT_PRODUCTION_EUROPE - Europe production endpoint
PianoId.ENDPOINT_PRODUCTION_AUSTRALIA - Australia production endpoint
PianoId.ENDPOINT_PRODUCTION_ASIA_PACIFIC - Asia/Pacific production endpoint
PianoId.ENDPOINT_SANDBOX - Sandbox endpoint
```

### Initialization

Kotlin
```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PianoId.init(PianoId.ENDPOINT_PRODUCTION, BuildConfig.PIANO_AID)
    }
}
```

### Sign in
Register processing for auth result (see [here](https://developer.android.com/training/basics/intents/result) for more info)

Kotlin
```kotlin
private val authResult = registerForActivityResult(PianoIdAuthResultContract()) { r ->
    when (r) {
        null -> { /* user cancelled Authorization process */ }
        is PianoIdAuthSuccessResult -> {
            val token = r.token
            val isNewUserRegistered = r.isNewUser
            if (token.emailConfirmationRequired) {
                // process enabled Double opt-in
            }
            // process successful authorization 
        }
        is PianoIdAuthFailureResult -> {
            val e = r.exception
            // Authorization failed, check e.cause for details
        }
    }
}
```

Start auth process:
Check authorization result in your onActivityResult:

Kotlin
```kotlin
authResult.launch(
    PianoId.signIn()
    // ... configure "Sign In" ...
)
```

To show a lightweight template, set the template engine and, optionally, the template:

Kotlin
```kotlin
authResult.launch(
    PianoId.signIn()
        .engine(PianoId.ENGINE_LIGHTWEIGHT)
        .templateId("<TEMPLATE_ID>") // optional
        .templateVariantId("<TEMPLATE_VARIANT_ID>") // optional
)
```
- Without `engine`, the template configured in the dashboard is shown.
- `PianoId.ENGINE_LIGHTWEIGHT` without `templateId` shows the lightweight login template configured in the dashboard,
  or the classic template if none is set.
- `PianoId.ENGINE_CLASSIC` shows the classic template, even if a lightweight template is set in the dashboard.
- `templateId` and `templateVariantId` are ignored without `engine`.
- Lightweight templates require lightweight Piano ID to be enabled for your application.

Note:
> The activity loads the template selected by the engine and template settings above, or the template configured in the dashboard. Links in the template are processed differently:
> - normal link - opens within app instead current page, user can return back via system button (page will be reloaded)
> - link with `target="_blank"` - opens externally in browser

### Sign out

Kotlin
```kotlin
PianoId.signout(accessToken)
    // or
PianoId.signout(accessToken) {
    // callback code here
}
```

### Refresh token

Kotlin
```kotlin
PianoId.refreshToken(refreshToken) {
    // callback code here
}
```

## Social sign in

### Dependencies

**Google:**
Kotlin DSL
```kotlin
dependencies {
    implementation("io.piano.android:id-oauth-google:$VERSION")
}
```

**Facebook:**
Kotlin DSL
```kotlin
dependencies {
    implementation("io.piano.android:id-oauth-facebook:$VERSION")
}
```

### Initialization

#### Google

[Configure your project for Google](https://docs.piano.io/how-to-set-up-google-social-login)

Kotlin
```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PianoId.init(...).with(GoogleOAuthProvider())
    }
}
```

#### Facebook

[Configure your project for Facebook](https://docs.piano.io/how-to-setup-facebook-social-login/)

Kotlin
```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PianoId.init(...).with(FacebookOAuthProvider())
    }
}
```

### Add Passwordless support
Add for your "log in" activity in `AndroidManifest.xml`:
```xml
<activity android:name=".MyExistingLoginActivity">
    <intent-filter
            android:autoVerify="true"
            tools:targetApi="m">
        <action android:name="android.intent.action.VIEW" />

        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />

        <data
                android:host="success"
                android:scheme="piano.id.oauth.{YOUR_AID}" />
    </intent-filter>
</activity>
```

Add to your "log in" activity code into `onCreate`  
for Kotlin:
```kotlin
val uri = intent.data
if (uri.isPianoIdUri()) {
    // It's Piano paswordless auth link
    uri.parsePianoIdToken { r ->
        r.onFailure {
            // Auth unsuccessful, process it
        }.onSuccess {
            // Auth successful, save access token here
        }
    }
} else {
    // App deep link, process as usual
}
```
