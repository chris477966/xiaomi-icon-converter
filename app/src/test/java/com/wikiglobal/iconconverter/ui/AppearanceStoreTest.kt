package com.wikiglobal.iconconverter.ui

import android.content.Context
import com.wikiglobal.iconconverter.hyperos.IconPackStyle
import com.wikiglobal.iconconverter.hyperos.IconPackStyleStore
import com.wikiglobal.iconconverter.hyperos.IconShape
import com.wikiglobal.iconconverter.hyperos.MaterialColorMode
import com.wikiglobal.iconconverter.hyperos.MaterialStyle
import com.wikiglobal.iconconverter.hyperos.MaterialStyleStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppearanceStoreTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("interface-style", Context.MODE_PRIVATE)

    @Test fun firstLaunchUsesAppleWithoutWritingPreferences() {
        assertEquals(Appearance.APPLE, AppearanceStore(context).read())
        assertTrue(preferences.all.isEmpty())
    }

    @Test fun switchingBothWaysPersistsAcrossStoreRecreation() {
        AppearanceStore(context).save(Appearance.MONET)
        val reopened = AppearanceStore(context)
        assertEquals(Appearance.MONET, reopened.read())
        reopened.save(Appearance.APPLE)
        assertEquals(Appearance.APPLE, AppearanceStore(context).read())
        assertEquals("APPLE", preferences.getString("style", null))
    }

    @Test fun unknownNamesAndLegacyValueTypesFallBackAndRemainEditable() {
        preferences.edit().putString("style", "removed-theme").commit()
        assertEquals(Appearance.APPLE, AppearanceStore(context).read())
        preferences.edit().putInt("style", 1).commit()
        val store = AppearanceStore(context)
        assertEquals(Appearance.APPLE, store.read())
        store.save(Appearance.MONET)
        assertEquals(Appearance.MONET, AppearanceStore(context).read())
    }

    @Test fun interfaceAppearanceAndDesktopStylingAreIndependent() {
        val icons = IconPackStyle(IconShape.CIRCLE)
        val material = MaterialStyle(MaterialColorMode.WALLPAPER_AUTO, 0xffe1bf60.toInt(), IconShape.SQUIRCLE, true)
        IconPackStyleStore(context).set(icons)
        MaterialStyleStore(context).set(material)
        AppearanceStore(context).save(Appearance.MONET)
        assertEquals(icons, IconPackStyleStore(context).get())
        assertEquals(material, MaterialStyleStore(context).get())
        MaterialStyleStore(context).set(MaterialStyle(colorMode = MaterialColorMode.CUSTOM))
        IconPackStyleStore(context).set(IconPackStyle(IconShape.SQUARE))
        assertEquals(Appearance.MONET, AppearanceStore(context).read())
    }
}
