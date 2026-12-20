package org.minanode.android

import android.content.Context
import android.graphics.Color
import android.widget.RemoteViews
import org.xmlpull.v1.XmlPullParser

object WidgetAppearance {
    fun palette(context: Context) = WidgetPalette(AppearancePreferences(context).dark())

    /** Rebind every text/chronometer and surface explicitly; launcher night mode may differ. */
    fun apply(context: Context, view: RemoteViews, layout: Int) {
        val preferences = AppearancePreferences(context)
        val palette = WidgetPalette(preferences.dark())
        val transparent = preferences.widgetTransparent()
        val ns = "http://schemas.android.com/apk/res/android"
        context.resources.getLayout(layout).use { xml ->
            while (xml.eventType != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG) {
                    val id = xml.getAttributeResourceValue(ns, "id", 0)
                    if (id != 0) {
                        if (xml.name in setOf("TextView", "Chronometer"))
                            view.setTextColor(id, palette.fromLayout(xml.getAttributeIntValue(ns, "textColor", palette.secondary)))
                        val background = xml.getAttributeResourceValue(ns, "background", 0)
                        val replacement = when (background) {
                            R.drawable.widget_background -> if (palette.dark) background else R.drawable.widget_background_light
                            R.drawable.widget_badge -> if (palette.dark) background else R.drawable.widget_badge_light
                            R.drawable.widget_badge_synced -> if (palette.dark) background else R.drawable.widget_badge_synced_light
                            R.drawable.widget_power_panel -> if (palette.dark) background else R.drawable.widget_power_panel_light
                            else -> null
                        }
                        if (replacement != null) {
                            view.setInt(id, "setBackgroundResource", if (transparent) 0 else replacement)
                        } else if (xml.getAttributeValue(ns, "background")?.startsWith("#") == true) {
                            view.setInt(id, "setBackgroundColor", if (transparent) Color.TRANSPARENT else palette.divider)
                        }
                    }
                }
                xml.next()
            }
        }
    }

    fun badge(context: Context, synced: Boolean): Int {
        val prefs = AppearancePreferences(context)
        if (prefs.widgetTransparent()) return 0
        return if (prefs.dark()) {
            if (synced) R.drawable.widget_badge_synced else R.drawable.widget_badge
        } else if (synced) R.drawable.widget_badge_synced_light else R.drawable.widget_badge_light
    }
}
