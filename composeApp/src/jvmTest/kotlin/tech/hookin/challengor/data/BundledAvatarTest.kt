package tech.hookin.challengor.data

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.ExperimentalResourceApi
import tech.hookin.challengor.resources.Res
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BundledAvatarTest {
    @OptIn(ExperimentalResourceApi::class)
    @Test
    fun everySampleCreatorPictureShipsWithTheApp() = runBlocking {
        SampleData.creators.forEach { creator ->
            val path = assertNotNull(SampleData.bundledAvatarPath(assertNotNull(creator.avatar)))
            assertTrue(Res.readBytes(path).isNotEmpty(), "$path is missing")
        }
    }
}
