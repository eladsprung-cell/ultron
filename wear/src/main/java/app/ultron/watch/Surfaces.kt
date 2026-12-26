package app.ultron.watch

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.basicImage
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.tile
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService

/** Ultron's own colors, not those of the watch face. */
internal val TileColors = ColorScheme(primary = 0xFFA81E22.toInt().argb, onPrimary = 0xFFFFFFFF.toInt().argb)

/** The tile: the core, and a tap talks. It never changes by itself and shows nothing private. */
class CoreTile : Material3TileService(allowDynamicTheme = false, defaultColorScheme = TileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile = tile(Timeline.fromLayoutElement(coreTile(this@CoreTile)))
}

internal fun MaterialScope.coreTile(context: Context): LayoutElementBuilders.LayoutElement {
    val talk = clickable(ActionBuilders.launchAction(ComponentName(context, WatchActivity::class.java), mapOf(WatchActivity.TALK to ActionBuilders.booleanExtra(true))), id = "talk")
    return primaryLayout(
        mainSlot = {
            LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand()).addContent(
                protoLayoutScope.basicImage(imageResource(androidImageResource(R.drawable.core_color)), width = dp(96f), height = dp(96f), modifier = LayoutModifier.clickable(talk).contentDescription(context.getString(R.string.speak_now))),
            ).build()
        },
        bottomSlot = { textEdgeButton(onClick = talk) { text(context.getString(R.string.talk_short).layoutString) } },
    )
}

/** The core on a watch face. */
class CoreComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType) = core(type, null)
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = core(
        request.complicationType,
        PendingIntent.getActivity(this, 1, Intent(this, WatchActivity::class.java).putExtra(WatchActivity.TALK, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
    )

    internal fun core(type: ComplicationType, tap: PendingIntent?): ComplicationData? {
        val label = PlainComplicationText.Builder(getString(R.string.speak_now)).build()
        val plain = MonochromaticImage.Builder(Icon.createWithResource(this, R.drawable.ic_core)).build()
        return when (type) {
            ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(SmallImage.Builder(Icon.createWithResource(this, R.drawable.core_color), SmallImageType.ICON).build(), label).setTapAction(tap).build()
            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(plain, label).setTapAction(tap).build()
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(PlainComplicationText.Builder(getString(R.string.talk_short)).build(), label).setMonochromaticImage(plain).setTapAction(tap).build()
            else -> null
        }
    }
}
