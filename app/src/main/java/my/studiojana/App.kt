package my.studiojana

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import my.studiojana.data.Library
import my.studiojana.data.Prefs
import my.studiojana.data.Saved
import my.studiojana.hot.HotStore
import my.studiojana.work.Notif

class App : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Library.init(this)
        Saved.init(this)
        HotStore.init(this)
        my.studiojana.net.ServerApi.init(this)
        Notif.createChannels(this)
    }

    // Coil boleh papar thumbnail video (frame pertama) terus dari fail MP4
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .crossfade(true)
            .build()
}
