package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfilePictureRepositoryTest {
    private val clock = FakeClock()
    private val photos = FakePhotoStorage()
    private val app = AppContainer(MapSettings(), clock, photoStorage = photos, seedSamples = false)
    private val me = assertNotNull(app.auth.createLocalProfile("Anna"))

    private fun picture() = app.store.current.account(me.id)?.avatar

    @Test
    fun pictureIsStoredAsSmallImageOnly() = runTest {
        assertTrue(app.profilePictures.setPicture(me.id, byteArrayOf(1, 2)))
        val avatar = assertNotNull(picture())
        assertEquals(setOf(avatar.localFile), photos.files.keys, "the full-size file isn't kept")
        assertNull(avatar.remoteKey, "not uploaded yet")
        assertEquals(avatar, app.store.current.account(me.id)?.toProfile()?.avatar)
    }

    @Test
    fun replacingRemovesTheOldFile() = runTest {
        app.profilePictures.setPicture(me.id, byteArrayOf(1))
        val first = assertNotNull(picture()?.localFile)
        app.profilePictures.setPicture(me.id, byteArrayOf(2))
        assertFalse(first in photos.files)
        assertEquals(1, photos.files.size)
    }

    @Test
    fun removingKeepsARecordForSync() = runTest {
        app.profilePictures.setPicture(me.id, byteArrayOf(1))
        app.profilePictures.removePicture(me.id)
        assertTrue(photos.files.isEmpty())
        assertNull(assertNotNull(picture()).localFile)
        assertNull(app.store.current.account(me.id)?.toProfile()?.avatar, "shows the initial again")
    }

    @Test
    fun unreadableImageChangesNothing() = runTest {
        assertFalse(app.profilePictures.setPicture(me.id, byteArrayOf()))
        assertNull(picture())
    }

    @Test
    fun missingFileFallsBackToInitial() = runTest {
        app.profilePictures.setPicture(me.id, byteArrayOf(1))
        photos.files.clear() // e.g. a backup restored on a new device
        app.profilePictures.forgetMissingFiles()
        assertNull(app.store.current.account(me.id)?.toProfile()?.avatar)
    }

    @Test
    fun webHasNoPictures() = runTest {
        val web = AppContainer(MapSettings(), clock, photoStorage = NoPhotoStorage, seedSamples = false)
        val user = assertNotNull(web.auth.createLocalProfile("Ben"))
        assertFalse(web.profilePictures.isSupported)
        assertFalse(web.profilePictures.setPicture(user.id, byteArrayOf(1)))
    }

    @Test
    fun accountsSavedBeforePicturesStillLoad() {
        val old = """{"accounts":[{"id":"a","name":"A","email":"","createdAt":0,"role":"USER","passwordHash":"","salt":""}]}"""
        assertNull(AppJson.decodeFromString<LocalState>(old).accounts.single().avatar)
    }

    @Test
    fun everyPictureChangeStampsTheAccount() = runTest {
        val created = assertNotNull(app.store.current.account(me.id)).updatedAt
        app.profilePictures.setPicture(me.id, byteArrayOf(1))
        val set = assertNotNull(app.store.current.account(me.id)).updatedAt
        assertTrue(set > created)
        app.profilePictures.removePicture(me.id)
        assertTrue(assertNotNull(app.store.current.account(me.id)).updatedAt > set)
    }

    @Test
    fun forgettingAMissingFileIsNoChangeOfTheAccount() = runTest {
        app.profilePictures.setPicture(me.id, byteArrayOf(1))
        val before = assertNotNull(app.store.current.account(me.id)).updatedAt
        photos.files.clear()
        app.profilePictures.forgetMissingFiles()
        assertEquals(before, assertNotNull(app.store.current.account(me.id)).updatedAt)
    }
}
