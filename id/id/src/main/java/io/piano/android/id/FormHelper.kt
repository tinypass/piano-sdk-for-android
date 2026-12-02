package io.piano.android.id

public object FormHelper {
    /**
     * Builds the URL of a Piano ID custom form.
     *
     * @param formName Form name or null for the default form.
     * @param hideCompletedFields Whether completed fields should be hidden.
     * @param trackingId Tracking ID of the Composer experience.
     * @param engine Template engine: {@link PianoId#ENGINE_LIGHTWEIGHT}, {@link PianoId#ENGINE_CLASSIC} or null
     *               for the template configured in the dashboard.
     * @param templateId Template ID. It is used only together with [engine].
     * @param templateVariantId Template variant ID. It is used only together with [engine].
     * @return Form URL.
     */
    @JvmStatic
    @JvmOverloads
    public fun buildUrl(
        formName: String?,
        hideCompletedFields: Boolean,
        trackingId: String,
        engine: String? = null,
        templateId: String? = null,
        templateVariantId: String? = null,
    ): String = PianoId.getInstance().getFormUrl(
        formName,
        hideCompletedFields,
        trackingId,
        engine,
        templateId,
        templateVariantId,
    )
}
