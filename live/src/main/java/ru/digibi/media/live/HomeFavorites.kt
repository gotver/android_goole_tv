package ru.digibi.media.live

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.tv.TvContract.PreviewPrograms
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import androidx.annotation.RequiresApi
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.TvContractCompat

internal fun channelUri(id: String): Uri = Uri.Builder().scheme("digibitv").authority("play")
    .appendPath(id).build()

@RequiresApi(Build.VERSION_CODES.O)
internal class HomeFavorites(private val context: Context) {
    private val helper = PreviewChannelHelper(context)
    private val resolver = context.contentResolver

    fun sync(favorites: List<Channel>): Long? {
        val channels = favorites.filter { it.url.isNotBlank() }
        val existing = helper.allChannels.firstOrNull { it.internalProviderId == ROW_ID }
        val openApp = Intent(context, LiveActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(channelUri("").buildUpon().authority("favorites").build())
        val channelId = existing?.id ?: if (channels.isNotEmpty()) {
            val row = PreviewChannel.Builder().setDisplayName("Дигиби ТВ · Избранное")
                .setDescription("Избранные телеканалы Дигиби ТВ")
                .setInternalProviderId(ROW_ID).setAppLinkIntent(openApp)
                .setLogo(BitmapFactory.decodeResource(context.resources, R.drawable.tv_banner)).build()
            helper.publishChannel(row)
        } else {
            return null
        }
        if (channelId < 0) return null

        val existingPrograms = mutableMapOf<String, Long>()
        resolver.query(
            TvContractCompat.buildPreviewProgramsUriForChannel(channelId),
            arrayOf(BaseColumns._ID, PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val rowId = cursor.getLong(0)
                val key = cursor.getString(1).orEmpty()
                if (existingPrograms.putIfAbsent(key, rowId) != null) {
                    resolver.delete(TvContractCompat.buildPreviewProgramUri(rowId), null, null)
                }
            }
        } ?: return null

        channels.forEachIndexed { index, channel ->
            val art = channel.logo.ifBlank {
                "android.resource://${context.packageName}/${R.drawable.tv_banner}"
            }
            val launch = Intent(context, LiveActivity::class.java).setAction(Intent.ACTION_VIEW).setData(channelUri(channel.id))
            val card = ContentValues().apply {
                put(PreviewPrograms.COLUMN_CHANNEL_ID, channelId)
                put(PreviewPrograms.COLUMN_INTERNAL_PROVIDER_ID, channel.id)
                put(PreviewPrograms.COLUMN_TITLE, channel.name)
                put(PreviewPrograms.COLUMN_SHORT_DESCRIPTION, channel.group)
                put(PreviewPrograms.COLUMN_TYPE, PreviewPrograms.TYPE_CHANNEL)
                put(PreviewPrograms.COLUMN_POSTER_ART_URI, art)
                put(PreviewPrograms.COLUMN_POSTER_ART_ASPECT_RATIO, PreviewPrograms.ASPECT_RATIO_16_9)
                put(PreviewPrograms.COLUMN_INTENT_URI, launch.toUri(Intent.URI_INTENT_SCHEME))
                put(PreviewPrograms.COLUMN_WEIGHT, channels.size - index)
            }
            val rowId = existingPrograms.remove(channel.id)
            if (rowId != null) {
                resolver.update(TvContractCompat.buildPreviewProgramUri(rowId), card, null, null)
            } else if (resolver.insert(PreviewPrograms.CONTENT_URI, card)?.let(ContentUris::parseId) == null) {
                return null
            }
        }
        existingPrograms.values.forEach { resolver.delete(TvContractCompat.buildPreviewProgramUri(it), null, null) }
        if (existing == null) TvContractCompat.requestChannelBrowsable(context, channelId)
        return channelId
    }

    private companion object { const val ROW_ID = "live-favorites" }
}
