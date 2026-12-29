package app.wayside

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotEqualTo
import assertk.assertions.isTrue
import org.junit.jupiter.api.Test

class PickedVideosTest {
    @Test fun pickedFilesNeverShareANumberWithPhoneVideos() {
        val a = PickedVideos.id("content://com.google.android.apps.docs.storage/document/abc")
        assertThat(a < 0).isTrue() // the phone's own videos are numbered from 1
        assertThat(PickedVideos.id("content://com.google.android.apps.docs.storage/document/abc")).isEqualTo(a)
        assertThat(PickedVideos.id("content://com.google.android.apps.docs.storage/document/abd")).isNotEqualTo(a)
    }

    @Test fun onlyVideosCountInAFolder() {
        assertThat(PickedVideos.isVideo("clip.MKV", "application/octet-stream")).isEqualTo(true)
        assertThat(PickedVideos.isVideo("clip", "video/mp4")).isEqualTo(true)
        assertThat(PickedVideos.isVideo("notes.txt", "text/plain")).isEqualTo(false)
    }
}
