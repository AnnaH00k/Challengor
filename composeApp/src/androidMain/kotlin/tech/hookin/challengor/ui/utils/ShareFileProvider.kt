package tech.hookin.challengor.ui.utils

import androidx.core.content.FileProvider

/**
 * Gives other apps read access to share images in `cache/share` (see `res/xml/file_paths.xml`).
 * Its own subclass so the manifest entry doesn't clash with FileKit's provider.
 */
class ShareFileProvider : FileProvider()
