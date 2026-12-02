package io.piano.android.id

import android.net.Uri
import android.os.Bundle
import android.util.SparseArray
import androidx.activity.ComponentActivity
import com.squareup.moshi.Moshi
import io.piano.android.common.DeviceIdProvider
import io.piano.android.consents.PianoConsents
import io.piano.android.id.models.HostResponse
import io.piano.android.id.models.OAuthResult
import io.piano.android.id.models.PianoIdApi
import io.piano.android.id.models.PianoIdAuthFailureResult
import io.piano.android.id.models.PianoIdAuthSuccessResult
import io.piano.android.id.models.PianoIdError
import io.piano.android.id.models.PianoIdToken
import io.piano.android.id.models.PianoUserInfo
import io.piano.android.id.models.PianoUserProfile
import io.piano.android.id.models.SocialTokenData
import io.piano.android.id.models.SocialTokenResponse
import io.piano.android.id.models.TerminateSession
import io.piano.android.id.models.toProfileUpdateRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Call
import retrofit2.Callback
import retrofit2.HttpException
import retrofit2.Response
import java.util.Locale

/**
 * Piano ID client for authorization.
 */
public class PianoIdClient internal constructor(
    private val api: PianoIdApi,
    private val moshi: Moshi,
    internal val aid: String,
    internal val consentsDataProvider: ConsentsDataProvider,
    internal val deviceIdProvider: DeviceIdProvider,
    endpoint: HttpUrl,
) {
    private val pianoIdTokenAdapter by lazy {
        moshi.adapter(PianoIdToken::class.java)
    }
    private val socialTokenResponseAdapter by lazy {
        moshi.adapter(SocialTokenResponse::class.java)
    }
    private val socialTokenDataAdapter by lazy {
        moshi.adapter(SocialTokenData::class.java)
    }
    private val errorAdapter by lazy {
        moshi.adapter(PianoIdError::class.java)
    }
    private val terminateSessionAdapter by lazy {
        moshi.adapter(TerminateSession::class.java)
    }
    internal var hostUrl: HttpUrl = endpoint
    private val exceptions = SparseArray<PianoIdException>()
    internal val oauthProviders: MutableMap<String, PianoIdOAuthProvider> = mutableMapOf()

    public var authCallback: PianoIdAuthCallback? = null
        private set
    public var javascriptInterface: PianoIdJs? = null

    init {
        if (endpoint.topPrivateDomain() == "piano.io") {
            loadHostUrl()
        }
    }

    /**
     * [PianoConsents] instance for managing user consent.
     */
    @Suppress("unused") // Public API.
    public val pianoConsents: PianoConsents? = consentsDataProvider.pianoConsents

    /**
     * Sets callback for {@link PianoIdAuthSuccessResult} data.
     *
     * @param callback {@link PianoIdCallback} for listening changes.
     * @return {@link PianoIdClient} instance.
     */
    @Suppress("unused") // Public API.
    public fun with(callback: PianoIdCallback<PianoIdAuthSuccessResult>?): PianoIdClient = apply {
        authCallback = callback?.run {
            {
                when (it) {
                    is PianoIdAuthSuccessResult -> onSuccess(it)
                    is PianoIdAuthFailureResult -> onFailure(it.exception)
                }
            }
        }
    }

    /**
     * Sets callback for {@link PianoIdToken} changes.
     *
     * @param callback Callback with {@link kotlin.Result} for listening changes.
     * @return {@link PianoIdClient} instance.
     */
    @Suppress("unused") // Public API.
    public fun with(callback: PianoIdAuthCallback?): PianoIdClient = apply { authCallback = callback }

    /**
     * Sets javascript interface for processing custom events.
     *
     * @param jsInterface {@link PianoIdJs} instance for processing events.
     * @return {@link PianoIdClient} instance.
     */
    public fun with(jsInterface: PianoIdJs?): PianoIdClient = apply { javascriptInterface = jsInterface }

    /**
     * Adds OAuth provider.
     *
     * @param provider {@link PianoIdOAuthProvider} instance.
     * @return {@link PianoIdClient} instance.
     */
    @Suppress("unused") // Public API.
    public fun with(provider: PianoIdOAuthProvider): PianoIdClient = apply {
        oauthProviders[provider.name.lowercase(Locale.US)] = provider
    }

    /**
     * Gets preferences for authorization process.
     *
     * @return {@link PianoIdClient.SignInContext} instance.
     */
    @Suppress("unused") // Public API.
    public fun signIn(): SignInContext = SignInContext(this)

    /**
     * Sign out user by it's token.
     *
     * @param accessToken User access token.
     * @param callback callback, which will receive sign-out result.
     */
    @Suppress("unused") // Public API.
    @JvmOverloads
    public fun signOut(accessToken: String, callback: PianoIdFuncCallback<Any>? = null) {
        val signOutCallback = callback ?: {}
        api.signOut(hostUrl.resolve(SIGN_OUT_PATH).toString(), aid, accessToken)
            .enqueue(signOutCallback.asRetrofitCallback())
    }

    /**
     * Sign out user by it's token.
     *
     * @param accessToken User access token.
     */
    @Suppress("unused") // Public API.
    public suspend fun signOut(accessToken: String): Any = suspendCancellableCoroutine { continuation ->
        signOut(accessToken) { result ->
            continuation.resumeWith(result)
        }
    }

    /**
     * Refresh user access token.
     *
     * @param refreshToken User refresh token.
     * @param callback callback, which will receive result.
     */
    @Suppress("unused") // Public API.
    public fun refreshToken(refreshToken: String, callback: PianoIdFuncCallback<PianoIdToken>) {
        api.refreshToken(
            hostUrl.newBuilder().encodedPath(REFRESH_TOKEN_PATH).build().toString(),
            mapOf(
                PARAM_CLIENT_ID to aid,
                PARAM_GRANT_TYPE to VALUE_GRANT_TYPE,
                PARAM_REFRESH_TOKEN to refreshToken,
            ),
        ).enqueue(callback.asRetrofitCallback())
    }

    /**
     * Refresh user access token.
     *
     * @param refreshToken User refresh token.
     */
    @Suppress("unused") // Public API.
    public suspend fun refreshToken(refreshToken: String): PianoIdToken = suspendCancellableCoroutine { continuation ->
        refreshToken(refreshToken) { result ->
            continuation.resumeWith(result)
        }
    }

    /**
     * Gets user info.
     *
     * @param accessToken User access token.
     * @param formName Form name, which stores data. Use null for default.
     * @param callback callback, which will receive result.
     */
    @Suppress("unused") // Public API.
    @JvmOverloads
    public fun getUserInfo(
        accessToken: String,
        formName: String? = null,
        callback: PianoIdFuncCallback<PianoUserProfile>,
    ) {
        api.getUserInfo(
            hostUrl.newBuilder().encodedPath(USERINFO_PATH).build().toString(),
            aid,
            accessToken,
            formName,
        ).enqueue(callback.asRetrofitCallback())
    }

    /**
     * Gets user info.
     *
     * @param accessToken User access token.
     * @param formName Form name, which stores data. Use null for default.
     */
    @Suppress("unused") // Public API.
    @JvmOverloads
    public suspend fun getUserInfo(
        accessToken: String,
        formName: String? = null,
    ): PianoUserProfile = suspendCancellableCoroutine { continuation ->
        getUserInfo(accessToken, formName) { result ->
            continuation.resumeWith(result)
        }
    }

    /**
     * Stores user info.
     *
     * @param accessToken User access token.
     * @param newUserInfo New user info.
     * @param callback callback, which will receive result.
     */
    @Suppress("unused") // Public API.
    public fun putUserInfo(
        accessToken: String,
        newUserInfo: PianoUserInfo,
        callback: PianoIdFuncCallback<PianoUserProfile>,
    ) {
        api.putUserInfo(
            hostUrl.newBuilder().encodedPath(USERINFO_PATH).build().toString(),
            aid,
            accessToken,
            newUserInfo.toProfileUpdateRequest(),
        ).enqueue(callback.asRetrofitCallback())
    }

    /**
     * Stores user info.
     *
     * @param accessToken User access token.
     * @param newUserInfo New user info.
     */
    @Suppress("unused") // Public API.
    public suspend fun putUserInfo(
        accessToken: String,
        newUserInfo: PianoUserInfo,
    ): PianoUserProfile = suspendCancellableCoroutine { continuation ->
        putUserInfo(accessToken, newUserInfo) { result ->
            continuation.resumeWith(result)
        }
    }

    /**
     * Parses provided JS event data as [TerminateSession] object.
     *
     * @param eventData Data provided by JS event
     */
    public fun parseTerminateSession(eventData: String): TerminateSession? = terminateSessionAdapter.fromJson(eventData)

    internal fun loadHostUrl() {
        api.getDeploymentHost(aid).enqueue(
            object : Callback<HostResponse> {
                override fun onResponse(call: Call<HostResponse>, response: Response<HostResponse>) {
                    runCatching {
                        with(response.bodyOrThrow()) {
                            if (!hasError) {
                                hostUrl = host.toHttpUrl()
                            }
                        }
                    }
                }

                override fun onFailure(call: Call<HostResponse>, t: Throwable) {
                    // don't change predefined
                }
            },
        )
    }

    internal fun getTokenByAuthCode(authCode: String, callback: PianoIdFuncCallback<PianoIdToken>) {
        api.exchangeAuthCode(
            hostUrl.newBuilder().encodedPath(EXCHANGE_AUTH_CODE_PATH).build().toString(),
            aid,
            authCode,
        ).enqueue(callback.asRetrofitCallback())
    }

    internal fun getSignInUrl(
        disableSignUp: Boolean,
        widget: String?,
        stage: String?,
        engine: String?,
        templateId: String?,
        templateVariantId: String?,
    ): String = hostUrl.newBuilder()
        .encodedPath(AUTH_PATH)
        .addQueryParameter(PARAM_RESPONSE_TYPE, VALUE_RESPONSE_TYPE_TOKEN)
        .addQueryParameter(PARAM_CLIENT_ID, aid)
        .addQueryParameter(PARAM_FORCE_REDIRECT, VALUE_FORCE_REDIRECT)
        .addQueryParameter(PARAM_DISABLE_SIGN_UP, disableSignUp.toString())
        .addQueryParameter(PARAM_REDIRECT_URI, "$LINK_SCHEME_PREFIX$aid://$LINK_AUTHORITY")
        .addQueryParameter(PARAM_SDK_FLAG, VALUE_SDK_FLAG)
        .addQueryParameter(PARAM_DEVICE_ID, deviceIdProvider.deviceId)
        .apply {
            consentsDataProvider.consents?.let {
                addQueryParameter(PARAM_IS_CONSENT_MANAGER_ENABLED, true.toString())
                addQueryParameter(PARAM_CONSENTS, it)
            } ?: addQueryParameter(PARAM_IS_CONSENT_MANAGER_ENABLED, false.toString())
            if (!widget.isNullOrEmpty()) {
                addQueryParameter(PARAM_SCREEN, widget)
            }
            if (!stage.isNullOrEmpty()) {
                addQueryParameter(PARAM_STAGE, stage)
            }
            if (oauthProviders.isNotEmpty()) {
                addQueryParameter(
                    PARAM_OAUTH_PROVIDERS,
                    oauthProviders.keys.joinToString(separator = ","),
                )
            }
        }
        .addTemplateEngine(engine, templateId, templateVariantId)
        .build()
        .toString()

    internal fun getFormUrl(
        formName: String?,
        hideCompletedFields: Boolean,
        trackingId: String,
        engine: String? = null,
        templateId: String? = null,
        templateVariantId: String? = null,
    ): String = hostUrl.newBuilder()
        .encodedPath(FORM_PATH)
        .addQueryParameter(PARAM_CLIENT_ID, aid)
        .addQueryParameter(PARAM_FORM_NAME, formName ?: "")
        .addQueryParameter(PARAM_HIDE_COMPLETE, hideCompletedFields.toString())
        .addQueryParameter(PARAM_TRACKING_ID, trackingId)
        .addQueryParameter(PARAM_SDK_FLAG, VALUE_SDK_FLAG)
        .addQueryParameter(PARAM_DEVICE_ID, deviceIdProvider.deviceId)
        .apply {
            consentsDataProvider.consents?.let {
                addQueryParameter(PARAM_IS_CONSENT_MANAGER_ENABLED, true.toString())
                addQueryParameter(PARAM_CONSENTS, it)
            } ?: addQueryParameter(PARAM_IS_CONSENT_MANAGER_ENABLED, false.toString())
        }
        .addTemplateEngine(engine, templateId, templateVariantId)
        .build()
        .toString()

    // Template ids are sent only together with an engine: the server ignores them without it.
    private fun HttpUrl.Builder.addTemplateEngine(
        engine: String?,
        templateId: String?,
        templateVariantId: String?,
    ): HttpUrl.Builder = apply {
        if (engine.isNullOrEmpty()) return@apply
        addQueryParameter(PARAM_ENGINE, engine)
        if (!templateId.isNullOrEmpty()) {
            addQueryParameter(PARAM_TEMPLATE_ID, templateId)
        }
        if (!templateVariantId.isNullOrEmpty()) {
            addQueryParameter(PARAM_TEMPLATE_VARIANT_ID, templateVariantId)
        }
    }

    internal fun saveException(exc: PianoIdException): Int = exc.hashCode().also {
        exceptions.append(it, exc)
    }

    internal fun getStoredException(code: Int): PianoIdException? = exceptions.get(code)

    internal fun parseToken(uri: Uri, callback: PianoIdFuncCallback<PianoIdToken>) {
        uri.runCatching {
            requireNotNull(getQueryParameter(PARAM_AUTH_CODE)) {
                "code must be filled"
            }
        }.onFailure {
            callback(Result.failure(it.toPianoIdException()))
        }.onSuccess {
            getTokenByAuthCode(it, callback)
        }
    }

    internal fun buildToken(jsPayload: String): PianoIdToken =
        pianoIdTokenAdapter.fromJson(jsPayload) ?: throw PianoIdException("Invalid payload '$jsPayload'")

    internal suspend fun oauthLogin(activity: ComponentActivity, jsPayload: String): OAuthResult =
        socialTokenResponseAdapter.fromJson(jsPayload)?.let { r ->
            oauthProviders[r.oauthProvider.lowercase(Locale.US)]?.login(activity, r.clientId)
                ?: throw PianoIdException("OAuth provider '${r.oauthProvider}' is not registered")
        } ?: throw PianoIdException("Invalid payload '$jsPayload'")

    internal fun buildResultJsCommand(provider: String, token: String): String {
        val socialTokenData = socialTokenDataAdapter.toJson(
            SocialTokenData(provider.uppercase(Locale.US), token, aid),
        )
        return "(function(){window.PianoIDMobileSDK.socialLoginCallback('$socialTokenData')})()"
    }

    internal fun parseJsError(jsPayload: String?): Throwable = runCatching {
        val payload = requireNotNull(jsPayload)
        PianoIdException(errorAdapter.fromJson(payload)?.message ?: payload)
    }.getOrElse { it }

    // mock in tests
    @Suppress("NOTHING_TO_INLINE")
    internal inline fun SocialTokenResponse.toBundle() = Bundle().apply {
        putString(PianoId.KEY_CLIENT_ID, clientId)
    }

    private inline fun <reified T> PianoIdFuncCallback<T>.asRetrofitCallback(): Callback<T> = object : Callback<T> {
        override fun onResponse(call: Call<T>, response: Response<T>) {
            invoke(
                runCatching {
                    response.bodyOrThrow()
                },
            )
        }

        override fun onFailure(call: Call<T>, t: Throwable) {
            invoke(Result.failure(t.toPianoIdException()))
        }
    }

    public class SignInContext internal constructor(
        internal val client: PianoIdClient,
    ) {
        internal var disableSignUp: Boolean = false
        internal var widget: String? = null
        internal var stage: String? = null
        internal var engine: String? = null
        internal var templateId: String? = null
        internal var templateVariantId: String? = null

        /**
         * Turns off the registration screen.
         *
         * @return {@link SignInContext} instance.
         */
        @Suppress("unused") // Public API.
        public fun disableSignUp(): SignInContext = apply { disableSignUp = true }

        /**
         * Sets the screen when opening Piano ID. Use {@link PianoId#WIDGET_LOGIN} to open the login screen
         * or {@link PianoId#WIDGET_REGISTER} to open the registration screen.
         *
         * @param widget {@link PianoId#WIDGET_LOGIN}, {@link PianoId#WIDGET_REGISTER} or null.
         * @return {@link SignInContext} instance.
         */
        @Suppress("unused") // Public API.
        public fun widget(widget: String?): SignInContext = apply { this.widget = widget }

        /**
         * Sets the stage directive element value, which can be used for show or hide parts of template.
         *
         * @param stage Value for passing to template.
         * @return {@link SignInContext} instance.
         */
        @Suppress("unused") // Public API.
        public fun stage(stage: String?): SignInContext = apply { this.stage = stage }

        /**
         * Sets the template engine for Piano ID pages. Use {@link PianoId#ENGINE_LIGHTWEIGHT} to show
         * a lightweight template or {@link PianoId#ENGINE_CLASSIC} to show the classic template.
         * Without an engine the template configured in the dashboard is shown.
         *
         * @param engine {@link PianoId#ENGINE_LIGHTWEIGHT}, {@link PianoId#ENGINE_CLASSIC} or null.
         * @return {@link SignInContext} instance.
         */
        @Suppress("unused") // Public API.
        public fun engine(engine: String?): SignInContext = apply { this.engine = engine }

        /**
         * Sets the ID of the template to show. It is used only together with {@link #engine(String)}.
         *
         * @param templateId Template ID or null for the template configured in the dashboard.
         * @return {@link SignInContext} instance.
         */
        @Suppress("unused") // Public API.
        public fun templateId(templateId: String?): SignInContext = apply { this.templateId = templateId }

        /**
         * Sets the ID of the template variant to show. It is used only together with {@link #engine(String)}.
         *
         * @param templateVariantId Template variant ID or null.
         * @return {@link SignInContext} instance.
         */
        @Suppress("unused") // Public API.
        public fun templateVariantId(templateVariantId: String?): SignInContext = apply {
            this.templateVariantId = templateVariantId
        }
    }

    internal companion object {
        private const val AUTH_PATH = "/id/api/v1/identity/vxauth/authorize"
        private const val SIGN_OUT_PATH = "/id/api/v1/identity/logout?response_type=code"
        private const val EXCHANGE_AUTH_CODE_PATH = "/id/api/v1/identity/passwordless/authorization/code"
        private const val REFRESH_TOKEN_PATH = "/id/api/v1/identity/vxauth/token"
        private const val USERINFO_PATH = "/id/api/v1/identity/userinfo"
        private const val FORM_PATH = "/id/form"

        internal const val LINK_SCHEME_PREFIX = "piano.id.oauth."
        internal const val LINK_AUTHORITY = "success"

        internal const val PARAM_AUTH_CODE = "code"

        internal const val PARAM_RESPONSE_TYPE = "response_type"
        internal const val PARAM_CLIENT_ID = "client_id"
        internal const val PARAM_FORCE_REDIRECT = "force_redirect"
        internal const val PARAM_DISABLE_SIGN_UP = "disable_sign_up"
        internal const val PARAM_REDIRECT_URI = "redirect_uri"
        internal const val PARAM_SDK_FLAG = "is_sdk"
        internal const val PARAM_SCREEN = "screen"
        internal const val PARAM_OAUTH_PROVIDERS = "oauth_providers"
        internal const val PARAM_GRANT_TYPE = "grant_type"
        internal const val PARAM_REFRESH_TOKEN = "refresh_token"
        internal const val PARAM_FORM_NAME = "form_name"
        internal const val PARAM_HIDE_COMPLETE = "hide_if_complete"
        internal const val PARAM_TRACKING_ID = "trackingId"
        internal const val PARAM_STAGE = "stage"
        internal const val PARAM_DEVICE_ID = "device_id"
        internal const val PARAM_CONSENTS = "consent"
        internal const val PARAM_IS_CONSENT_MANAGER_ENABLED = "is_consent_manager_enabled"
        internal const val PARAM_ENGINE = "engine"
        internal const val PARAM_TEMPLATE_ID = "template_id"
        internal const val PARAM_TEMPLATE_VARIANT_ID = "template_variant_id"

        internal const val VALUE_RESPONSE_TYPE_TOKEN = "token"
        internal const val VALUE_FORCE_REDIRECT = "1"
        internal const val VALUE_SDK_FLAG = "true"
        internal const val VALUE_GRANT_TYPE = "refresh_token"

        private fun <T> Response<T>.bodyOrThrow(): T {
            if (!isSuccessful) {
                throw PianoIdException(HttpException(this))
            }
            return body() ?: throw PianoIdException()
        }

        internal fun Throwable.toPianoIdException(): PianoIdException =
            if (this is PianoIdException) this else PianoIdException(this)
    }
}
