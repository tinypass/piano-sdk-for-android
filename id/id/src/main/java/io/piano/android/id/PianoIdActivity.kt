package io.piano.android.id

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.annotation.RestrictTo
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.piano.android.id.PianoId.Companion.isPianoIdUri
import io.piano.android.id.PianoIdClient.Companion.toPianoIdException
import io.piano.android.id.databinding.ActivityPianoIdBinding
import io.piano.android.id.models.OAuthCancelledResult
import io.piano.android.id.models.OAuthSuccessResult
import io.piano.android.id.models.PianoIdAuthResult
import io.piano.android.id.models.PianoIdToken
import kotlinx.coroutines.launch
import timber.log.Timber

@Suppress("ktlint:standard:class-signature")
public class PianoIdActivity : AppCompatActivity(), PianoIdJsInterface {
    @VisibleForTesting
    @RestrictTo(RestrictTo.Scope.LIBRARY)
    private lateinit var binding: ActivityPianoIdBinding
    private val client: PianoIdClient = PianoId.getInstance()

    private val jsInterface = PianoIdJavascriptDelegate(this, client.javascriptInterface)
    private var widget: String? = null
    private var disableSignUp: Boolean = false
    private var stage: String? = null
    private var engine: String? = null
    private var templateId: String? = null
    private var templateVariantId: String? = null

    private val webviewBackPressedCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            binding.webview.goBack()
        }
    }

    init {
        addOnNewIntentListener {
            it.process()
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPianoIdBinding.inflate(layoutInflater)
        setContentView(binding.root)
        intent?.process()
        onBackPressedDispatcher.addCallback(webviewBackPressedCallback)
        with(binding) {
            root.handleEdgeToEdge()
            webview.apply {
                savedInstanceState?.let { restoreState(it) }
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    setSupportMultipleWindows(true)
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        progressBar.progress = newProgress
                    }

                    override fun onCreateWindow(
                        view: WebView,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message,
                    ): Boolean {
                        if (!isUserGesture) {
                            return false
                        }
                        with(resultMsg) {
                            (obj as WebView.WebViewTransport).webView = WebView(view.context)
                            sendToTarget()
                        }
                        return true
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        webviewBackPressedCallback.isEnabled = view.canGoBack()
                        progressBar.show()
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        progressBar.hide()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                        val isPianoIdRedirectUrl = Uri.parse(url).isPianoIdUri()
                        if (isPianoIdRedirectUrl) {
                            setFailureResultData(
                                IllegalStateException("User already authorized, call signOut before login"),
                            )
                        }
                        progressBar.show()
                        return isPianoIdRedirectUrl
                    }
                }
            }
            val url = client.getSignInUrl(disableSignUp, widget, stage, engine, templateId, templateVariantId)
            CookieManager.getInstance().setCookie(url, "${client.aid}__ut=")
            progressBar.isIndeterminate = false
            webview.apply {
                addJavascriptInterface(jsInterface, JS_INTERFACE_NAME)
                clearCache(true)
                clearHistory()
                loadUrl(url)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webview.saveState(outState)
    }

    override fun onDestroy() {
        binding.webview.removeJavascriptInterface(JS_INTERFACE_NAME)
        super.onDestroy()
    }

    override fun socialLogin(payload: String?) {
        lifecycleScope.launch {
            runCatching {
                when (val result = client.oauthLogin(this@PianoIdActivity, requireNotNull(payload))) {
                    is OAuthCancelledResult -> {
                        Timber.w("User cancelled social auth")
                    }

                    is OAuthSuccessResult -> {
                        val jsCommand = client.buildResultJsCommand(result.provider, result.token)
                        binding.webview.evaluateJavascript(jsCommand, null)
                    }
                }
            }.onFailure {
                setFailureResultData(it)
            }
        }
    }

    override fun registerSuccess(payload: String?): Unit = parsePayload(payload, true)

    override fun loginSuccess(payload: String?): Unit = parsePayload(payload, false)

    override fun error(payload: String?): Unit = setFailureResultData(client.parseJsError(payload))

    override fun cancel() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    private fun parsePayload(payload: String?, isNewUser: Boolean) {
        runCatching {
            setSuccessResultData(client.buildToken(requireNotNull(payload)), isNewUser)
        }.onFailure {
            setFailureResultData(it)
        }
    }

    private fun setSuccessResultData(token: PianoIdToken, isNewUser: Boolean) {
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra(PianoId.KEY_TOKEN, token).putExtra(PianoId.KEY_IS_NEW_USER, isNewUser),
        )
        client.authCallback?.invoke(PianoIdAuthResult.success(token, isNewUser))
        finish()
    }

    private fun setFailureResultData(throwable: Throwable) {
        val exc = throwable.toPianoIdException()
        setResult(PianoId.RESULT_ERROR, Intent().putExtra(PianoId.KEY_ERROR, client.saveException(exc)))
        client.authCallback?.invoke(PianoIdAuthResult.failure(exc))
        finish()
    }

    internal fun Intent.process() {
        widget = getStringExtra(KEY_WIDGET)
        disableSignUp = getBooleanExtra(KEY_DISABLE_SIGN_UP, false)
        stage = getStringExtra(KEY_STAGE)
        engine = getStringExtra(KEY_ENGINE)
        templateId = getStringExtra(KEY_TEMPLATE_ID)
        templateVariantId = getStringExtra(KEY_TEMPLATE_VARIANT_ID)
    }

    internal companion object {
        internal const val KEY_WIDGET = "io.piano.android.id.PianoIdActivity.WIDGET"
        internal const val KEY_DISABLE_SIGN_UP = "io.piano.android.id.PianoIdActivity.DISABLE_SIGN_UP"
        internal const val KEY_STAGE = "io.piano.android.id.PianoIdActivity.STAGE"
        internal const val KEY_ENGINE = "io.piano.android.id.PianoIdActivity.ENGINE"
        internal const val KEY_TEMPLATE_ID = "io.piano.android.id.PianoIdActivity.TEMPLATE_ID"
        internal const val KEY_TEMPLATE_VARIANT_ID = "io.piano.android.id.PianoIdActivity.TEMPLATE_VARIANT_ID"
        internal const val JS_INTERFACE_NAME = "PianoIDMobileSDK"

        @JvmStatic
        internal fun buildIntent(
            context: Context,
            disableSignUp: Boolean,
            widget: String?,
            stage: String?,
            engine: String?,
            templateId: String?,
            templateVariantId: String?,
        ): Intent = Intent(context, PianoIdActivity::class.java)
            .putExtra(KEY_DISABLE_SIGN_UP, disableSignUp)
            .putExtra(KEY_WIDGET, widget)
            .putExtra(KEY_STAGE, stage)
            .putExtra(KEY_ENGINE, engine)
            .putExtra(KEY_TEMPLATE_ID, templateId)
            .putExtra(KEY_TEMPLATE_VARIANT_ID, templateVariantId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
