package tech.printbuddy.mobile.phone.ui.common

import android.content.Context
import coil3.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttpClient

/**
 * Builds a Coil 3 [ImageLoader] backed by [okHttpClient] so authenticated
 * thumbnails, archive photos, and custom printer images share strict TLS,
 * custom CA, mTLS, and Cloudflare Access configuration.
 */
fun buildPrintbuddyImageLoader(
    context: Context,
    okHttpClient: OkHttpClient,
): ImageLoader = ImageLoader.Builder(context.applicationContext)
    .components {
        add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
    }
    .crossfade(true)
    .build()
