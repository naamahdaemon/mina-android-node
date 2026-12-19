package org.minanode.android

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import android.widget.RemoteViews
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/** Resolve actual strings in the app locale before sending them to the launcher's process. */
object WidgetLanguage {
    fun context(context: Context, languageOverride: String? = null): Context {
        val language = languageOverride ?: context.getSystemService(LocaleManager::class.java)?.applicationLocales?.get(0)?.language
        val locale = Locale.forLanguageTag(language?.takeIf { it in setOf("en", "fr") } ?: "en")
        val config = Configuration(context.resources.configuration).apply {
            setLocales(LocaleList(locale)); setLayoutDirection(locale)
        }
        return context.createConfigurationContext(config)
    }
    fun applyStrings(context: Context, view: RemoteViews, layout: Int) {
        context.resources.getLayout(layout).use { xml ->
            while (xml.eventType != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "TextView") {
                    val id = xml.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "id", 0)
                    val text = xml.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "text", 0)
                    if (id != 0 && text != 0 && context.resources.getResourceTypeName(text) == "string")
                        view.setTextViewText(id, context.getString(text))
                }
                xml.next()
            }
        }
    }
}
